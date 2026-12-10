#!/usr/bin/env python3
"""Execute the existing private Android audio instrumentation on a dedicated offline emulator.
No public runner, no downloads, no synthesis, no upload. APKs must be supplied locally.
"""
import argparse
import hashlib
import json
import math
import re
import statistics
import subprocess
import zipfile
from pathlib import Path

APP="br.com.mundomagia.app"
TEST=APP+".test"
CODE_HEAD="33be2f8b45d216f45973358f83c909daf49a93d9"
LIB_SHA="826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b"
APP_SHA="988d8cc02ce1194faa878ab8da451fe5d9cf0ec7472988f7ae1f952e507e9a7e"
TEST_SHA="c16fbcc594ca3037d6bdc8c6aa76ef0880044d2a2c0e8caf6659936c5290ddde"
ROW=re.compile(r"spell_id=([a-z_]+) request_ms=(\d+) media_progress_ms=(\d+) completed=(true|false)\b")
PAIR="successive_short_pair_completed=2 long_pair_expired=1 first_preserved=true"

def need(ok,msg):
    if not ok: raise ValueError(msg)

def sha(path): return hashlib.sha256(path.read_bytes()).hexdigest()

def parse(log,ids,instrumentation):
    rows=[]
    for line in log.splitlines():
        found=ROW.search(line)
        if found:
            ident,request,progress,complete=found.groups()
            rows.append({"id":ident,"request_ms":int(request),"media_progress_ms":int(progress),"completed":complete=="true"})
    names=[r["id"] for r in rows]
    complete=len(rows)==62 and len(set(names))==62 and set(names)==ids and all(r["completed"] and r["media_progress_ms"]>=r["request_ms"] for r in rows)
    stats={}
    for key in ("request_ms","media_progress_ms"):
        if rows:
            v=sorted(r[key] for r in rows)
            stats[key]={"median":statistics.median(v),"p95":v[math.ceil(.95*len(v))-1],"samples":len(v)}
    request=stats.get("request_ms",{})
    gate=complete and PAIR in log and bool(re.search(r"\bOK \(1 test\)",instrumentation)) and request["median"]<=100 and request["p95"]<=200
    return {"individual":rows,"complete62":complete,"serial_pair_evidence":PAIR in log,"statistics":stats,"private_instrumentation_pass":gate,"acoustic_onset_claim":False,"certified":False}

def verified_pair(receipt_path,receipt_sha,candidate=CODE_HEAD):
    need(isinstance(candidate,str) and re.fullmatch(r"[0-9a-f]{40}",candidate),"exact candidate SHA required")
    if receipt_path is None and receipt_sha is None:
        need(candidate==CODE_HEAD,"new candidate requires authenticated producer receipt")
        return APP_SHA,TEST_SHA
    need(receipt_path is not None and receipt_sha is not None and re.fullmatch(r"[0-9a-f]{64}",receipt_sha) and sha(receipt_path)==receipt_sha,"independently authenticated pair receipt required")
    receipt=json.loads(receipt_path.read_text(encoding="utf-8"))
    need(receipt.get("candidate")==candidate and isinstance(receipt.get("run"),str) and receipt["run"].isdigit() and receipt.get("scope")=="installable debug binaries only" and receipt.get("private_media") is False and receipt.get("new_test_pass") is False and receipt.get("physical_claim") is False and receipt.get("certified") is False,"unexpected pair receipt")
    files=receipt.get("files")
    need(isinstance(files,dict) and set(files)=={"app-debug.apk","app-debug-androidTest.apk"} and all(isinstance(v,str) and re.fullmatch(r"[0-9a-f]{64}",v) for v in files.values()),"invalid APK receipt")
    return files["app-debug.apk"],files["app-debug-androidTest.apk"]

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--serial",required=True);p.add_argument("--dedicated-emulator",action="store_true",required=True)
    p.add_argument("--app-apk",type=Path,required=True);p.add_argument("--test-apk",type=Path,required=True)
    p.add_argument("--pair-receipt",type=Path);p.add_argument("--pair-receipt-sha256")
    p.add_argument("--candidate",default=CODE_HEAD,help="exact independently verified code checkout; required for new APK pairs")
    p.add_argument("--library",type=Path,required=True);p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    need(a.serial.startswith("emulator-"),"only a dedicated emulator is permitted")
    need(not a.out.exists(),"evidence destination must not exist")
    app_sha,test_sha=verified_pair(a.pair_receipt,a.pair_receipt_sha256,a.candidate)
    need(sha(a.app_apk)==app_sha and sha(a.test_apk)==test_sha,"APK pair does not match authenticated producer receipt")
    need(sha(a.library)==LIB_SHA,"library differs from titular-approved ZIP")
    with zipfile.ZipFile(a.library) as z:
        need(z.testzip() is None,"library CRC")
        ids={Path(n).stem for n in z.namelist() if re.fullmatch(r"spell_audio/[a-z_]+\.ogg",n)}
        need(len(ids)==62,"library count")
    def adb(*args,input=None,check=True,timeout=60):
        return subprocess.run(["adb","-s",a.serial,*args],input=input,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,check=check,timeout=timeout).stdout.decode("utf-8","replace")
    need(adb("shell","getprop","ro.kernel.qemu").strip()=="1","not an Android emulator")
    api=adb("shell","getprop","ro.build.version.sdk").strip()
    need(api in {"31","33","34","35"},"unsupported API")
    need(adb("shell","settings","get","global","airplane_mode_on").strip()=="1","enable airplane mode on dedicated emulator before transfer")
    for package in (APP,TEST):
        need("package:" not in adb("shell","pm","path",package,check=False),"fresh emulator required; will not erase existing app data")
    def tagged():return adb("logcat","-d","-s","MMBR62_PRIVATE:I","*:S")
    need(not ROW.search(tagged()),"stale private evidence in emulator log; use a fresh instance")
    a.out.mkdir(parents=True,mode=0o700)
    installed=[]; output="";log=""
    try:
        for apk,package in ((a.app_apk,APP),(a.test_apk,TEST)):
            try:
                result=adb("install","-t",str(apk),timeout=180)
            except (subprocess.CalledProcessError,subprocess.TimeoutExpired) as exc:
                detail=(exc.output or b"").decode("utf-8","replace")
                (a.out/"installation-error.txt").write_text(detail,encoding="utf-8")
                raise
            need("Success" in result,"APK install failed")
            installed.append(package)
        adb("exec-in","run-as "+APP+" sh -c 'mkdir -p files && cat > files/mmbr62-approved-test.zip'",input=a.library.read_bytes())
        output=adb("shell","am","instrument","-w","-e","mmbrPrivateSpellAudio","true","-e","class",APP+".PrivateSpellAudioMaterialTest",TEST+"/androidx.test.runner.AndroidJUnitRunner",check=False,timeout=1200)
        log=tagged()
        receipt=parse(log,ids,output)
        receipt.update(candidate=a.candidate,api=int(api),app_sha256=app_sha,test_sha256=test_sha,library_sha256=LIB_SHA,public_upload=False)
        (a.out/"instrumentation.txt").write_text(output,encoding="utf-8")
        (a.out/"private-audio-metrics.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf-8")
        if not receipt["private_instrumentation_pass"]:
            try:
                crash=adb("logcat","-d","-b","crash","-s","AndroidRuntime:E","*:S",check=False,timeout=20)
                (a.out/"application-crash.txt").write_text(crash,encoding="utf-8")
            except subprocess.TimeoutExpired:
                pass
        need(receipt["private_instrumentation_pass"],"private instrumentation not approved; inspect evidence")
        print("Private Android instrumented playback passed. Acoustic onset still requires independent output measurement.")
    finally:
        if APP in installed:
            adb("shell","run-as",APP,"rm","-f","files/mmbr62-approved-test.zip",check=False)
        for package in reversed(installed):
            adb("uninstall",package,check=False,timeout=120)
if __name__=="__main__":main()

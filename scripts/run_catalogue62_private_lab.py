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

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--serial",required=True);p.add_argument("--dedicated-emulator",action="store_true",required=True)
    p.add_argument("--app-apk",type=Path,required=True);p.add_argument("--test-apk",type=Path,required=True)
    p.add_argument("--library",type=Path,required=True);p.add_argument("--out",type=Path,required=True)
    a=p.parse_args()
    need(a.serial.startswith("emulator-"),"only a dedicated emulator is permitted")
    need(not a.out.exists(),"evidence destination must not exist")
    need(sha(a.app_apk)==APP_SHA and sha(a.test_apk)==TEST_SHA,"APK pair does not match authenticated API35 campaign 48558222846; obtain or independently verify a new candidate pair first")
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
            result=adb("install","-t",str(apk),timeout=180);need("Success" in result,"APK install failed");installed.append(package)
        adb("exec-in","run-as "+APP+" sh -c 'mkdir -p files && cat > files/mmbr62-approved-test.zip'",input=a.library.read_bytes())
        output=adb("shell","am","instrument","-w","-e","mmbrPrivateSpellAudio","true","-e","class",APP+".PrivateSpellAudioMaterialTest",TEST+"/androidx.test.runner.AndroidJUnitRunner",check=False,timeout=1200)
        log=tagged()
        receipt=parse(log,ids,output)
        receipt.update(candidate=CODE_HEAD,api=int(api),app_sha256=APP_SHA,test_sha256=TEST_SHA,library_sha256=LIB_SHA,public_upload=False)
        (a.out/"instrumentation.txt").write_text(output,encoding="utf-8")
        (a.out/"private-audio-metrics.json").write_text(json.dumps(receipt,indent=2)+"\n",encoding="utf-8")
        need(receipt["private_instrumentation_pass"],"private instrumentation not approved; inspect evidence")
        print("Private Android instrumented playback passed. Acoustic onset still requires independent output measurement.")
    finally:
        if APP in installed:
            adb("shell","run-as",APP,"rm","-f","files/mmbr62-approved-test.zip",check=False)
        for package in reversed(installed):
            adb("uninstall",package,check=False,timeout=120)
if __name__=="__main__":main()

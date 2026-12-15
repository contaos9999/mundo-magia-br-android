#!/usr/bin/env python3
"""Resume only never-started Android instrumentation using the exact archived APKs.
No Gradle, native build, JVM rerun, private inputs or certification claims."""
import collections
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import zipfile

import f19a_rf_directed as original
from reuse_verified_matter_artifact import api, checked_zip, safe_entries, require

ROOT=Path(__file__).resolve().parent.parent
PARENT="c1a8820bbff925abcb0f088ac21857759deddf85"
CANDIDATE="d3da33dffd63f6b4a71b90d331b598327b840f39"
BASE="b7dd85228e6fb572dfffb7c5d895d962de80482d"
SOURCE_RUN=49436392567
SOURCE_JOB=152174358278
ARTIFACT=16831531933
DIGEST="268544b211de788491fef79a3362bddcf4f216bd7d69497cc8a2fcfd7d51b5c8"
SIZE=23219955
APP_SHA="d82d10316626f5f7d9536cf19b316e5a3e1b0cef0619cdb75f7bffa0812075ab"
TEST_SHA="799d550cef018fa94f83d1bdc5d0a69c50d58c4541885feaf49b887e0525ea33"
OUT=ROOT/"f19a-resume-evidence"
SRC=ROOT/".f19a-recovery-source"
APP=SRC/"app/build/outputs/apk/debug/app-debug.apk"
TEST=SRC/"app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
EXPECTED_FILES={
    "f19a-directed-evidence/compiled-selectors.json",
    "f19a-directed-evidence/preflight.json",
    "f19a-directed-evidence/native-reuse.json",
    "core/domain/build/test-results/test/TEST-br.com.mundomagia.domain.Phase03DriverJourneyTest.xml",
    "core/domain/build/test-results/test/TEST-br.com.mundomagia.domain.VirtualCasterTransportTest.xml",
    "app/build/outputs/apk/debug/app-debug.apk",
    "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk",
}
def write(name,obj):
    OUT.mkdir(exist_ok=True)
    (OUT/name).write_text(json.dumps(obj,indent=2)+"\n")
def read(path):
    return json.loads(path.read_text())
def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()
def review():
    head=original.git("rev-parse","HEAD")
    require(os.environ.get("GITHUB_REF")=="refs/heads/staging/f19a-rf-complementary-recovery-run",
            "inactive recovery branch")
    require(head==os.environ["GITHUB_SHA"] and original.git("rev-parse","HEAD^")==PARENT,
            "recovery ancestry mismatch")
    require(set(original.git("diff","--name-only",PARENT,head).splitlines())==
            {"scripts/f19a_rf_resume.py",".github/workflows/f19a-rf-complementary-recovery.yml"},
            "unexpected recovery delta")
    require(api("/git/ref/heads/main")["object"]["sha"]==BASE,"main advanced")
    old=api("/issues/comments/7719644837")
    old_expected=("MMBR_F19A_DIRECTED_REVIEW_V1\ncandidate="+CANDIDATE+"\nharness="+PARENT+
                  "\ndecision=APPROVE_PUBLIC_DIRECTED_VALIDATION")
    def human(row):
        return row.get("user",{}).get("id")==180300690 and row["user"]["login"]=="Edivan5002" and not row.get("performed_via_github_app")
    require(human(old) and old["body"].rstrip("\n")==old_expected,"original review mismatch")
    expected=("MMBR_F19A_RECOVERY_REVIEW_V1\nsource="+PARENT+"\nrecovery="+head+
              "\ndecision=APPROVE_ANDROID_ONLY_RECOVERY")
    matches=[]
    for page in range(1,21):
        rows=api("/issues/2/comments?per_page=100&page="+str(page))
        matches.extend(x for x in rows if human(x) and x.get("body","").rstrip("\n")==expected)
        if len(rows)<100:break
    else:raise ValueError("incomplete reviewer inventory")
    require(len(matches)==1,"recovery review absent or ambiguous")
    return head,matches[0]["id"]
def prepare():
    head,review_id=review()
    run=api("/actions/runs/"+str(SOURCE_RUN))
    job=api("/actions/jobs/"+str(SOURCE_JOB))
    require(run["head_sha"]==PARENT and run["head_branch"]=="staging/f19a-rf-complementary-directed"
            and run["run_attempt"]==1 and run["conclusion"]=="failure","source run identity mismatch")
    require(job["run_id"]==SOURCE_RUN and job["run_attempt"]==1 and
            job["name"]=="directed-public-api35" and job["conclusion"]=="failure","source job mismatch")
    steps={s["name"]:s["conclusion"] for s in job["steps"]}
    require(steps.get("Verify exact human review before build")=="success" and
            steps.get("Authenticate and reuse approved native PIN")=="success" and
            steps.get("One app/test build and only directly affected JVM methods")=="success" and
            steps.get("Run reactivecircus/android-emulator-runner@v2")=="failure" and
            steps.get("Run actions/upload-artifact@v4")=="success","unexpected source steps")
    meta=api("/actions/artifacts/"+str(ARTIFACT))
    origin=meta["workflow_run"]
    require(meta["id"]==ARTIFACT and meta["name"]=="f19a-rf-complementary-directed-public"
            and not meta["expired"] and meta["size_in_bytes"]==SIZE and meta["digest"]=="sha256:"+DIGEST
            and origin["id"]==SOURCE_RUN and origin["head_sha"]==PARENT
            and origin["repository_id"]==1476775999,"archive identity mismatch")
    require(not SRC.exists(),"recovery source already exists")
    with tempfile.TemporaryDirectory() as td:
        archive=Path(td)/"source.zip"
        api("/actions/artifacts/"+str(ARTIFACT)+"/zip",archive)
        require(archive.stat().st_size==SIZE,"source archive size mismatch")
        with checked_zip(archive,DIGEST) as z:
            require(safe_entries(z)==EXPECTED_FILES and z.testzip() is None,"unexpected archive contents or CRC")
            z.extractall(SRC)
    pre=read(SRC/"f19a-directed-evidence/preflight.json")
    compiled=read(SRC/"f19a-directed-evidence/compiled-selectors.json")
    native=read(SRC/"f19a-directed-evidence/native-reuse.json")
    expected=original.selectors()
    require(pre["candidate"]==CANDIDATE and pre["harness"]==PARENT and pre["base"]==BASE
            and pre["tree"]=="6e2a34b58484f227b7903103b84ccc4cd29f5703"
            and pre["reviewComment"]==7719644837 and pre["run"]==str(SOURCE_RUN)
            and pre["attempt"]=="1" and pre["api"]==35 and pre["androidSelectors"]==expected
            and pre["jvmSelectors"]==list(original.JVM),"source receipt mismatch")
    require(native["artifactId"]==16825246642 and native["producerCheckout"]==BASE
            and native["recipeEquivalent"] is True,"native receipt mismatch")
    require(compiled["declaredExactlyOnce"]==expected and compiled["appSha256"]==APP_SHA
            and compiled["testSha256"]==TEST_SHA and sha(APP)==APP_SHA and sha(TEST)==TEST_SHA,
            "APK hash/selector mismatch")
    counts=collections.Counter()
    with zipfile.ZipFile(TEST) as z:
        require(z.testzip() is None,"test APK corrupt")
        for n in z.namelist():
            if re.fullmatch(r"classes(?:[0-9]+)?\.dex",n):
                counts.update(original.declared_methods(z.read(n)))
    require(all(counts[x]==1 for x in expected),"compiled selector mismatch")
    jvm=original.verify_xml(SRC/"core/domain/build/test-results/test",original.JVM)
    write("resume.json",{
        "status":"AUTHENTICATED_APKS_AND_JVM_REUSED_ANDROID_NOT_YET_EXECUTED",
        "candidate":CANDIDATE,"sourceHarness":PARENT,"recoveryHead":head,"reviewComment":review_id,
        "sourceRun":SOURCE_RUN,"sourceJob":SOURCE_JOB,"sourceArtifact":ARTIFACT,"sourceDigest":DIGEST,
        "appSha256":APP_SHA,"testSha256":TEST_SHA,"jvmXml":jvm,"androidSelectors":expected,
        "run":os.environ["GITHUB_RUN_ID"],"attempt":os.environ["GITHUB_RUN_ATTEMPT"],"api":35})
def parse_instrumentation(raw,expected):
    starts=collections.Counter()
    finishes=collections.Counter()
    status={}
    codes=[]
    for line in raw.splitlines():
        if line.startswith("INSTRUMENTATION_STATUS: "):
            key,sep,value=line[len("INSTRUMENTATION_STATUS: "):].partition("=")
            if sep:status[key]=value
        elif line.startswith("INSTRUMENTATION_STATUS_CODE: "):
            code=int(line.split(": ",1)[1])
            if code in (1,0):
                test=status.get("class","")+"#"+status.get("test","")
                require(test in expected,"unexpected Android method: "+test)
                if "numtests" in status:require(int(status["numtests"])==len(expected),"runner count mismatch")
                if code==1:
                    starts[test]+=1
                    require(starts[test]==1 and finishes[test]==0,"duplicate/out-of-order test start")
                else:
                    require(starts[test]==1 and finishes[test]==0,"missing/duplicate start")
                    finishes[test]+=1
            elif code!=2:
                raise ValueError("nonpassing instrumentation status: "+str(code))
            status={}
        elif line.startswith("INSTRUMENTATION_CODE: "):
            codes.append(int(line.split(": ",1)[1]))
        elif line.startswith(("INSTRUMENTATION_FAILED","INSTRUMENTATION_ABORTED",
                              "INSTRUMENTATION_RESULT: shortMsg=","INSTRUMENTATION_RESULT: longMsg=")):
            raise ValueError("instrumentation aborted")
    require(codes==[-1],"missing successful instrumentation terminal code")
    require(starts==finishes==collections.Counter(expected),"missing/duplicate Android results")
    return list(finishes)
def instrument():
    receipt=read(OUT/"resume.json")
    expected=original.selectors()
    require(receipt["androidSelectors"]==expected and sha(APP)==APP_SHA and sha(TEST)==TEST_SHA,
            "recovery source changed")
    devices=subprocess.check_output(["adb","devices"],text=True)
    serials=re.findall(r"^(emulator-\d+)\s+device\s*$",devices,re.M)
    require(len(serials)==1,"expected exactly one booted emulator")
    adb=["adb","-s",serials[0]]
    require(subprocess.check_output(adb+["shell","getprop","ro.build.version.sdk"],text=True).strip()=="35","wrong API")
    for apk in (APP,TEST):
        subprocess.run(adb+["install","-r","-t",str(apk)],check=True,timeout=120)
    # One subprocess; no shell variable shared between emulator-runner commands.
    log=OUT/"instrumentation.txt"
    with log.open("wb") as output:
        proc=subprocess.run(adb+["shell","am","instrument","-w","-r","-e","class",",".join(expected),
             "br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner"],
             stdout=output,stderr=subprocess.STDOUT,timeout=1200)
    require(proc.returncode==0,"adb instrumentation failed")
    passed=parse_instrumentation(log.read_text(errors="replace"),expected)
    require(sha(APP)==APP_SHA and sha(TEST)==TEST_SHA,"APK changed during recovery")
    write("result.json",{
        "status":"DIRECTED_ANDROID_METHODS_PASS_NOT_CERTIFICATION",
        "provenance":receipt,"androidMethodsPassed":passed,
        "androidRawLogSha256":sha(log),"jvmReexecuted":False,"apkRecompiled":False,
        "evidenceType":"raw AndroidJUnitRunner status stream; not a fabricated XML receipt"})
if __name__=="__main__":
    if sys.argv[1]=="prepare":prepare()
    elif sys.argv[1]=="instrument":instrument()
    else:raise ValueError("unknown recovery mode")

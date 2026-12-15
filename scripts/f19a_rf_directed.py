#!/usr/bin/env python3
"""Inactive F19A directed harness. No certification receipt or private inputs."""
import collections
import hashlib
import json
import os
from pathlib import Path
import re
import struct
import subprocess
import sys
import tempfile
import zipfile
import xml.etree.ElementTree as ET

from reuse_verified_matter_artifact import api, checked_zip, safe_entries, require
from verify_pin_kdf import verify, FILES, REPORTS

ROOT=Path(__file__).resolve().parent.parent
CANDIDATE="d3da33dffd63f6b4a71b90d331b598327b840f39"
BASE="b7dd85228e6fb572dfffb7c5d895d962de80482d"
NATIVE_ID=16825246642
NATIVE_RUN=49420407285
NATIVE_JOB=152119145806
NATIVE_SHA="09f0d7bdbd5eb64f24164efd3e8547b142df79830a5e815ff541b96c200351eb"
NATIVE_INPUTS=["integrations/pin-kdf","scripts/build_pin_kdf.sh","scripts/verify_pin_kdf.py",
               "scripts/prepare_pin_kdf_ci.py","app/build.gradle.kts"]
MANIFEST=ROOT/"docs/auditoria/F19A_RF_COMPLEMENTAR_01_SELETORES.json"
APP=ROOT/"app/build/outputs/apk/debug/app-debug.apk"
TEST=ROOT/"app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
OUT=ROOT/"f19a-directed-evidence"
REGRESSION=(
"negotiatedLimitAndRetiredNotificationsUseTheApplicationGate",
"revocationDuringRecoveryPreventsRestartAndQueuedModelWrites",
"writeTimeoutClosesTheLinkAndRetiresItsLateCallback",
"authorizedDisconnectStopsTheStreamThenClearsTheObservedProbe",
"refusedPhysicalWriteClearsAuthorizationAndDoesNotReplay",
"finalizedGestureQueuesCanonicalReceiptAndOneAuthorizedEffect",
"repeatedProfileAndLinkChangesNeverTransferGrantsOrCaptureHeaders",
)
JVM=(
"br.com.mundomagia.domain.VirtualCasterTransportTest#deterministicFaultsAndReconnectNeverReplayOrChangeSource",
"br.com.mundomagia.domain.VirtualCasterTransportTest#boxAndWandUseSameCodecButNeverHaveRealCapabilities",
"br.com.mundomagia.domain.Phase03DriverJourneyTest#versionedDriverToRawImuCalibrationClassificationAndLocalEffect",
)
def git(*args):
    return subprocess.check_output(["git","-C",str(ROOT),*args],text=True).strip()
def sha(p):
    return hashlib.sha256(p.read_bytes()).hexdigest()
def selectors():
    m=json.loads(MANIFEST.read_text())
    public=[x["selector"] for x in m["publicSelectors"]]
    require(len(public)==7 and len(set(public))==7,"unexpected public selector count")
    require(m["publicRunnerArgument"]==",".join(public),"selector manifest mismatch")
    require(all(x["visibility"]=="PUBLIC" and x["source"].startswith("app/src/androidTest/")
                and git("hash-object","--",x["source"])==x["blob"] for x in m["publicSelectors"]),
            "selector source changed")
    extra=["br.com.mundomagia.app.CasterLabMaterialTest#"+x for x in REGRESSION]
    out=public+extra
    require(len(out)==len(set(out))==14,"duplicate selector")
    require(all(re.fullmatch(r"br\.com\.mundomagia\.app\.[A-Za-z0-9_]+#[A-Za-z0-9_]+",x) for x in out),
            "unsafe selector")
    return out
def review():
    require(os.environ.get("GITHUB_REF")=="refs/heads/staging/f19a-rf-complementary-directed",
            "wrong execution branch")
    head=git("rev-parse","HEAD")
    require(head==os.environ["GITHUB_SHA"] and git("rev-parse","HEAD^")==CANDIDATE,
            "candidate/harness parent mismatch")
    changed=git("diff","--name-only",CANDIDATE,head).splitlines()
    require(set(changed)=={".github/workflows/f19a-rf-complementary-directed.yml","scripts/f19a_rf_directed.py"},
            "unexpected harness delta")
    require(api("/git/ref/heads/main")["object"]["sha"]==BASE,"main advanced; readjudicate before launch")
    expected=("MMBR_F19A_DIRECTED_REVIEW_V1\ncandidate="+CANDIDATE+"\nharness="+head+
              "\ndecision=APPROVE_PUBLIC_DIRECTED_VALIDATION")
    matches=[]
    for page in range(1,21):
        rows=api("/issues/2/comments?per_page=100&page="+str(page))
        matches += [x for x in rows if x.get("user",{}).get("id")==180300690
                    and x.get("user",{}).get("login")=="Edivan5002"
                    and not x.get("performed_via_github_app")
                    and x.get("body","").rstrip("\n")==expected]
        if len(rows)<100: break
    else: raise ValueError("incomplete reviewer inventory")
    require(len(matches)==1,"exact independent review absent or ambiguous")
    OUT.mkdir(exist_ok=True)
    (OUT/"preflight.json").write_text(json.dumps({
        "candidate":CANDIDATE,"harness":head,"tree":git("rev-parse","HEAD^{tree}"),
        "base":BASE,"reviewComment":matches[0]["id"],"api":35,
        "run":os.environ["GITHUB_RUN_ID"],"attempt":os.environ["GITHUB_RUN_ATTEMPT"],
        "androidSelectors":selectors(),"jvmSelectors":JVM,
    },indent=2)+"\n")
def pin(out):
    require(not git("diff","--name-only",BASE,"HEAD","--",*NATIVE_INPUTS),"native recipe changed")
    job=api("/actions/jobs/"+str(NATIVE_JOB))
    require(job["run_id"]==NATIVE_RUN and job["name"]=="build" and job["conclusion"]=="success" and
            any(s["name"]=="Publish canonical PIN native artifact" and s["conclusion"]=="success"
                for s in job["steps"]),"native producer not successful")
    run=api("/actions/runs/"+str(NATIVE_RUN))
    require(run["head_sha"]==BASE and run["conclusion"]=="success","native run identity mismatch")
    meta=api("/actions/artifacts/"+str(NATIVE_ID))
    require(meta["name"]=="pin-native-canonical" and not meta["expired"] and
            meta["workflow_run"]["id"]==NATIVE_RUN and meta["workflow_run"]["head_sha"]==BASE and
            meta["digest"]=="sha256:"+NATIVE_SHA,"native artifact identity mismatch")
    require(not out.exists(),"native destination already exists")
    with tempfile.TemporaryDirectory() as td:
        archive=Path(td)/"native.zip"
        api("/actions/artifacts/"+str(NATIVE_ID)+"/zip",archive)
        require(archive.stat().st_size==meta["size_in_bytes"],"native archive size mismatch")
        with checked_zip(archive,NATIVE_SHA) as z:
            require(safe_entries(z)==FILES|REPORTS|{"SHA256SUMS","provenance.json"},"native inventory mismatch")
            require(z.testzip() is None,"native ZIP corrupt")
            z.extractall(out)
    verify(out,BASE)
    (OUT/"native-reuse.json").write_text(json.dumps({
        "artifactId":NATIVE_ID,"run":NATIVE_RUN,"job":NATIVE_JOB,"sha256":NATIVE_SHA,
        "producerCheckout":BASE,"candidate":CANDIDATE,"recipeEquivalent":True,
    },indent=2)+"\n")

def declared_methods(raw):
    """DEX class_data, not references in method_ids. Return declared public instance void/noarg methods."""
    require(len(raw)>=112 and raw.startswith(b"dex\n") and raw[7]==0,"unsupported DEX")
    u4=lambda off:struct.unpack_from("<I",raw,off)[0]
    require(u4(32)==len(raw) and u4(36)==112 and u4(40)==0x12345678,"invalid DEX header")
    sn,so,tn,to,pn,po=[u4(x) for x in (56,60,64,68,72,76)]
    mn,mo,cn,co=[u4(x) for x in (88,92,96,100)]
    def uleb(off):
        value=0
        for i in range(5):
            b=raw[off];off+=1;value|=(b&127)<<(7*i)
            if b<128:return value,off
        raise ValueError("invalid ULEB128")
    def string(index):
        require(index<sn,"invalid string index")
        _,off=uleb(u4(so+4*index))
        end=raw.index(0,off)
        return raw[off:end]
    def typ(index):
        require(index<tn,"invalid type index")
        return string(u4(to+4*index))
    for i in range(cn):
        off=co+32*i
        clazz=u4(off)
        desc=typ(clazz)
        data=u4(off+24)
        if not data or not desc.startswith(b"Lbr/com/mundomagia/app/"): continue
        counts=[]
        for _ in range(4):
            n,data=uleb(data);counts.append(n)
        for _ in range(counts[0]+counts[1]):
            _,data=uleb(data);_,data=uleb(data)
        for size in counts[2:]:
            mid=0
            for _ in range(size):
                delta,data=uleb(data);mid+=delta
                flags,data=uleb(data);code,data=uleb(data)
                require(mid<mn,"invalid method index")
                owner,proto,name=struct.unpack_from("<HHI",raw,mo+8*mid)
                require(owner==clazz and proto<pn,"invalid method owner/prototype")
                ret=u4(po+12*proto+4);params=u4(po+12*proto+8)
                if flags&1 and not flags&8 and code and typ(ret)==b"V" and (not params or u4(params)==0):
                    yield desc[1:-1].decode("ascii").replace("/",".")+"#"+string(name).decode("ascii")

def discovery():
    expected=selectors()
    counts=collections.Counter()
    with zipfile.ZipFile(TEST) as z:
        require(z.testzip() is None,"test APK corrupt")
        for n in z.namelist():
            if re.fullmatch(r"classes(?:[0-9]+)?\.dex",n):
                counts.update(declared_methods(z.read(n)))
    require(all(counts[x]==1 for x in expected),"compiled method missing or duplicated: "+
            ",".join(x for x in expected if counts[x]!=1))
    (OUT/"compiled-selectors.json").write_text(json.dumps({
        "appSha256":sha(APP),"testSha256":sha(TEST),"declaredExactlyOnce":expected,
        "verification":"DEX class_data public instance noarg void declarations",
    },indent=2)+"\n")
def verify_xml(folder,expected):
    found=collections.Counter()
    for f in folder.rglob("*.xml"):
        root=ET.parse(f).getroot()
        for t in root.iter("testcase"):
            label=t.get("classname","")+"#"+t.get("name","")
            require(not any(t.find(k) is not None for k in ("failure","error","skipped")),
                    "nonpassing observation: "+label)
            found[label]+=1
    require(found==collections.Counter(expected),"wrong XML test inventory: "+str(found))
    return {str(p.relative_to(ROOT)):sha(p) for p in sorted(folder.rglob("*.xml"))}
def verdict():
    compiled=json.loads((OUT/"compiled-selectors.json").read_text())
    require(compiled["appSha256"]==sha(APP) and compiled["testSha256"]==sha(TEST),
            "APK changed after selector verification")
    android=verify_xml(ROOT/"app/build/outputs/androidTest-results/connected",selectors())
    jvm=verify_xml(ROOT/"core/domain/build/test-results/test",JVM)
    (OUT/"directed-result.json").write_text(json.dumps({
        "status":"DIRECTED_METHODS_PASS_NOT_CERTIFICATION",
        "provenance":json.loads((OUT/"preflight.json").read_text()),
        "compiled":compiled,"androidXml":android,"jvmXml":jvm,
    },indent=2)+"\n")
if __name__=="__main__":
    mode=sys.argv[1]
    if mode=="review":review()
    elif mode=="pin":pin(Path(sys.argv[2]))
    elif mode=="android-selectors":print(",".join(selectors()))
    elif mode=="jvm-selectors":print("\n".join(s.replace("#",".") for s in JVM))
    elif mode=="discovery":discovery()
    elif mode=="verdict":verdict()
    else:raise ValueError("unknown mode")

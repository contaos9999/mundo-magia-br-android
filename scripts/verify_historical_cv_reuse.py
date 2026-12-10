#!/usr/bin/env python3
"""Retain exact original CV receipts; execute only current-destination pairs in F05."""
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from reuse_verified_matter_artifact import api, checked_zip, safe_entries, require, REPO

RUN = 48142221921
SOURCE = "3a12e6d5d4bb927755f4176feba14ca0a2614723"
ARTIFACTS = {
"CV-01": (16205968379,147753490792,"f0c5986148dfec4ec27ea99d666281acf3da8ab41201da850f7646ee7d9e438a"),
"CV-02": (16205673818,147753491011,"cfc55721668a8e2a0cf3aab5303c5664a95ce9abd00444436548148ae5ea87bd"),
"CV-03": (16207927699,147753491061,"fe131c249d470a55e8c6e9728726a4eefe0e721d6ec1f6370562887046356a14"),
"CV-04": (16207732924,147753490718,"af3d924d5e7c6258902aba0f04211aed007f9a60bedae491cc90802b27ff817a"),
"CV-05": (16208597129,147753490797,"3f25a2077bd2d12189b682b59473feb6e84c55ee7d9aaec7d18a451e769c5f71"),
"CV-06": (16207237388,147753491037,"864c0501e961ce88595e6b9a69e55aec0292490977cf0ea5fcb95e9a0fa82e22"),
"CV-07": (16207307566,147753490791,"81b8a8d05d300ff5014046105f63baf895745edcb0e288292a3439943a74ae5c"),
"CV-08": (16207172358,147753490934,"6509320ed4bc3059b90ac52a064d925423eab08cd3992678f5e295c26d2111b4"),
"CV-09": (16205969114,147753490830,"55634617fcad151636e3efa16b1c59a0686c9692fa227079482737558f35c63f"),
"CV-10": (16206284060,147753490686,"c1c9501edc6722975670d34a8524a97fe5042cf83400ffbe480a9d8402ba211a"),
"CV-11": (16208383922,147753490833,"8cf8d8ce723d9005ffb4675c0994b6e141717f278ef03acf3ee854cb639eb75e"),
"CV-12": (16205934248,147753490954,"5cdb02aac9163db17867c4df7e816da54e4d450de55b979dbd666e0bfa50cb1a"),
"CV-13": (16208788873,147753490689,"0408f6a507f545723d2ca82802c2a456c9fad88f8789cfaebe4d66d572ec4a56"),
"CV-14": (16206274245,147753490819,"41ac5f10c09e109ef430ff63de7a4e9c3ccc39cc1a1707d670ff09858e3d1449"),
"CV-15": (16207894556,147753494246,"4232e04776f346f6eadbb6c604b3010af281211f04506a85fbb54d1fb4517c84"),
}
MANIFEST = "docs/auditoria/historical_versions.json"
HARNESS = "scripts/historical_upgrade.py"

def git(*args):
    return subprocess.check_output(["git",*args])

def read_receipt(z,pair,versions):
    ident=pair["id"]
    require(safe_entries(z)=={ident+"-"+s+".txt" for s in ("origin","destination","seed","verify","result")}, "unexpected pair archive entries")
    read=lambda suffix:z.read(ident+"-"+suffix+".txt").decode("utf-8")
    signatures=[]
    for suffix,key in (("origin","from"),("destination","to")):
        v=versions[pair[key]]
        lines=read(suffix).splitlines()
        require(lines[0]=="commit="+v["commit"] and lines[1]=="schema="+str(v["schema"])
                and "versionCode='"+str(v["versionCode"])+"'" in lines[2], "historical package identity mismatch")
        sig=re.search(r"Signer #1 certificate SHA-256 digest: ([0-9a-f]{64})",read(suffix))
        require(sig is not None,"missing historical signer")
        signatures.append(sig[1])
    require(signatures[0]==signatures[1],"historical signer mismatch")
    for suffix in ("seed","verify"):
        report=read(suffix)
        require("OK (1 test)" in report and "INSTRUMENTATION_CODE: -1" in report
                and "INSTRUMENTATION_STATUS: test="+suffix in report and "FAILURES!!!" not in report,"historical instrumentation failed")
    require(read("result").strip()=="PASS actual APK replacement "+ident,"missing historical PASS")

def main(out):
    require(os.environ.get("GITHUB_REPOSITORY")==REPO and os.environ.get("GITHUB_EVENT_NAME")=="pull_request","wrong repository/event")
    pr=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())["pull_request"]
    require(pr["head"]["repo"]["full_name"]==pr["base"]["repo"]["full_name"]==REPO
            and pr["head"]["ref"] in {"feat/mmbr-phase05-essential", "feat/mmbr-phase06-home"} and pr["base"]["ref"]=="feat/mmbr-phase03-transport"
            and "ci:full" not in {x["name"] for x in pr["labels"]},"unexpected historical reuse scope")
    subprocess.run(["git","merge-base","--is-ancestor",SOURCE,"HEAD"],check=True)
    old=json.loads(git("show",SOURCE+":"+MANIFEST));current=json.loads(Path(MANIFEST).read_text())
    old_pairs=[p for p in old["pairs"] if p["id"] in ARTIFACTS]
    new_pairs=[p for p in current["pairs"] if p["id"] in ARTIFACTS]
    require(old_pairs==new_pairs and len(new_pairs)==15,"historical pairs changed")
    versions={v["key"]:v for v in current["versions"]}
    old_versions={v["key"]:v for v in old["versions"]}
    used={p[k] for p in old_pairs for k in ("from","to")}
    require(all(versions[k]==old_versions[k] for k in used),"historical source identity changed")
    for path in ("scripts/run_historical_pair.sh","scripts/historical-ksp-resolution.init.gradle","scripts/prepare_android_emulator.sh"):
        require(git("show",SOURCE+":"+path)==Path(path).read_bytes(),"historical runner input changed")
    run=api("/actions/runs/"+str(RUN))
    require(run["head_sha"]==SOURCE and run["head_repository"]["full_name"]==REPO
            and run["path"]==".github/workflows/ci-specialized.yml" and run["run_attempt"]==1
            and run["status"]=="completed" and run["conclusion"]=="success","historical producer mismatch")
    receipts=[]
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp);oldroot=root/"old"
        for path in (MANIFEST,HARNESS):
            dest=oldroot/path;dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(git("show",SOURCE+":"+path))
        for key in sorted(used):
            left=root/"old.kt";right=root/"new.kt"
            subprocess.run([sys.executable,str(oldroot/HARNESS),"emit","--key",key,"--output",str(left)],check=True)
            subprocess.run([sys.executable,HARNESS,"emit","--key",key,"--output",str(right)],check=True)
            require(left.read_bytes()==right.read_bytes(),"historical generated instrumentation changed: "+key)
        for pair in old_pairs:
            ident=pair["id"];aid,jid,digest=ARTIFACTS[ident]
            job=api("/actions/jobs/"+str(jid))
            expected="historical-upgrade / upgrade ("+", ".join((ident,pair["from"],pair["to"],str(pair["schema"])))+")"
            require(job["run_id"]==RUN and job["name"]==expected and job["status"]=="completed" and job["conclusion"]=="success","historical job mismatch")
            a=api("/actions/artifacts/"+str(aid))
            require(a["name"]=="historical-upgrade-"+ident and a["workflow_run"]["id"]==RUN
                    and a["workflow_run"]["head_sha"]==SOURCE and a["digest"]=="sha256:"+digest and not a["expired"],"historical artifact mismatch")
            archive=root/"pair.zip";api("/actions/artifacts/"+str(aid)+"/zip",archive)
            with checked_zip(archive,digest) as z:read_receipt(z,pair,versions)
            receipts.append({"id":ident,"source_run":RUN,"source_job":jid,"source_artifact":aid,"sha256":digest,
                             "source_head":SOURCE,"origin":versions[pair["from"]]["commit"],"destination":versions[pair["to"]]["commit"],
                             "disposition":"NOT_EXECUTED_NO_IMPACT","material_pass":False})
    out.write_text(json.dumps({"candidate_head":pr["head"]["sha"],"candidate_checkout":git("rev-parse","HEAD").decode().strip(),
                               "equivalent_historical_pairs":receipts,"new_pass_count":0},indent=2)+"\n")
    print("15 historical APK pairs retained; no new PASS. Current-destination pairs must execute.")

if __name__=="__main__":
    main(Path(sys.argv[1]))

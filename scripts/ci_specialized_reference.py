"""Exact merged PR27 specialized proof, for CI-only administrative changes.

No new material PASS and no re-upload as current. Full campaigns and any
product/input change remain outside this reference route.
"""
import hashlib
import json
from pathlib import Path
import tempfile
import os
from ci_private_media_equivalence import SOURCE_HEAD,SOURCE_BASE,SOURCE_RECEIPT,validate_delta,oid,require
from ci_selective_evidence import (verified_repo,original_checkout,latest_job,passed_step,
                                   native_upload,source_upload,REPO)
from ci_incremental import LABS,lab_jobs,material_jobs,historical_selective_proof
from fetch_case_evidence import extract

RUN=49413881120
WORKFLOW=".github/workflows/ci-specialized.yml"

def eligible(ctx):
    if not ctx or ctx[2]!="main":
        return False
    try:
        validate_delta(ctx[3],ctx[4],oid(ctx[3]))
        return True
    except Exception:
        # Unrecognized or incomplete Git proof is never an omission.
        return False

def reference(get,lab,ctx):
    require(eligible(ctx),"Not an exact CI-only transition")
    require(lab in {"matter-android-sdk","offline-narration","historical-upgrade"},"Unknown specialized lab")
    run=get(f"actions/runs/{RUN}")
    require(verified_repo(run,WORKFLOW) and run["id"]==RUN and run["head_sha"]==SOURCE_HEAD
            and run["status"]=="completed" and run["conclusion"]=="success" and run["run_attempt"]==1,
            "Original specialized run identity differs")
    page=get(f"actions/runs/{RUN}/attempts/1/jobs?per_page=100")
    require(page["total_count"]==len(page["jobs"]),"Incomplete original job inventory")
    jobs=lab_jobs(run,lab,page["jobs"])
    require(all(j["run_id"]==RUN and j["head_sha"]==SOURCE_HEAD and j["run_attempt"]==1
                and j["status"]=="completed" and j["conclusion"]=="success" for j in jobs),
            "Original specialized producer failed")
    by={j["name"]:j for j in jobs}
    require(len(by)==len(jobs),"Ambiguous specialized job")
    preferred={"matter-android-sdk":"package-and-load","offline-narration":"generate-and-verify",
               "historical-upgrade":"build-versions"}[lab]
    def log(j):
        return get(f"actions/jobs/{j['id']}/logs",binary=True).decode("utf-8","replace")
    producer=by[preferred]
    checkout,base,number=original_checkout(get,run,producer,log(producer))
    require(base==SOURCE_BASE and number==27,"Wrong original PR identity")
    rows=get(f"actions/runs/{RUN}/artifacts?per_page=100")
    require(rows["total_count"]==len(rows["artifacts"]),"Incomplete specialized artifact inventory")
    records={}
    def artifact(name,job,root):
        j=by[job]
        require(j["conclusion"]=="success","Original uploader failed")
        identifier,size=native_upload(j,log(j),name,"Run actions/upload-artifact@v4")
        data,record=source_upload(get,run,j,name,identifier,size)
        records[name]=record
        if root is not None:
            extract(data,root/name)
    with tempfile.TemporaryDirectory() as tmp:
        root=Path(tmp)
        if lab=="historical-upgrade":
            # Revalidate the original 15 CV receipts + eight actual current
            # APK migration observations. The large APK ZIP is not consumed.
            require(historical_selective_proof(run,jobs,rows["artifacts"],
                    {"checkout":checkout,"base":base,"job":producer["id"]},
                    (27,run["head_branch"],"main",SOURCE_HEAD,SOURCE_BASE)),
                    "Original 23-pair migration union not authenticated")
            records={a["name"]:{"id":a["id"],"digest":a["digest"]} for a in rows["artifacts"]
                     if a["name"].startswith("historical-")}
        elif lab=="offline-narration":
            require(material_jobs(lab,jobs) and passed_step(producer,"Verify signed private media receipt"),
                    "Original independent narration proof absent")
            artifact("offline-narration-evidence",preferred,root)
            files=[p for p in (root/"offline-narration-evidence").rglob("*") if p.is_file()]
            require(len(files)==1 and hashlib.sha256(files[0].read_bytes()).hexdigest()==SOURCE_RECEIPT,
                    "Original signed narration receipt differs")
        else:
            require(material_jobs(lab,jobs) and passed_step(producer,"Run reactivecircus/android-emulator-runner@v2")
                    and passed_step(producer,"Verify signed private media receipt"),
                    "Original Matter application execution absent")
            for name,job in (("embedded-sdk-evidence",preferred),
                             ("matter-production-paa-review","attestation-evidence"),
                             ("matter-sdk-arm64-v8a","upstream (arm64, arm64-v8a)"),
                             ("matter-sdk-x86_64","upstream (x64, x86_64)"),
                             ("matter-virtual-native-emulator-only","virtual-sdk-x64"),
                             ("private-media-matter",preferred)):
                artifact(name,job,root if name in {"embedded-sdk-evidence","private-media-matter"} else None)
            require(any((root/"embedded-sdk-evidence").rglob("*.xml")),"Missing original Matter XML")
            files=[p for p in (root/"private-media-matter").rglob("*") if p.is_file()]
            require(len(files)==1 and hashlib.sha256(files[0].read_bytes()).hexdigest()==SOURCE_RECEIPT,
                    "Original signed Matter receipt differs")
    return {"source_run":RUN,"source_head":SOURCE_HEAD,"producer_checkout":checkout,
            "producer_checkout_job":producer["id"],"source_artifacts":records,
            "material_pass":False,"disposition":"VERIFIED_HISTORICAL_EQUIVALENCE",
            "fresh_production_attestation":False}

#!/usr/bin/env python3
"""Reuse the exact already-approved Matter artifacts for the current PR candidate.
Not a fresh DCL observation or a claim that changed application code passed.
Any changed build input, expired artifact, or digest mismatch fails closed.
"""
import hashlib
import json
import os
import re
from pathlib import Path, PurePosixPath
import stat
import subprocess
import sys
import tempfile
import zipfile

REPO="contaos9999/mundo-magia-br-android"
HEAD="129cecbdf528ac64a3cd3c14ee8e10f4c6689840"
SDK_RUN=47235425432
NATIVE_RUN=47235425353
ARTIFACTS={
    "sdk-arm":(SDK_RUN,15789094414,"matter-sdk-arm64-v8a","ce451223e3d931938d3b5c4f0d4162252ef525bb1d32d2af1b6b7d707a4dcf33"),
    "sdk-x64":(SDK_RUN,15790420478,"matter-sdk-x86_64","a1fcda6beccd7d2ec352848e095b1835e090d5794bb629f2df2f1e75efa647e3"),
    "dcl":(SDK_RUN,15789394150,"matter-production-paa-review","be2e1d56544aced601e2adbbf1b988ab7935160702bc4735cdf40931e5d30b6c"),
    "native-v1.4.2.0":(NATIVE_RUN,15788939803,"native-matter-https-evidence-v1.4.2.0","f34df9b4b3a968a4abb0673f4add36d5adbf6915e44e266c4c75f0a8aab30acd"),
    "native-v1.6.1.0":(NATIVE_RUN,15790196105,"native-matter-https-evidence-v1.6.1.0","fd55a27d022f81b1f42aa1bac69679ea9b320494532c90ac156bfb61bf938100")
}
SDK_INPUTS={
    "integrations/matter/android/commissioning-ipk.patch":"2d622948ce6078eabb5d97e1281681bd4b5abc98",
    "scripts/prepare_matter_android_java_deps.py":"80a91578ef3f8579cd000d91e14b88d0c34197ed",
    "scripts/matter-android-java-deps.sha256":"700abdef17e5f22cc7cab9ff6a22d47efb69ef82",
    "scripts/assemble_matter_android_sdk.py":"b1571ea6d8aab3bb51cabce0b0f6e7979fac9d6e"
}
DCL_INPUTS={
    "scripts/matter_crl_validation.py":"3ef4758896afc9545c32fa47d09d23b6d9eb59ba",
    "scripts/review_matter_crl_pilot.py":"90017ad7545a45a44edb4dbc13fee715e468f772",
    "scripts/audit_matter_revocation_signers.py":"3825471668ad39ad338cedeb2cb686d27271b263",
    "scripts/review_matter_pai_status.py":"4badf6dcb492d5a7a1d0964233e1829918d17595",
    "scripts/review_matter_device_revocation.py":"105a6d3eda8e4c6df28f7d6d5853d7aba747c355",
    "scripts/fetch_matter_paa_snapshot.py":"cfcee72b6af6504c5406e1c0f2fb63d0f84f375a",
    "scripts/fetch_matter_revocation_points.py":"58ca4f282bfa5f61dcbf87272f5738e6af95b923",
    "scripts/fetch_matter_cd_snapshot.py":"411efbeabf8bf0d4721875438b995966e685dc79"
}


def require(ok, why):
    if not ok:
        raise ValueError(why)


def inputs(mode):
    if mode.startswith("native-"):
        tree=subprocess.check_output(["git","rev-parse","HEAD:integrations/matter"],text=True).strip()
        require(tree=="5756f93c919b3d94bb5b8f6ba7b3eb16353e4078","Linux lab source changed")
        return
    for path,expected in (DCL_INPUTS if mode=="dcl" else SDK_INPUTS).items():
        got=subprocess.check_output(["git","hash-object","--",path],text=True).strip()
        require(got==expected,"Previously verified input changed: "+path)


def token_envelope(token):
    # Validate only the ASCII characters safe in the curl config/header, not JWT
    # claims or token length. GitHub installation tokens can now use base64url
    # segments separated by dots (ghs_APPID_JWT).
    return bool(re.fullmatch(r"[A-Za-z0-9_.-]+", token))


def api(path, output=None):
    # curl strips Authorization on cross-origin redirects by default. Never use
    # --location-trusted. Supply secret via stdin, not command-line arguments.
    token=os.environ["GH_TOKEN"]
    require(token_envelope(token),"invalid token envelope")
    command=["curl","--fail","--silent","--show-error","--location","--max-redirs","2",
             "--proto","=https","--proto-redir","=https","--max-time","180","--config","-",
             "https://api.github.com/repos/"+REPO+path]
    config='header = "Authorization: Bearer '+token+'"\nheader = "Accept: application/vnd.github+json"\n'
    if output is not None:
        command.extend(["--output",str(output)])
    completed=subprocess.run(command,input=config.encode(),stdout=subprocess.PIPE,check=True,timeout=190)
    return None if output is not None else json.loads(completed.stdout)


def checked_zip(path,digest):
    require(path.stat().st_size<=64*1024*1024 and hashlib.sha256(path.read_bytes()).hexdigest()==digest,"artifact archive SHA256 mismatch")
    return zipfile.ZipFile(path)


def safe_entries(z):
    names=set()
    total=0
    for item in z.infolist():
        n=item.filename
        parts=PurePosixPath(n).parts
        require(n and not n.startswith("/") and "\\" not in n and ".." not in parts and n not in names
                and not stat.S_ISLNK(item.external_attr>>16),"unsafe artifact path")
        names.add(n);total+=item.file_size
        require(total<=256*1024*1024,"artifact uncompressed size outside bound")
    return names


def restore(mode,out):
    require(os.environ.get("GITHUB_REPOSITORY")==REPO,"unexpected repository")
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    pr=event.get("pull_request",{})
    require(pr.get("number")==20 and pr.get("head",{}).get("ref")=="feat/mmbr-fase-02b-02g"
            and pr.get("head",{}).get("repo",{}).get("full_name")==REPO
            and "ci:full" not in {x["name"] for x in pr.get("labels",[])},"not authorized reuse scope")
    inputs(mode)
    run_id,artifact_id,name,digest=ARTIFACTS[mode]
    run=api("/actions/runs/"+str(run_id))
    require(run["id"]==run_id and run["head_sha"]==HEAD and run["conclusion"]=="success"
            and run["head_repository"]["full_name"]==REPO,"prior run identity mismatch")
    meta=api("/actions/artifacts/"+str(artifact_id))
    require(meta["id"]==artifact_id and meta["name"]==name and not meta["expired"] and meta["digest"]=="sha256:"+digest
            and meta["workflow_run"]["id"]==run_id,"artifact metadata mismatch")
    out.mkdir(parents=True,exist_ok=False)
    with tempfile.TemporaryDirectory() as tmp:
        archive=Path(tmp)/"evidence.zip"
        api("/actions/artifacts/"+str(artifact_id)+"/zip",archive)
        with checked_zip(archive,digest) as z:
            names=safe_entries(z)
            if mode.startswith("sdk-"):
                require({"revision.txt","patch.sha256","SHA256SUMS","LICENSE"}<=names,"SDK metadata absent")
                for n in names:
                    require(n in {"revision.txt","patch.sha256","SHA256SUMS","LICENSE"} or n.startswith(("jars/","jni/")),"unexpected SDK entry")
                    if n.endswith("/"):continue
                    p=out/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(z.read(n))
            elif mode=="dcl":
                p=json.loads(z.read("mmb-crl-pilot/pilot.json"))
                require(p["points_total"]==1803 and p["counts"]=={"UNRESOLVED":1753,"DIRECT_CRL_VERIFIED_FOR_REVIEW":50},"historical review summary mismatch")
                (out/"historical-summary.json").write_text(json.dumps({"observed_at":p["observed_at"],"counts":p["counts"],"points_total":p["points_total"],"fresh_observation":False,"commissioning_authorized":False},indent=2)+"\n")
            else:
                require(names=={"matter-native-evidence.json"},"unexpected Linux evidence entries")
                (out/"matter-native-evidence.json").write_bytes(z.read("matter-native-evidence.json"))
    (out/"reused-reference.json").write_text(json.dumps({"source_head":HEAD,"run_id":run_id,"artifact_id":artifact_id,
        "artifact_sha256":digest,"reused":True,"candidate_application_pass":False},indent=2)+"\n")


if __name__=="__main__":
    if len(sys.argv)!=3 or sys.argv[1] not in ARTIFACTS:
        raise SystemExit("usage: reuse_verified_matter_artifact.py mode output")
    restore(sys.argv[1],Path(sys.argv[2]))

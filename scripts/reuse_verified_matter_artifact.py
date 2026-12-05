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
import xml.etree.ElementTree as ET

REPO="contaos9999/mundo-magia-br-android"
HEAD="129cecbdf528ac64a3cd3c14ee8e10f4c6689840"
SDK_RUN=47235425432
NATIVE_RUN=47235425353
ARTIFACTS={
    "voice":(47372433406,15861985156,"offline-narration-evidence","af7fb067b7848faa090b63204938c8c769d2e9617a6ffb44a63053eb4be0fc08"),
    "virtual":(47355609941,15852568698,"matter-virtual-native-emulator-only","30e88bb90d4da62270ad3c76c91e5c990514db552a3e9be31a53f876e8815252"),
    "sdk-arm":(SDK_RUN,15789094414,"matter-sdk-arm64-v8a","ce451223e3d931938d3b5c4f0d4162252ef525bb1d32d2af1b6b7d707a4dcf33"),
    "sdk-x64":(SDK_RUN,15790420478,"matter-sdk-x86_64","a1fcda6beccd7d2ec352848e095b1835e090d5794bb629f2df2f1e75efa647e3"),
    "dcl":(SDK_RUN,15789394150,"matter-production-paa-review","be2e1d56544aced601e2adbbf1b988ab7935160702bc4735cdf40931e5d30b6c"),
    "native-v1.4.2.0":(NATIVE_RUN,15788939803,"native-matter-https-evidence-v1.4.2.0","f34df9b4b3a968a4abb0673f4add36d5adbf6915e44e266c4c75f0a8aab30acd"),
    "native-v1.6.1.0":(NATIVE_RUN,15790196105,"native-matter-https-evidence-v1.6.1.0","fd55a27d022f81b1f42aa1bac69679ea9b320494532c90ac156bfb61bf938100")
}
SOURCE_HEADS={
    "voice":"3d862e4f6874232bcb07a1d88a70ed605a144371",
    "virtual":"2f8edce3b9f308279856aa9f26c3a2d1a54aa64d",
}
VOICE_INPUTS={
    "core/domain/src/main":"ce343764b230497c3bec9ee863ccd03604c1fa43",
    "core/domain/build.gradle.kts":"f7993a224793464ea3ddcb192545bc20b1accf78",
    "gradle.properties":"97f494ecc3128dddf56c35511d9e3cecbfea8931",
    "build.gradle.kts":"bede94b7af549d42fb5998971461adf171287754",
    "settings.gradle.kts":"cc520d5540b9543346d379d9421cf8469dab1194",
    "scripts/build_offline_narration.py":"d692ac1ad72740a441078794cd8a159689ea2a3e",
    # Original producer run/HEAD/archive remain pinned above. This is the
    # reviewed current workflow input; generation and editorial code unchanged.
    ".github/workflows/offline-narration.yml":"27207b8ae7ce707bd5b6cad64d01be8157c9d44e",
}
VIRTUAL_INPUTS={
    "scripts/build_matter_virtual_android_sdk.sh":"ec1b3d369f6942e1b69de0b6a3157f4a3d0acd7a",
    "scripts/prepare_matter_android_java_deps.py":"80a91578ef3f8579cd000d91e14b88d0c34197ed",
    "scripts/matter-android-java-deps.sha256":"700abdef17e5f22cc7cab9ff6a22d47efb69ef82",
    "integrations/matter/android/commissioning-ipk.patch":"2d622948ce6078eabb5d97e1281681bd4b5abc98",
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
    table={"voice":VOICE_INPUTS,"virtual":VIRTUAL_INPUTS,"dcl":DCL_INPUTS}.get(mode,SDK_INPUTS)
    for path,expected in table.items():
        if Path(path).is_dir():
            require(not subprocess.check_output(["git","status","--porcelain","--untracked-files=all","--",path],text=True).strip(),"Dirty input tree: "+path)
            got=subprocess.check_output(["git","rev-parse","HEAD:"+path],text=True).strip()
        else:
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


def verify_narration(z,names):
    prefix="_temp/mmb-voice/"
    source=prefix+"assets/narration/"
    meta=json.loads(z.read(prefix+"narration-provenance.json"))
    require(meta["locale"]=="pt-BR" and meta["entries"]==255 and meta["humanReview"] is False,"narration provenance mismatch")
    inventory=z.read(source+"inventory.txt").decode("ascii").splitlines()
    clips=meta["clips"]
    require(200<=len(inventory)<=255 and len(inventory)==len(set(inventory))==meta["uniqueFiles"]==len(clips)
            and set(inventory)==set(clips) and all(re.fullmatch("[0-9a-f]{64}",x) for x in inventory),"narration inventory mismatch")
    ids=[]
    for key,row in clips.items():
        require(hashlib.sha256(row["text"].encode("utf-8")).hexdigest()==key
                and row["pronunciationReviewed"] is False and .1<=row["durationSeconds"]<=90,"narration editorial mismatch")
        audio=z.read(source+key+".ogg")
        require(audio.startswith(b"OggS") and hashlib.sha256(audio).hexdigest()==row["sha256"],"narration audio mismatch")
        ids.extend(row["ids"])
    require(len(ids)==len(set(ids))==255 and all(re.fullmatch("[a-zA-Z0-9_:-]+",i) for i in ids),"narration IDs mismatch")
    expected={"assets/narration/inventory.txt"}|{"assets/narration/"+k+".ogg" for k in inventory}
    rows=z.read(prefix+"SHA256SUMS").decode("ascii").splitlines()
    require(len(rows)==len(expected) and all(re.fullmatch("[0-9a-f]{64}  [a-zA-Z0-9_./-]+",x) for x in rows),"narration sums malformed")
    sums={line[66:]:line[:64] for line in rows}
    require(set(sums)==expected and all(hashlib.sha256(z.read(prefix+p)).hexdigest()==d for p,d in sums.items()),"narration sums mismatch")
    selected=expected|{"SHA256SUMS","narration-provenance.json","tool-packages.txt"}
    require({n[len(prefix):] for n in names if n.startswith(prefix) and not n.endswith("/")}==selected,"unexpected narration entry")
    reports=[n for n in names if n.endswith(".xml") and "/androidTest-results/connected/" in n]
    require(len(reports)==1,"narration XML absent")
    suite=ET.fromstring(z.read(reports[0]))
    require(suite.attrib.get("name")=="br.com.mundomagia.app.PackagedNarrationTest" and suite.attrib.get("tests")=="1"
            and all(suite.attrib.get(k)=="0" for k in ("failures","errors","skipped"))
            and len(suite.findall("testcase"))==1 and suite.find("testcase").attrib.get("name")=="everyCanonicalClipIsPackagedAndPlaybackIsRevocable"
            and not any(list(suite.iter(k)) for k in ("failure","error","skipped")),"narration producer test not passed")
    return {p:z.read(prefix+p) for p in selected}


def verify_virtual(z,names):
    expected={"jni/x86_64/libCHIPController.so","jni/x86_64/libc++_shared.so"}
    selected=expected|{"LICENSE","SHA256SUMS","purpose.txt","revision.txt","base-patch.sha256","builder.sha256"}
    require(names==selected,"unexpected virtual SDK entry")
    require(z.read("purpose.txt").decode().strip()=="virtual-matter-emulator-only-v1"
            and z.read("revision.txt").decode().strip()=="3bcdd56ba54fb88b2afb4bfef575014671df7aa7","virtual SDK identity mismatch")
    for meta,src in (("base-patch.sha256","integrations/matter/android/commissioning-ipk.patch"),("builder.sha256","scripts/build_matter_virtual_android_sdk.sh")):
        require(z.read(meta).decode().strip()==hashlib.sha256(Path(src).read_bytes()).hexdigest(),"virtual SDK source mismatch")
    rows=z.read("SHA256SUMS").decode("ascii").splitlines()
    require(len(rows)==2 and all(re.fullmatch("[0-9a-f]{64}  [a-zA-Z0-9_./+-]+",x) for x in rows),"virtual SDK sums malformed")
    sums={line[66:]:line[:64] for line in rows}
    require(set(sums)==expected and all(z.read(p).startswith(b"\x7fELF") and hashlib.sha256(z.read(p)).hexdigest()==d for p,d in sums.items()),"virtual SDK native mismatch")
    return {p:z.read(p) for p in selected}


def restore(mode,out):
    require(os.environ.get("GITHUB_REPOSITORY")==REPO,"unexpected repository")
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    pr=event.get("pull_request",{})
    pr_scope = (pr.get("number") == 20 and pr.get("head", {}).get("ref") == "feat/mmbr-fase-02b-02g"
                and pr.get("head", {}).get("repo", {}).get("full_name") == REPO
                and "ci:full" not in {x["name"] for x in pr.get("labels", [])})
    lab_ref = "refs/heads/ci/phase02-matter-sdk-04e6369"
    lab_scope = (mode in {"sdk-arm", "sdk-x64"}
                 and os.environ.get("GITHUB_EVENT_NAME") == "push"
                 and os.environ.get("GITHUB_REF") == lab_ref and event.get("ref") == lab_ref
                 and event.get("repository", {}).get("full_name") == REPO
                 and event.get("after") == os.environ.get("GITHUB_SHA")
                 and subprocess.check_output(["git", "rev-parse", "HEAD^"], text=True).strip()
                     == "04e636910bb346ac7a50378a46be31fd17a60aae")
    require(pr_scope or lab_scope, "not authorized reuse scope")
    inputs(mode)
    run_id,artifact_id,name,digest=ARTIFACTS[mode]
    run=api("/actions/runs/"+str(run_id))
    source_head=SOURCE_HEADS.get(mode,HEAD)
    require(run["id"]==run_id and run["head_sha"]==source_head and run["conclusion"]=="success"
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
            if mode in {"voice","virtual"}:
                files=verify_narration(z,names) if mode=="voice" else verify_virtual(z,names)
                for n,data in files.items():
                    p=out/n;p.parent.mkdir(parents=True,exist_ok=True);p.write_bytes(data)
            elif mode.startswith("sdk-"):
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
    (out/"reused-reference.json").write_text(json.dumps({"source_head":source_head,"run_id":run_id,"artifact_id":artifact_id,
        "artifact_sha256":digest,"reused":True,"candidate_application_pass":False},indent=2)+"\n")


if __name__=="__main__":
    if len(sys.argv)!=3 or sys.argv[1] not in ARTIFACTS:
        raise SystemExit("usage: reuse_verified_matter_artifact.py mode output")
    restore(sys.argv[1],Path(sys.argv[2]))

#!/usr/bin/env python3
"""One source producer per internal PR. Consumers verify the exact immutable
Actions artifact, not merely the presence of a native cache."""
import json, os, re, subprocess, sys, tempfile, time
from pathlib import Path
from reuse_verified_matter_artifact import api, checked_zip, safe_entries, require, REPO
from wait_android_dependency_cache import matching
from verify_pin_kdf import verify, checkout, NDK, FILES, REPORTS

def build(out):
    sdk=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    require(sdk,"Android SDK missing")
    ndk=Path(sdk)/"ndk"/NDK
    if not (ndk/"source.properties").is_file():
        subprocess.run(["sdkmanager","ndk;"+NDK],check=True)
    subprocess.run(["bash","scripts/build_pin_kdf.sh",str(out)],env={**os.environ,"ANDROID_NDK_ROOT":str(ndk)},check=True)

def scope():
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    pr=event.get("pull_request")
    if (os.environ.get("GITHUB_EVENT_NAME")=="pull_request" and pr and
        os.environ.get("GITHUB_REPOSITORY")==REPO and
        pr["head"]["repo"]["full_name"]==REPO and pr["base"]["repo"]["full_name"]==REPO and
        pr["base"]["ref"]!="main"):
        head,base=pr["head"]["sha"],pr["base"]["sha"]
        require(all(re.fullmatch("[0-9a-f]{40}",x) for x in (head,base)),"invalid candidate")
        return pr["number"],head,base
    return None

def restore(out,identity):
    num,head,base=identity
    deadline=time.monotonic()+1800
    while time.monotonic()<deadline:
        runs=api("/actions/workflows/android.yml/runs?event=pull_request&head_sha="+head+"&per_page=20")["workflow_runs"]
        matches=[r for r in runs if matching(r,num,head,base)]
        if matches:
            run=max(matches,key=lambda r:r["id"])
            jobs=api("/actions/runs/"+str(run["id"])+"/jobs?per_page=100")["jobs"]
            producers=[j for j in jobs if j["name"]=="build"]
            require(len(producers)<=1,"ambiguous PIN producer")
            if producers and producers[0]["status"]=="completed":
                job=producers[0]
                if job["conclusion"]=="skipped":
                    # Only if the Android gate was explicitly routed away:
                    # build locally rather than treating a skipped job as PASS.
                    build(out);return
                require(job["conclusion"]=="success","canonical PIN producer failed")
                require(any(s["name"]=="Publish canonical PIN native artifact" and s["conclusion"]=="success" for s in job["steps"]),"producer publication absent")
                rows=api("/actions/runs/"+str(run["id"])+"/artifacts?name=pin-native-canonical&per_page=100")["artifacts"]
                require(len(rows)==1,"canonical artifact missing or ambiguous")
                meta=rows[0]
                d=meta.get("digest","")
                require(meta["name"]=="pin-native-canonical" and not meta["expired"] and
                        meta["workflow_run"]["id"]==run["id"] and re.fullmatch("sha256:[0-9a-f]{64}",d),"native artifact metadata mismatch")
                with tempfile.TemporaryDirectory() as td:
                    archive=Path(td)/"artifact.zip"
                    api("/actions/artifacts/"+str(meta["id"])+"/zip",archive)
                    with checked_zip(archive,d[7:]) as z:
                        names=safe_entries(z)
                        files={name for name in names if not name.endswith("/")}
                        require(files==FILES|REPORTS|{"SHA256SUMS","provenance.json"},"unexpected native archive entries")
                        out.mkdir(parents=True,exist_ok=False)
                        for name in files:
                            dst=out/name;dst.parent.mkdir(parents=True,exist_ok=True);dst.write_bytes(z.read(name))
                verify(out,checkout())
                print("Verified native artifact:",meta["id"],d,"producer",run["id"])
                return
            if run["status"]=="completed":
                raise ValueError("Android run completed without valid PIN producer")
        time.sleep(20)
    raise TimeoutError("Exact canonical PIN producer not available; no duplicate compile")

def main():
    require(len(sys.argv)==2 and sys.argv[1] in {"produce","consume","downloaded"},"invalid operation")
    out=Path(os.environ["RUNNER_TEMP"])/"mmb-pin-native"
    mode=sys.argv[1]
    if mode=="produce":
        build(out)
    elif mode=="consume":
        identity=scope()
        if identity: restore(out,identity)
        else: build(out)
    verify(out,checkout())
    with open(os.environ["GITHUB_ENV"],"a") as fh:
        fh.write(f"MMB_PIN_NATIVE_DIR={out}\n")
if __name__=="__main__":
    main()

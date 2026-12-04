#!/usr/bin/env python3
"""Wait for an existing exact-candidate build, not a dispatch or rerun."""
import json
import os
import re
import time
from pathlib import Path
from reuse_verified_matter_artifact import api,require,REPO

def candidate(event):
    pr=event["pull_request"]
    num=pr["number"]
    require(num in (10,20) and pr["head"]["repo"]["full_name"]==REPO
            and pr["head"]["ref"]=={10:"feat/advanced-independent",20:"feat/mmbr-fase-02b-02g"}[num],"unexpected cache producer scope")
    head=pr["head"]["sha"];base=pr["base"]["sha"]
    require(all(re.fullmatch("[0-9a-f]{40}",x) for x in (head,base)),"invalid candidate SHA")
    return num,head,base

def matching(run,num,head,base):
    return (run.get("head_sha")==head and run.get("event")=="pull_request"
            and run.get("path")==".github/workflows/android.yml"
            and run.get("head_repository",{}).get("full_name")==REPO
            and run.get("repository",{}).get("full_name")==REPO
            and any(p.get("number")==num and p.get("head",{}).get("sha")==head and p.get("base",{}).get("sha")==base
                    for p in run.get("pull_requests",[])))

def main():
    require(os.environ.get("GITHUB_REPOSITORY")==REPO,"wrong repository")
    num,head,base=candidate(json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text()))
    deadline=time.monotonic()+900
    while time.monotonic()<deadline:
        runs=api("/actions/workflows/android.yml/runs?event=pull_request&head_sha="+head+"&per_page=20")["workflow_runs"]
        matches=[r for r in runs if matching(r,num,head,base)]
        if matches:
            run=max(matches,key=lambda r:r["id"])
            jobs=api("/actions/runs/"+str(run["id"])+"/jobs?per_page=100")["jobs"]
            builds=[j for j in jobs if j["name"]=="build"]
            require(len(builds)<=1,"ambiguous dependency producer")
            if builds and builds[0]["status"]=="completed":
                job=builds[0]
                require(job["conclusion"]=="success","Android dependency producer failed; not repeating Maven resolution")
                require(any(s["name"]=="Publish exact Gradle dependency cache from successful build" and s["conclusion"]=="success" for s in job["steps"])
                        or any(s["name"]=="Restore exact trusted Gradle dependency cache" and s["conclusion"]=="success" for s in job["steps"]),
                        "dependency cache producer steps absent")
                print("Existing Android build approved; restore exact dependency cache.")
                return
            if run["status"]=="completed":
                raise ValueError("Android run completed without a successful dependency producer")
        time.sleep(30)
    raise TimeoutError("Exact dependency producer not ready within 15 minutes; no additional workflow dispatched.")

if __name__=="__main__":
    main()

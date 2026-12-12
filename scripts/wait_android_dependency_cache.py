#!/usr/bin/env python3
"""Wait for existing exact-candidate API 35 instrumentation, including UTP."""
import json
import os
import re
import time
from pathlib import Path
from reuse_verified_matter_artifact import api,require,REPO

def candidate(event):
    pr=event["pull_request"]
    num=pr["number"]
    known = num in (10,20) and pr["head"]["ref"]=={10:"feat/advanced-independent",20:"feat/mmbr-fase-02b-02g"}.get(num)
    phase = (pr["head"]["ref"] in {"feat/mmbr-phase05-essential", "feat/mmbr-phase06-home"}
             and pr["base"]["ref"] == "feat/mmbr-phase03-transport"
             and pr["base"]["repo"]["full_name"] == REPO
             and "ci:full" not in {x["name"] for x in pr["labels"]})
    pr23 = (num == 23 and event.get("repository", {}).get("full_name") == REPO
            and pr["head"]["ref"] == "feat/mmbr-phase03-transport"
            and pr["base"]["ref"] == "feat/mmbr-gesture-first"
            and pr["base"]["repo"]["full_name"] == REPO
            and pr["base"]["sha"] == "468bc84edfe58e5afc7982a8a919fe921599886a"
            and "ci:full" not in {x["name"] for x in pr["labels"]})
    require((known or phase or pr23) and pr["head"]["repo"]["full_name"]==REPO,"unexpected cache producer scope")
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
    deadline=time.monotonic()+1800
    while time.monotonic()<deadline:
        runs=api("/actions/workflows/android.yml/runs?event=pull_request&head_sha="+head+"&per_page=20")["workflow_runs"]
        matches=[r for r in runs if matching(r,num,head,base)]
        if matches:
            run=max(matches,key=lambda r:r["id"])
            jobs=api("/actions/runs/"+str(run["id"])+"/jobs?per_page=100")["jobs"]
            prerequisites=[j for j in jobs if j["name"]=="build"]
            require(len(prerequisites)<=1,"ambiguous Android build producer")
            if prerequisites and prerequisites[0]["status"]=="completed":
                require(prerequisites[0]["conclusion"]=="success","Android build producer failed; no duplicate Maven resolution")
            builds=[j for j in jobs if j["name"]=="android-instrumented (35)"]
            require(len(builds)<=1,"ambiguous dependency producer")
            if builds and builds[0]["status"]=="completed":
                job=builds[0]
                require(job["conclusion"]=="success","API 35 instrumentation dependency producer failed; not repeating Maven resolution")
                require(any(s["name"]=="Publish instrumented Gradle dependency cache after successful API 35 tests" and s["conclusion"]=="success" for s in job["steps"]),
                        "complete instrumented cache producer step absent")
                print("Existing API 35 instrumentation approved; restore complete exact dependency cache.")
                return
            if run["status"]=="completed":
                raise ValueError("Android run completed without a successful dependency producer")
        time.sleep(30)
    raise TimeoutError("Exact instrumented dependency producer not ready within 30 minutes; no additional workflow dispatched.")

if __name__=="__main__":
    main()

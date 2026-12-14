"""Exact internal PR cache namespace. Public pinned bytes only, never test evidence."""
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

REPO = "contaos9999/mundo-magia-br-android"
REPO_ID = 1476775999
OID = re.compile(r"[0-9a-f]{40}")

def git(*args):
    return subprocess.check_output(["git", *args], stderr=subprocess.PIPE, text=True).strip()

def identity(event, env, read_git=git):
    pr=event.get("pull_request") or {}
    head,base=pr.get("head") or {},pr.get("base") or {}
    if (env.get("GITHUB_EVENT_NAME")!="pull_request" or env.get("GITHUB_REPOSITORY")!=REPO
        or env.get("GITHUB_REPOSITORY_ID")!=str(REPO_ID)
        or event.get("action") not in {"opened","synchronize","reopened"}
        or any(not isinstance(x,dict) or x.get("id")!=REPO_ID or x.get("full_name")!=REPO
               for x in (event.get("repository"),head.get("repo"),base.get("repo")))
        or type(pr.get("number")) is not int or pr["number"]<=0
        or not isinstance(head.get("ref"),str) or not head["ref"] or head["ref"]==base.get("ref")
        or "ci:full" in {x["name"] for x in pr.get("labels",[])}):
        return None
    h,b,m=head.get("sha",""),base.get("sha",""),env.get("GITHUB_SHA","")
    if not all(isinstance(v,str) and OID.fullmatch(v) for v in (h,b,m)):
        return None
    if read_git("rev-parse","HEAD")!=m or read_git("rev-list","--parents","-n","1","HEAD").split()!=[m,b,h]:
        return None
    tree=read_git("rev-parse","HEAD^{tree}")
    if not OID.fullmatch(tree) or read_git("rev-parse",h+"^{tree}")!=tree:
        return None
    # A merge tree may be identical without the base being an ancestor.
    if read_git("merge-base",b,h)!=b:
        return None
    return pr["number"],h,b,m,tree

def key_for(event,env,pin_sha,read_git=git):
    ident=identity(event,env,read_git)
    if ident is None:
        return None
    if not re.fullmatch(r"[0-9a-f]{64}",pin_sha):
        raise ValueError("invalid manifest digest")
    if env.get("RUNNER_OS")!="Linux" or env.get("RUNNER_ARCH")!="X64":
        return None
    return "mmb-public-ksp-v2-"+str(REPO_ID)+"-"+"-".join(map(str,ident))+"-"+pin_sha

def main():
    key=None
    try:
        event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        pins=Path(__file__).with_name("ksp_recovery.sha256").read_bytes()
        key=key_for(event,os.environ,hashlib.sha256(pins).hexdigest())
    except (OSError,ValueError,TypeError,KeyError,subprocess.SubprocessError):
        # Optional acceleration only. No evidence, secret or test is skipped.
        print("PUBLIC_KSP_CACHE_INELIGIBLE")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
        out.write("eligible="+("true" if key else "false")+"\n")
        if key: out.write("key="+key+"\n")
    if key: print("PUBLIC_KSP_CACHE_CONTEXT_VERIFIED; NOT_MATERIAL_PASS")

if __name__=="__main__":
    main()

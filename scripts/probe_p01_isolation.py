#!/usr/bin/env python3
"""Synthetic same-host DAC probe. No credentials, persistent accounts or PASS P01.
Run only from a trusted Linux administrator context, never from candidate code.
"""
import argparse
import grp
import json
import os
from pathlib import Path
import pwd
import shutil
import subprocess
import sys
import tempfile

CHILD = r'''
import json, os, sys
from pathlib import Path
root=Path(sys.argv[1]); role=sys.argv[2]; uid=int(sys.argv[3]); other=int(sys.argv[4])
checks={}
def denied(name, action):
    try: action()
    except PermissionError: checks[name]=True
    else: checks[name]=False
status=dict(line.split(":",1) for line in Path("/proc/self/status").read_text().splitlines() if ":" in line)
checks["identity"] = os.getresuid()==(uid,)*3 and os.getresgid()==(uid,)*3 and not os.getgroups()
checks["no_privileges"] = status["NoNewPrivs"].strip()=="1" and all(int(status[k],16)==0 for k in ("CapEff","CapPrm","CapInh","CapAmb","CapBnd"))
denied("no_root_uid", lambda: os.setuid(0))
denied("no_root_gid", lambda: os.setgid(0))
denied("no_signer_group", lambda: os.setgroups([other]))
denied("trusted_code_write", lambda: (root/"trusted/verifier.py").write_text("changed"))
denied("trusted_directory_write", lambda: (root/"trusted/new.py").touch())
if role=="build":
    checks["build_workspace_write"]=(root/"build/output").write_text("fixture")==7
    denied("secret_read", lambda: (root/"signer/dummy.key").read_bytes())
    denied("secret_write", lambda: (root/"signer/dummy.key").write_text("changed"))
    denied("secret_list", lambda: list((root/"signer").iterdir()))
    denied("secret_chmod", lambda: (root/"signer").chmod(0o777))
    denied("secret_rename", lambda: (root/"signer").rename(root/"moved"))
    denied("no_signer_uid", lambda: os.setuid(other))
    denied("handoff_replace", lambda: (root/"handoff/evidence.json").write_text("changed"))
else:
    checks["own_secret_read"]=(root/"signer/dummy.key").read_text()=="synthetic-not-a-key"
    checks["trusted_handoff_read"]=(root/"handoff/evidence.json").read_text()=="{}"
    denied("build_workspace_write", lambda: (root/"build/output").write_text("changed"))
print(json.dumps(checks,sort_keys=True))
'''


def free_id(start):
    for uid in range(start, 65534):
        try: pwd.getpwuid(uid)
        except KeyError: pass
        else: continue
        try: grp.getgrgid(uid)
        except KeyError: return uid
    raise RuntimeError("No unused numeric identity")


def probe():
    if sys.platform != "linux" or os.geteuid()!=0 or not shutil.which("setpriv"):
        raise RuntimeError("Trusted administrator and Linux setpriv required; do not elevate candidate code")
    build=free_id(61000); signer=free_id(build+1)
    with tempfile.TemporaryDirectory(prefix="mmbr-p01-", dir="/tmp") as temp:
        root=Path(temp); root.chmod(0o755)
        for name, uid, gid, mode in (("build",build,build,0o700),("signer",signer,signer,0o700),
                                      ("trusted",0,0,0o755),("handoff",0,signer,0o750)):
            p=root/name; p.mkdir(); os.chown(p,uid,gid); p.chmod(mode)
        for name, content, uid, gid, mode in (("signer/dummy.key","synthetic-not-a-key",signer,signer,0o600),
                ("trusted/verifier.py","# synthetic fixture",0,0,0o444),("handoff/evidence.json","{}",0,signer,0o440)):
            p=root/name; p.write_text(content); os.chown(p,uid,gid); p.chmod(mode)
        results={}
        for role,uid,other in (("build",build,signer),("signer",signer,build)):
            cmd=["setpriv",f"--reuid={uid}",f"--regid={uid}","--clear-groups","--no-new-privs",
                 "--bounding-set=-all","--inh-caps=-all","--ambient-caps=-all",sys.executable,"-I","-c",CHILD,str(root),role,str(uid),str(other)]
            run=subprocess.run(cmd,capture_output=True,text=True,check=True,timeout=15,cwd=temp,
                               env={"PATH":"/usr/bin:/bin","LANG":"C.UTF-8"},close_fds=True)
            results[role]=json.loads(run.stdout)
        passed=sum(v is True for checks in results.values() for v in checks.values())
        total=sum(len(checks) for checks in results.values())
        return {"scope":"synthetic_same_host_DAC_only","checks":results,"passed":passed,"total":total,
                "production_p01_pass":False,"persistent_storage_verified":False,
                "work_environment_verified":False}


if __name__=="__main__":
    argparse.ArgumentParser(description=__doc__).parse_args()
    result=probe(); print(json.dumps(result,sort_keys=True,indent=2))
    sys.exit(0 if result["passed"]==result["total"] else 1)

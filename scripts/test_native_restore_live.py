"""Read-only live native artifact audit: no compiler or native build."""
import hashlib
import json
import os
from pathlib import Path
import subprocess
import tempfile
from ci_incremental import api, context, git, restore_native

def main():
    root=Path.cwd()
    audit_dir=root/"native-audit"
    audit_dir.mkdir()
    raw=subprocess.run(["git","merge-base","--is-ancestor","HEAD^","HEAD"],capture_output=True,text=True)
    record={"raw_git_returncode":raw.returncode,"raw_git_dubious_ownership":"dubious ownership" in raw.stderr,
            "workspace_owner":root.stat().st_uid,"process_uid":os.getuid()}
    print("Container Git preflight:",json.dumps(record))
    pr=api("/pulls/24")
    head=pr["head"]["sha"]
    assert head==os.environ["MMB_NATIVE_AUDIT_HEAD"],head
    assert pr["base"]["sha"]==os.environ["MMB_NATIVE_AUDIT_BASE"]
    original=git("rev-parse","HEAD").decode().strip()
    # Actual official tree and API metadata; only the staging event envelope
    # is synthesized. Production still uses the genuine PR event.
    git("checkout","--detach",head)
    try:
        with tempfile.TemporaryDirectory() as tmp:
            event=Path(tmp)/"event.json"
            event.write_text(json.dumps({"action":"synchronize","pull_request":pr}))
            os.environ.update(GITHUB_EVENT_NAME="pull_request",GITHUB_EVENT_PATH=str(event),GITHUB_OUTPUT=tmp+"/output")
            diagnostic={}
            assert context(diagnostic),diagnostic
            record["context"]=diagnostic
            for mode in ("arm64-v8a","x86_64","virtual"):
                out=Path(tmp)/mode
                restore_native(mode,out)
                decision=json.loads(Path("ci-native-decision.json").read_text())
                (audit_dir/(mode+"-decision.json")).write_text(json.dumps(decision,indent=2)+"\n")
                assert decision["reason"]=="VERIFIED_NATIVE_BYTES",decision
                receipt=json.loads(Path("ci-native-reuse.json").read_text())
                assert receipt["candidate_head"]==head and receipt["candidate_application_pass"] is False
                for line in (out/"SHA256SUMS").read_text().splitlines():
                    digest,name=line.split("  ",1)
                    assert hashlib.sha256((out/name).read_bytes()).hexdigest()==digest
                (audit_dir/(mode+"-receipt.json")).write_text(json.dumps(receipt,indent=2)+"\n")
                print("Restored and independently hashed:",mode,receipt["source_artifact"])
    finally:
        (audit_dir/"git-preflight.json").write_text(json.dumps(record,indent=2)+"\n")
        git("checkout","--detach",original)

if __name__=="__main__":
    main()

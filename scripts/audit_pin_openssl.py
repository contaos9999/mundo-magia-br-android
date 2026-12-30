#!/usr/bin/env python3
"""Query OSV for the exact pinned OpenSSL upstream Git revision, in addition
to the Maven inventory. A zero response is not proof of absence of all CVEs."""
import json, subprocess, sys
from pathlib import Path
from security_osv import query_batch, send
from verify_pin_kdf import UPSTREAM_COMMIT, SOURCE_SHA

OPENSSL_GIT="https://github.com/openssl/openssl.git"
# One reviewed finding, one source revision. Anything else keeps blocking.
ACCEPTED={
    "CVE-2026-72896":{
        "commit":"938b2b47eb2a7c2d12fd0f23aa14b560249883ca",
        "fixed_tag":"openssl-3.5.11",
        "reason":"Low severity, CCM only (key set before IV/tag/L). pin_kdf.c calls only PKCS5_PBKDF2_HMAC. "
                 "No fixed 3.5 release existed on 2026-12-30. Accepted by the project owner on 2026-12-30.",
    },
}

def released(tag):
    """True when upstream published the tag. A failed query raises, so the audit fails closed."""
    ref="refs/tags/"+tag
    out=subprocess.run(["git","ls-remote",OPENSSL_GIT,ref],check=True,capture_output=True,text=True,timeout=90).stdout
    return any(line.split("\t")[-1]==ref for line in out.splitlines())

def review(ids,commit,is_released=released):
    """Split findings into blocking and accepted. An exception ends by itself once the fix is released."""
    blocking,accepted=[],[]
    for i in sorted(set(ids)):
        rule=ACCEPTED.get(i)
        if rule and rule["commit"]==commit and not is_released(rule["fixed_tag"]):
            accepted.append({"id":i,"until":rule["fixed_tag"],"reason":rule["reason"]})
        else:
            blocking.append(i)
    return blocking,accepted

def main(target):
    ids=sorted(set(query_batch([{"commit":UPSTREAM_COMMIT}],send)[0]))
    blocking,accepted=review(ids,UPSTREAM_COMMIT)
    Path(target).write_text(json.dumps({"component":"OpenSSL 3.5.10","commit":UPSTREAM_COMMIT,
        "source_sha256":SOURCE_SHA,"source":"OSV commit query","vulnerabilityIds":ids,
        "blocking":blocking,"accepted":accepted},indent=2)+"\n")
    print("OpenSSL revision OSV findings:",len(ids),"blocking:",blocking,"accepted:",[a["id"] for a in accepted])
    return 1 if blocking else 0

if __name__=="__main__": sys.exit(main(sys.argv[1]))

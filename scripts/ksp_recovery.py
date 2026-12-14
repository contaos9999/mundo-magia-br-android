"""Recover only historically pinned public KSP artifacts; no general Maven mirror.
A local Gradle cache is an untrusted byte source, not evidence or a PASS.
"""
import concurrent.futures
import hashlib
import os
from pathlib import Path
import re
import sys
import urllib.request

MIRROR = "https://maven-central.storage-download.googleapis.com/maven2/"
MAX_BYTES = 64 * 1024 * 1024

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ValueError("unexpected Maven redirect")

def read_pins(path):
    rows = []
    for line in path.read_text().splitlines():
        match = re.fullmatch(r"([0-9a-f]{64})  (com/google/devtools/ksp/([a-z-]+)/([0-9.]+-[0-9.]+)/([a-z0-9.-]+))", line)
        if not match:
            raise ValueError("invalid KSP pin")
        digest, rel, module, version, filename = match.groups()
        if filename not in {f"{module}-{version}.{ext}" for ext in ("jar","pom","module")}:
            raise ValueError("invalid artifact identity")
        rows.append((rel,digest,module,version,filename))
    if len(rows) != 14 or len({r[0] for r in rows}) != 14:
        raise ValueError("incomplete or duplicate KSP pins")
    return rows

def verified(data,digest):
    return len(data) <= MAX_BYTES and hashlib.sha256(data).hexdigest() == digest

def bounded_read(stream):
    data = stream.read(MAX_BYTES+1)
    if len(data) > MAX_BYTES:
        raise ValueError("oversized KSP artifact")
    return data

def get_artifact(row, cache, opener):
    rel,digest,module,version,filename = row
    for path in sorted((cache/"com.google.devtools.ksp"/module/version).glob("*/"+filename)):
        if path.is_symlink() or not path.is_file():
            continue
        try:
            with path.open("rb") as stream:
                data = bounded_read(stream)
            if verified(data,digest):
                return data
        except (OSError,ValueError):
            continue
    with opener.open(MIRROR+rel, timeout=25) as stream:
        data = bounded_read(stream)
    if not verified(data,digest):
        raise ValueError("KSP artifact integrity mismatch: "+rel)
    return data

def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: ksp_recovery.py EMPTY_DIRECTORY")
    root = Path(sys.argv[1])
    if not root.is_dir() or root.is_symlink() or any(root.iterdir()):
        raise ValueError("KSP recovery requires a new empty directory")
    rows=read_pins(Path(__file__).with_name("ksp_recovery.sha256"))
    cache=Path(os.environ.get("GRADLE_USER_HOME",str(Path.home()/".gradle")))/"caches/modules-2/files-2.1"
    def copy(row):
        data=get_artifact(row,cache,urllib.request.build_opener(NoRedirect()))
        dest=root/row[0]
        dest.parent.mkdir(parents=True,exist_ok=True)
        with dest.open("xb") as stream:
            stream.write(data)
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        list(pool.map(copy,rows))
    print("Verified pinned KSP artifacts: "+str(len(rows)))

if __name__ == "__main__":
    main()

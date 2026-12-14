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

def cached_bytes(path, root, digest):
    try:
        # Never follow a cache-controlled symlink outside the declared root.
        if path.is_symlink() or not path.is_file() or path.resolve()!=path.absolute():
            return None
        if not path.resolve().is_relative_to(root.resolve()):
            return None
        with path.open("rb") as stream:
            data=bounded_read(stream)
        return data if verified(data,digest) else None
    except (OSError,ValueError):
        return None

def local_artifact(row, cache, shared=None):
    rel,digest,module,version,filename = row
    if shared is not None:
        data=cached_bytes(shared/rel,shared,digest)
        if data is not None:
            return data
    for path in sorted((cache/"com.google.devtools.ksp"/module/version).glob("*/"+filename)):
        data=cached_bytes(path,cache,digest)
        if data is not None:
            return data
    return None

def get_artifact(row, cache, opener, shared=None):
    rel,digest,*_=row
    data=local_artifact(row,cache,shared)
    if data is not None:
        return data
    with opener.open(MIRROR+rel, timeout=25) as stream:
        data = bounded_read(stream)
    if not verified(data,digest):
        raise ValueError("KSP artifact integrity mismatch: "+rel)
    return data

def main():
    cache_only=len(sys.argv)==3 and sys.argv[1]=="--cache-only"
    if not cache_only and len(sys.argv)!=2:
        raise SystemExit("usage: ksp_recovery.py [--cache-only] EMPTY_DIRECTORY")
    root = Path(sys.argv[-1])
    if not root.is_dir() or root.is_symlink() or any(root.iterdir()):
        raise ValueError("KSP recovery requires a new empty directory")
    rows=read_pins(Path(__file__).with_name("ksp_recovery.sha256"))
    cache=Path(os.environ.get("GRADLE_USER_HOME",str(Path.home()/".gradle")))/"caches/modules-2/files-2.1"
    shared_path=os.environ.get("MMB_KSP_SHARED_CACHE")
    shared=Path(shared_path) if shared_path and not cache_only else None
    def copy(row):
        data=(local_artifact(row,cache) if cache_only else
              get_artifact(row,cache,urllib.request.build_opener(NoRedirect()),shared))
        if data is None:
            return 0
        dest=root/row[0]
        dest.parent.mkdir(parents=True,exist_ok=True)
        with dest.open("xb") as stream:
            stream.write(data)
        return 1
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        count=sum(pool.map(copy,rows))
    if not cache_only and count!=len(rows):
        raise ValueError("incomplete pinned KSP recovery")
    print("Verified pinned KSP artifacts: "+str(count))
    if cache_only:
        with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
            out.write("available="+("true" if count else "false")+"\n")

if __name__ == "__main__":
    main()

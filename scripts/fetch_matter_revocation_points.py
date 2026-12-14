#!/usr/bin/env python3
"""Capture DCL revocation-point metadata for review without following untrusted URLs."""
import datetime as dt
import hashlib
import json
import sys
import urllib.parse
from pathlib import Path
from fetch_matter_paa_snapshot import get, ORIGIN

def collect(out, fetch=get):
    if out.exists():
        raise ValueError("Output must be new")
    rows, seen = [], set()
    path = "/dcl/pki/revocation-points"
    for _ in range(100):
        response = fetch(path)
        page = response["PkiRevocationDistributionPoint"]
        if not isinstance(page, list) or len(rows)+len(page)>4096:
            raise ValueError("Invalid revocation metadata")
        rows.extend(page)
        cursor = (response.get("pagination") or {}).get("next_key")
        if not cursor:
            break
        if not isinstance(cursor,str) or len(cursor)>2048 or cursor in seen:
            raise ValueError("Invalid cursor")
        seen.add(cursor)
        path = "/dcl/pki/revocation-points?" + urllib.parse.urlencode({"pagination.key":cursor})
    else:
        raise ValueError("Incomplete pagination")
    out.mkdir(parents=True)
    raw = json.dumps(rows, sort_keys=True, indent=2).encode()
    (out/"revocation-points.json").write_bytes(raw)
    manifest = {"source":ORIGIN,"observed_at":dt.datetime.now(dt.timezone.utc).isoformat(),
                "points":len(rows),"sha256":hashlib.sha256(raw).hexdigest(),
                "crls_fetched":0,"crls_verified":0,"commissioning_authorized":False}
    (out/"review.json").write_text(json.dumps(manifest,indent=2)+"\n")
    print(f"Collected {len(rows)} revocation point records; CRLs not verified.")

if __name__ == "__main__":
    collect(Path(sys.argv[1]))

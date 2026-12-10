#!/usr/bin/env python3
"""Query OSV for the exact pinned OpenSSL upstream Git revision, in addition
to the Maven inventory. A zero response is not proof of absence of all CVEs."""
import json, sys
from pathlib import Path
from security_osv import query_batch, send
from verify_pin_kdf import UPSTREAM_COMMIT, SOURCE_SHA

ids=sorted(set(query_batch([{"commit":UPSTREAM_COMMIT}],send)[0]))
Path(sys.argv[1]).write_text(json.dumps({"component":"OpenSSL 3.5.10","commit":UPSTREAM_COMMIT,
    "source_sha256":SOURCE_SHA,"source":"OSV commit query","vulnerabilityIds":ids},indent=2)+"\n")
print("OpenSSL revision OSV findings:",len(ids))
sys.exit(1 if ids else 0)

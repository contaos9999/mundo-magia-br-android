#!/usr/bin/env python3
"""Allow exactly one online fallback only for an offline cache resolution miss.

This is a build-orchestration guard, not a test-result waiver. The second build
must succeed normally. Never retry a compiler, test, signing or other task failure.
"""
import re
import sys
from pathlib import Path

CACHE = re.compile(r"No cached version .+ available(?: for offline mode)?\.")
KSP = re.compile(r"could not resolve plugin artifact .com\.google\.devtools\.ksp:", re.I)
TASK = re.compile(r"^> Task (\S+) FAILED\s*$", re.M)
DENY = re.compile(r"tests? completed, .*failed|^e: |Compilation error|Compilation failed|There were failing tests|Could not GET|Could not HEAD|PKIX|checksum mismatch", re.M | re.I)

def cache_miss_only(log):
    if DENY.search(log) or not (CACHE.search(log) or KSP.search(log)):
        return False
    tasks = TASK.findall(log)
    if not tasks:
        return True  # prior configuration/plugin-resolution recovery
    if tasks != [":app:checkDebugAarMetadata"]:
        return False
    # Observed failure: AAR metadata task never reached validation because its
    # input dependency graph could not be resolved in offline mode.
    if "Execution failed for task ':app:checkDebugAarMetadata'." not in log:
        return False
    if "Could not resolve all files for configuration ':app:debugRuntimeClasspath'." not in log:
        return False
    blocks = re.split(r"(?m)^\s+> Could not resolve ", log)[1:]
    return bool(blocks) and all(CACHE.search(block) for block in blocks)

if __name__ == "__main__":
    sys.exit(0 if len(sys.argv) == 2 and cache_miss_only(Path(sys.argv[1]).read_text(errors="replace")) else 1)

#!/usr/bin/env python3
"""Allow one online recovery only for an offline dependency-resolution failure.

An AAR metadata task can fail because its input artifacts are missing, before
any metadata comparison runs. Do not treat that as a compilation/test failure,
but fail closed for other failed tasks, actual metadata errors or test results.
"""
import re
import sys
from pathlib import Path

AAR_TASKS = frozenset({
    ":app:checkDebugAarMetadata",
    ":app:checkDebugAndroidTestAarMetadata",
})

def recoverable(log: str) -> bool:
    log = re.sub(r"\x1b\[[0-9;]*m", "", log)
    failed = set(re.findall(r"^> Task (\S+) FAILED\s*$", log, re.M))
    if failed - AAR_TASKS:
        return False
    if re.search(r"^e:|Compilation error|\btests? completed, .*failed|AssertionError|FAILURES!!!|AAR metadata compatibility|[0-9]+ issues? (?:was|were) found when checking AAR metadata", log, re.M | re.I):
        return False
    missing = bool(re.search(r"No cached version of [^\r\n]+ available for offline mode\.", log))
    configuration = bool(re.search(r"Could not resolve all files for configuration ':app:(?:debugRuntimeClasspath|debugAndroidTestRuntimeClasspath)'", log))
    ksp = ("Plugin [id: 'com.google.devtools.ksp', version: '2.0.21-1.0.28'" in log
           and "could not resolve plugin artifact 'com.google.devtools.ksp:" in log)
    return missing and configuration or (not failed and ksp)

if __name__ == "__main__":
    sys.exit(0 if len(sys.argv) == 2 and recoverable(Path(sys.argv[1]).read_text(errors="replace")) else 1)

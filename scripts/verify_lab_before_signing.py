#!/usr/bin/env python3
"""Run by the owner, from a checkout of protected public main, before signing anything.

The private laboratory has no branch protection, so its own checks can be edited by whoever
writes to it. This compares the laboratory from outside against a digest recorded here.
"""
import argparse
import hashlib
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import governance_evidence as evidence
from verify_ai_review import require

LAB = "contaos9999/mundo-magia-br-private-lab"
CONTROL = (".github/", "scripts/", "docs/v3u-")


def control_digest(entries):
    rows = sorted([e["path"], e["mode"], e["sha"]] for e in entries
                  if e["type"] != "tree" and e["path"].startswith(CONTROL))
    require(rows, "No control files found")
    return evidence.digest(rows)


def check(get, commit, run_id, workflow, expected_digest):
    data = get(f"repos/{LAB}/git/trees/{commit}?recursive=1")
    require(data.get("truncated") is False, "Truncated tree")
    require(control_digest(data["tree"]) == expected_digest, "Laboratory controls differ from the audited set")
    run = get(f"repos/{LAB}/actions/runs/{run_id}")
    require(run["head_sha"] == commit, "Run belongs to another commit")
    require(run["path"].split("@")[0] == workflow, "Run belongs to another workflow")
    require(run["run_attempt"] == 1, "Run was repeated; review it again")
    require(run["status"] == "completed" and run["conclusion"] == "success", "Run not successful")
    return True


def main():
    import subprocess
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("commit", "run-id", "workflow", "control-digest"):
        parser.add_argument("--" + name, required=True)
    a = parser.parse_args()
    get = lambda path: json.loads(subprocess.check_output(["gh", "api", "--method", "GET", path]))
    check(get, a.commit, a.run_id, a.workflow, a.control_digest)
    print("LAB_CONTROLS_AND_RUN_MATCH; SIGNING_IS_STILL_THE_OWNERS_DECISION")


if __name__ == "__main__":
    main()

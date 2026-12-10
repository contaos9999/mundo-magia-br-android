"""Conservative CI routing: only an exact allowlist of non-runtime documents."""
from pathlib import Path
import re
import subprocess
import sys

SAFE_DOCS = frozenset({
    "AGENTS.md",
    "README.md",
    "docs/auditoria/AUDITORIA_FASE_01.md",
    "docs/ci/CI_ECO.md",
})


def intermediate_base(base_ref):
    return base_ref == "feat/advanced-independent" or bool(re.fullmatch(r"feat/mmbr-[a-z0-9][a-z0-9-]*", base_ref))


def documentation_only(base_ref, paths):
    # Never skip Android on main, unknown bases, empty diffs, or mixed changes.
    return intermediate_base(base_ref) and bool(paths) and all(
        path in SAFE_DOCS for path in paths
    )


def changed_paths(base_sha, head_sha):
    # No rename detection: a source file renamed to a document remains visible.
    raw = subprocess.check_output([
        "git", "diff", "--no-renames", "--name-only", "-z",
        base_sha + "..." + head_sha, "--",
    ])
    return [part.decode("utf-8", errors="strict") for part in raw.split(b"\0") if part]


def main():
    base_ref, base_sha, head_sha, output, summary = sys.argv[1:]
    # Main, push, dispatch and explicit full campaigns take the full route.
    # No PR SHAs are required for non-PR events.
    doc_only = False
    if intermediate_base(base_ref):
        paths = changed_paths(base_sha, head_sha)
        subprocess.run(["git", "diff", "--check", base_sha + "..." + head_sha, "--"], check=True)
        doc_only = documentation_only(base_ref, paths)
    with Path(output).open("a", encoding="utf-8") as stream:
        stream.write("run_android=" + ("false" if doc_only else "true") + "\n")
    with Path(summary).open("a", encoding="utf-8") as stream:
        stream.write("CI scope: " + ("DOCUMENTATION ONLY; Android NOT EXECUTED by design; no material PASS." if doc_only else "FUNCTIONAL OR UNKNOWN; full Android required.") + "\n")
    return 0


if __name__ == "__main__":
    sys.exit(main())

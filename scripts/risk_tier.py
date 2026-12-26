#!/usr/bin/env python3
"""Classify a change. Fail closed: anything not listed as low/medium risk is high risk."""
import re
import subprocess
import sys

APP = "app/src/main/"
LOW_MEDIUM = tuple(re.compile(p) for p in (
    r"docs/(?!ci/|governanca/).+\.(md|png|jpg|webp)",
    r"[A-Z_]+\.md",
    APP + r"res/(drawable|drawable-nodpi|mipmap-[a-z]+|values|values-[a-zA-Z-]+)/(?!.*(security|backup|network)).+\.(webp|png|jpg|xml)",
    APP + r"java/br/com/mundomagia/app/(About[A-Za-z]*|MagicSceneLayout|MagicGuidance|RestorationFeatureCards)\.kt",
))


def tier(paths):
    paths = [p for p in paths if p]
    if paths and all(any(r.fullmatch(p) for r in LOW_MEDIUM) for p in paths):
        return "baixo-medio"
    return "alto"


def changed(base, head):
    # --no-renames: a moved sensitive file must still appear under its old path.
    out = subprocess.check_output(["git", "diff", "--name-only", "--no-renames", "-z", base + "..." + head])
    return out.decode("utf-8").split("\0")


if __name__ == "__main__":
    print(tier(changed(sys.argv[1], sys.argv[2])))

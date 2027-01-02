#!/usr/bin/env python3
"""Actions that are not GitHub's own run from a fixed commit: a tag can be moved by whoever takes over their repository."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
found = 0
for path in sorted((ROOT / ".github/workflows").glob("*.yml")):
    for action in re.findall(r"(?m)^ *(?:- )?uses: *['\"]?([^\s'\"]+)", path.read_text()):
        if action.startswith(("./", "actions/", "github/")):
            continue
        found += 1
        assert re.fullmatch(r"[^@]+@[0-9a-f]{40}", action), f"{path.name}: {action} sem commit fixo"
assert found, "nenhuma ação de terceiros encontrada"
print(f"{found} ações de terceiros com commit fixo")

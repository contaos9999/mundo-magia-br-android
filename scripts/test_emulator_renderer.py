#!/usr/bin/env python3
"""Every test emulator draws with ANGLE. With the older software renderer (the runner's default) the whole
Android 15/16 emulator froze while drawing the home header with the current Compose: 3 of 3 series, against
none in 75 rounds with ANGLE. Phones have neither renderer."""
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
runners = 0
for path in sorted((ROOT / ".github/workflows").glob("*.yml")):
    for step in re.split(r"(?m)^ +- (?=uses:|name:|run:|if:)", path.read_text())[1:]:
        if "uses: reactivecircus/android-emulator-runner@" in step:
            runners += 1
            options = re.search(r"emulator-options: (.*)", step)
            assert options and "-gpu swangle" in options[1], f"{path.name}: emulador sem -gpu swangle"
assert runners, "nenhum emulador encontrado"
assert '"-gpu", "swangle"' in (ROOT / "scripts/hosted_emulator_pool.py").read_text()
print(f"{runners} emuladores desenham com ANGLE")

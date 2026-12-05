#!/usr/bin/env bash
set -euo pipefail

out="$PWD/phase02-evidence"
mkdir -p "$out"
suite_rc=0
bash scripts/run_homeassistant_lab.sh --adventure-cast-only || suite_rc=$?

cast_rc=0
python3 - "$out/cast-android.jsonl" <<'PY' || cast_rc=$?
from pathlib import Path
import json
import re
import sys

root = Path("app/build/outputs/androidTest-results/connected")
logs = list(root.rglob("logcat*androidCastEmitsOnlyAuthorizedFramesForWebReceiver*.txt"))
assert len(logs) == 1, logs
frames = re.findall(r"I MMBCastProof:\s+(\{[^\n]+\})", logs[0].read_text(errors="replace"))
assert len(frames) == 2, "Expected exactly two frames emitted through the Android grant"
for frame in frames:
    json.loads(frame)
Path(sys.argv[1]).write_text("\n".join(frames) + "\n", encoding="utf-8")
PY
if (( cast_rc == 0 )); then
  node tv-receiver/android-wire.test.cjs "$out/cast-android.jsonl" | tee "$out/cast-web-result.txt" || cast_rc=$?
fi
printf 'android_suite_exit=%s\ncast_web_exit=%s\n' "$suite_rc" "$cast_rc" > "$out/joined-status.txt"

# Run the wand proof once, inside the existing packet-capture boundary.
serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" {print $1}')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
runner=br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner
adb -s "$serial" install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
bash scripts/prepare_offline_capture.sh "$serial" "$out/capture-backend"
wand_rc=0
timeout 120s bash scripts/capture_offline_case.sh "$serial" "$runner" \
  'br.com.mundomagia.app.MainNavigationTest#virtualWandEffectAndVersionedDiagnosticUnderNetworkCapture' "$out/wand-capture" "$out/capture-backend/command.txt" || wand_rc=$?
printf 'wand_capture_exit=%s\n' "$wand_rc" >> "$out/joined-status.txt"
(( suite_rc == 0 && cast_rc == 0 && wand_rc == 0 ))

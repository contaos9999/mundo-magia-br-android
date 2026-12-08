#!/usr/bin/env bash
set -euo pipefail

out="$PWD/phase02-evidence"
mkdir -p "$out"
[[ $# -le 1 ]]
case "${1:-}" in
  "") mode=--adventure-cast-only ;;
  --adventure-and-offline-only) mode=--adventure-only ;;
  --wand-only) mode=wand-only ;;
  --f04-offline-only) mode=f04-offline ;;
  *) exit 2 ;;
esac
suite_rc=0
if [[ "$mode" != wand-only && "$mode" != f04-offline ]]; then
  bash scripts/run_homeassistant_lab.sh "$mode" || suite_rc=$?
fi

cast_rc=0
if [[ "$mode" == --adventure-cast-only ]]; then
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
fi
printf 'android_suite_exit=%s\ncast_web_exit=%s\n' "$suite_rc" "$cast_rc" > "$out/joined-status.txt"

# Run the wand proof once, inside the existing packet-capture boundary.
serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" {print $1}')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
runner=br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner
bash scripts/prepare_offline_capture.sh "$serial" "$out/capture-backend"
# The emulator is disposable. This fence leaves the local capture control
# reachable while keeping Internet and multicast outside the wand test.
fence=MMBPHASE2OFFLINE
cleanup_fence() {
  for tools in iptables ip6tables; do
    adb -s "$serial" shell "$tools -w 5 -D OUTPUT -j $fence" >/dev/null 2>&1 || true
    adb -s "$serial" shell "$tools -w 5 -F $fence" >/dev/null 2>&1 || true
    adb -s "$serial" shell "$tools -w 5 -X $fence" >/dev/null 2>&1 || true
  done
}
trap cleanup_fence EXIT
for tools in iptables ip6tables; do
  adb -s "$serial" shell "$tools -w 5 -N $fence"
  adb -s "$serial" shell "$tools -w 5 -A $fence -o lo -j RETURN"
  if [[ "$tools" == iptables ]]; then
    adb -s "$serial" shell "$tools -w 5 -A $fence -d 10.0.2.2/32 -j RETURN"
  fi
  adb -s "$serial" shell "$tools -w 5 -A $fence -j DROP"
  adb -s "$serial" shell "$tools -w 5 -I OUTPUT 1 -j $fence"
  adb -s "$serial" shell "$tools -w 5 -S $fence" > "$out/fence-$tools.txt"
done
adb -s "$serial" shell am force-stop com.google.android.inputmethod.latin
if [[ "$mode" == wand-only || "$mode" == f04-offline ]]; then
  # Let any connection from Android boot drain while the host builds the APKs.
  bash scripts/run_gradle_checked.sh :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
fi
adb -s "$serial" install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
wand_rc=0
timeout 120s bash scripts/capture_offline_case.sh "$serial" "$runner" \
  'br.com.mundomagia.app.MainNavigationTest#virtualWandEffectAndVersionedDiagnosticUnderNetworkCapture' "$out/wand-capture" "$out/capture-backend/command.txt" || wand_rc=$?
printf 'wand_capture_exit=%s\n' "$wand_rc" >> "$out/joined-status.txt"
offline_rc=0
if [[ "$mode" == f04-offline ]]; then
  printf 'checkout=%s\nrun=%s\nattempt=%s\n' "$(git rev-parse HEAD)" "${GITHUB_RUN_ID:-local}" "${GITHUB_RUN_ATTEMPT:-local}" > "$out/f04-provenance.txt"
  sha256sum app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >> "$out/f04-provenance.txt"
  # Capture each exact method under the existing dual-stack fence and positive
  # control. The simulation is intentionally not proof of a physical BLE link.
  for test in \
    'br.com.mundomagia.app.OfflineMaterialTest#catalogueAccentedSearchFavoritesPersistAndRemainIsolated' \
    'br.com.mundomagia.app.CatalogueLumosJourneyTest#lumosGuidePersistsOneRecognizedAttemptAndNeverCreditsButtonChoiceOrReplay' \
    'br.com.mundomagia.app.GestureGameJourneyTest#quizProgressRequiresMatchingGestureAndLiveContextWithMicrophoneDenied'; do
    method="${test##*#}"
    code=0
    timeout 180s bash scripts/capture_offline_case.sh "$serial" "$runner" "$test" "$out/$method" "$out/capture-backend/command.txt" || code=$?
    printf '%s exit=%s\n' "$test" "$code" >> "$out/f04-offline-index.txt"
    if (( code != 0 )); then offline_rc=1; fi
  done
fi
(( suite_rc == 0 && cast_rc == 0 && wand_rc == 0 && offline_rc == 0 ))

#!/usr/bin/env bash
set -euo pipefail
# Temporary CI-only TLS root, no external server and no production credential.
root="$(mktemp -d)"
assets=app/src/androidTest/assets
mkdir -p "$assets"
umask 077
cleanup() {
  if [ -n "${pid:-}" ]; then kill "$pid" 2>/dev/null || true; fi
  rm -f "$assets/mmb-room-fixture.pem" "$assets/mmb-room-fixture-key.txt" "$assets/mmb-league-fixture.txt"
  rm -rf "$root"
}
trap cleanup EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=MMB-ci-room \
  -addext subjectAltName=IP:10.0.2.2,IP:127.0.0.1 \
  -keyout "$root/key.pem" -out "$root/cert.pem" >/dev/null 2>&1
openssl rand -hex 32 > "$root/owner"
cp "$root/cert.pem" "$assets/mmb-room-fixture.pem"
cp "$root/owner" "$assets/mmb-room-fixture-key.txt"
mkdir -m 700 "$root/league"
python3 - "$root/league/players.json" "$assets/mmb-league-fixture.txt" <<'LEAGUE_FIXTURE'
import hashlib
import json
import secrets
import sys
from pathlib import Path
players = {name: secrets.token_hex(32) for name in ("host", "guest")}
Path(sys.argv[1]).write_text(json.dumps({
    name: hashlib.sha256(key.encode()).hexdigest() for name, key in players.items()
}))
Path(sys.argv[2]).write_text("\n".join(players.values()) + "\n")
LEAGUE_FIXTURE
python3 integrations/multiplayer/server.py --league-directory "$root/league" --host 127.0.0.1 --port 8443 --cert "$root/cert.pem" --key "$root/key.pem" --owner-key-file "$root/owner" &
pid=$!
for attempt in $(seq 1 20); do
  if openssl s_client -connect 127.0.0.1:8443 -CAfile "$root/cert.pem" -verify_return_error </dev/null >/dev/null 2>&1; then break; fi
  kill -0 "$pid"
  sleep 1
done
kill -0 "$pid"
suite_rc=0
narration_args=()
if [[ -n "${MMB_NARRATION_DIR:-}" ]]; then
  test -f "$MMB_NARRATION_DIR/SHA256SUMS"
  narration_args=(-PmmbNarrationDir="$MMB_NARRATION_DIR")
fi
# A frozen system process (not the app) shows an error window that keeps the focus until someone taps it,
# and every later test that touches the screen fails. Google's own test images ship with this setting on.
# A crash or freeze of the app itself still fails its test.
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
bash scripts/run_gradle_checked.sh "${narration_args[@]}" :app:connectedDebugAndroidTest --no-daemon || suite_rc=$?
# adb waits forever for a device that is gone, and the job would end without saying what happened.
if [ "$suite_rc" -ne 0 ] && ! timeout 30 adb shell true; then
  echo "::error::O emulador caiu durante os testes."
  echo "Últimos testes que deixaram registro:"
  find app/build/outputs/androidTest-results -name 'logcat-*' -printf '%TT %f\n' | sort | tail -n 5 || true
  pgrep -a qemu || echo "O processo do emulador não existe mais."
  free -m || true
  sudo -n dmesg 2>/dev/null | grep -iE 'out of memory|killed process|segfault|qemu' | tail -n 10 || true
  exit "$suite_rc"
fi
if [ "$suite_rc" -ne 0 ]; then
  echo "Janela em foco e travamentos registrados pelo Android:"
  adb shell dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' || true
  adb logcat -b events -d | grep -E 'am_anr|am_crash' | cut -c1-300 | tail -n 20 || true
fi
# One dedicated capture on the already-running API 35 emulator, not another workflow.
# The existing Android artifact carries the raw receipts; unresolved privacy evidence
# is kept separate from XML adjudication and is never converted to a contract PASS.
if [[ "$(adb shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]]; then
  out="$PWD/app/build/outputs/androidTest-results/connected/privacy-capture"
  mkdir -p "$out"
  (
    set -euo pipefail
    serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" {print $1}')"
    [[ "$serial" =~ ^emulator-[0-9]+$ ]] || exit 2
    if ! command -v tcpdump >/dev/null; then sudo apt-get install -y --no-install-recommends tcpdump || exit 3; fi
    # Connected Gradle may uninstall the test APK; reinstall the already-built artifacts.
    if ! adb -s "$serial" shell pm list instrumentation | grep -F 'br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner'; then
      adb -s "$serial" install -r -t app/build/outputs/apk/debug/app-debug.apk || exit 4
      adb -s "$serial" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk || exit 5
    fi
    if ! timeout 90s bash scripts/prepare_offline_capture.sh "$serial" "$out/backend" > "$out/backend-setup.log" 2>&1; then
      printf "UNADJUDICATED: device-wide capture backend unavailable\n" >> "$out/capture-index.txt"
      exit 7
    fi
    for case in 'OfflineMaterialTest#catalogueAccentedSearchFavoritesPersistAndRemainIsolated' 'OfflineMaterialTest#simulatedGestureThroughRealPolicyAndFakeEffectPort' 'Phase02PrivacyMaterialTest#gestureWorksWithoutMicrophoneAndPlaybackCannotSupplyInput'; do
      name="${case##*#}"
      rc=0
      timeout 120s bash scripts/capture_offline_case.sh "$serial" br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner "br.com.mundomagia.app.$case" "$out/$name" "$out/backend/command.txt" > "$out/$name.log" 2>&1 || rc=$?
      printf '%s exit=%s\n' "$case" "$rc" >> "$out/capture-index.txt"
    done
    adb -s "$serial" shell rm -rf /data/local/tmp/mmb-capture-tool || true
  ) || printf 'UNADJUDICATED: setup failed (exit=%s)\n' "$?" >> "$out/capture-index.txt"
  test -s "$out/capture-index.txt" || printf 'UNADJUDICATED: no capture receipt\n' > "$out/capture-index.txt"
fi

# Preserve the original suite verdict. Privacy evidence is independent and never masks failure.
exit "$suite_rc"

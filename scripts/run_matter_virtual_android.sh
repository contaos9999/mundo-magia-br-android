#!/usr/bin/env bash
# Explicit emulator-only interop using verified production JARs and isolated lab JNI.
set -euo pipefail
umask 077
if [[ $# != 4 ]]; then
  echo "usage: $0 <verified-sdk-dir> <pinned-software-light> <pinned-chip-cert> <lab-native-dir>" >&2
  exit 2
fi
sdk="$(realpath "$1")"
light="$(realpath "$2")"
chip_cert="$(realpath "$3")"
lab="$(realpath "$4")"
test "$(cat "$lab/purpose.txt")" = virtual-matter-emulator-only-v1
(cd "$lab"; sha256sum -c SHA256SUMS)
test -x "$light" && test -x "$chip_cert"
test -s "$sdk/SHA256SUMS"
test "$(cat "$sdk/revision.txt")" = 3bcdd56ba54fb88b2afb4bfef575014671df7aa7
(cd "$sdk"; sha256sum -c SHA256SUMS)
serial="${ANDROID_SERIAL:-}"
if [[ -z "$serial" ]]; then
  mapfile -t emulators < <(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2 == "device" {print $1}')
  [[ ${#emulators[@]} == 1 ]]
  serial="${emulators[0]}"
fi
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
export ANDROID_SERIAL="$serial"
test "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" = 1
tmp="$(mktemp -d)"
pid=""
cleanup() {
  if [[ -n "$pid" ]]; then kill "$pid" 2>/dev/null || true; wait "$pid" 2>/dev/null || true; fi
  adb -s "$serial" uninstall br.com.mundomagia.app.matterlab.test >/dev/null 2>&1 || true
  adb -s "$serial" uninstall br.com.mundomagia.app.matterlab >/dev/null 2>&1 || true
  rm -rf app/build/matter-virtual-lab/outputs/apk "$tmp"
}
trap cleanup EXIT
python3 scripts/matter_virtual_fixture.py "$tmp/fixture" "$chip_cert"
"$light" --vendor-id 65521 --product-id 32768 --discriminator 3840 --passcode 20202021 \
    --KVS "$tmp/light.kvs" --dac_provider "$tmp/fixture/dac-provider.json" >"$tmp/light.log" 2>&1 &
pid=$!
sleep 5
kill -0 "$pid"
# Do not use any production account, fallback or retry on transport failure.
args=()
if [[ -n "${MMB_NARRATION_DIR:-}" ]]; then args+=("-PmmbNarrationDir=$MMB_NARRATION_DIR"); fi
bash scripts/run_gradle_checked.sh -PmmbMatterAndroidSdkDir="$sdk" "${args[@]}" \
  -PmmbMatterVirtualNativeDir="$lab" \
  -PmmbMatterInteropFixtureDir="$tmp/fixture/android-test-assets" \
  -Pandroid.testInstrumentationRunnerArguments.class=br.com.mundomagia.app.NativeMatterVirtualInteropTest \
  -Pandroid.testInstrumentationRunnerArguments.mmbVirtualHost=10.0.2.2 \
  :app:connectedDebugAndroidTest --no-daemon
python3 - <<'PY'
import zipfile
from pathlib import Path
apks=list(Path('app/build/matter-virtual-lab/outputs/apk/debug').glob('*.apk'))
assert len(apks)==1
with zipfile.ZipFile(apks[0]) as app:
    assert 'lib/x86_64/libCHIPController.so' in app.namelist()
    assert not any(n.startswith('lib/arm64-v8a/') for n in app.namelist())
    assert not any('matter-virtual-lab' in n or 'dac-provider.json' in n for n in app.namelist())
PY
echo "Virtual Android interoperability test executed; inspect instrumented XML for proof."

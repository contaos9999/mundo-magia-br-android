#!/usr/bin/env bash
set -euo pipefail
out="$PWD/phase02-evidence"
mkdir -p "$out"
suite_rc=0
bash scripts/run_gradle_checked.sh "-PmmbMatterAndroidSdkDir=$RUNNER_TEMP/mmb-matter" "-Pandroid.testInstrumentationRunnerArguments.class=$SELECTED_TESTS" :app:connectedDebugAndroidTest --no-daemon || suite_rc=$?
# Reuse the already compiled APKs. Never install a recognizer model or open a microphone.
serial="$(adb devices | awk '$1 ~ /^emulator-[0-9]+$/ && $2=="device" {print $1}')"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
[[ "$(adb -s "$serial" shell getprop ro.kernel.qemu | tr -d '\r')" == 1 ]]
[[ "$(adb -s "$serial" shell getprop ro.build.version.sdk | tr -d '\r')" == 35 ]]
adb -s "$serial" install -r -t app/build/outputs/apk/debug/app-debug.apk
adb -s "$serial" install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb -s "$serial" shell pm grant br.com.mundomagia.app android.permission.RECORD_AUDIO
cleanup(){ adb -s "$serial" shell pm revoke br.com.mundomagia.app android.permission.RECORD_AUDIO >/dev/null 2>&1 || true; }
trap cleanup EXIT
method='grantedMicrophoneWithoutForegroundCannotStartLocalRecognition'
class='br.com.mundomagia.app.Phase02PrivacyMaterialTest'
mic_rc=0
timeout 120s adb -s "$serial" shell am instrument -w -r -e class "$class#$method" -e mmbCapture true br.com.mundomagia.app.test/androidx.test.runner.AndroidJUnitRunner >"$out/microphone-instrumentation.txt" 2>&1 || mic_rc=$?
python3 - "$mic_rc" "$out" <<'PY'
import pathlib, re, sys
out=pathlib.Path(sys.argv[2])
s=(out/"microphone-instrumentation.txt").read_text(errors="replace")
# Require the actual exact method's start/finish, success and no failure/skip.
ok=(sys.argv[1]=="0" and "OK (1 test)" in s
    and s.count("INSTRUMENTATION_STATUS: test=grantedMicrophoneWithoutForegroundCannotStartLocalRecognition")==2
    and s.count("INSTRUMENTATION_STATUS: class=br.com.mundomagia.app.Phase02PrivacyMaterialTest")==2
    and re.findall(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)",s)==["1","0"]
    and "INSTRUMENTATION_CODE: -1" in s
    and not re.search(r"FAILURES!!!|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED|shortMsg=",s))
(out/"microphone-status.txt").write_text("PASS\n" if ok else "FAIL_OR_INCONCLUSIVE\n")
if not ok: raise SystemExit(1)
PY
exit "$suite_rc"

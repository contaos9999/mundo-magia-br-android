#!/usr/bin/env bash
set -euo pipefail
: "${PAIR_ID:?}" "${ORIGIN:?}" "${DESTINATION:?}" "${ORIGIN_SCHEMA:?}"
root="$(pwd)/historical-apks"
mkdir -p historical-results
(cd "$root"; sha256sum -c SHA256SUMS)
app=br.com.mundomagia.app
testapp="$app.test"
runner="$testapp/androidx.test.runner.AndroidJUnitRunner"
clazz="$app.HistoricalUpgradeTest"
adb uninstall "$testapp" >/dev/null 2>&1 || true
adb uninstall "$app" >/dev/null 2>&1 || true
adb install "$root/$ORIGIN/app.apk"
adb install "$root/$ORIGIN/test.apk"
adb shell am instrument -w -r -e class "$clazz#seed" "$runner" | tee "historical-results/$PAIR_ID-seed.txt"
grep -Eq 'OK \(1 test\)' "historical-results/$PAIR_ID-seed.txt"
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' "historical-results/$PAIR_ID-seed.txt"
adb shell am force-stop "$app"
adb uninstall "$testapp"
# Actual Android package replacement, no data clearing, no downgrade flag.
adb install -r "$root/$DESTINATION/app.apk"
adb install "$root/$DESTINATION/test.apk"
adb shell am instrument -w -r -e originSchema "$ORIGIN_SCHEMA" -e class "$clazz#verify" "$runner" | tee "historical-results/$PAIR_ID-verify.txt"
grep -Eq 'OK \(1 test\)' "historical-results/$PAIR_ID-verify.txt"
! grep -Eq 'FAILURES|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED' "historical-results/$PAIR_ID-verify.txt"
cp "$root/$ORIGIN/provenance.txt" "historical-results/$PAIR_ID-origin.txt"
cp "$root/$DESTINATION/provenance.txt" "historical-results/$PAIR_ID-destination.txt"
printf '%s\n' "PASS actual APK replacement $PAIR_ID" | tee "historical-results/$PAIR_ID-result.txt"

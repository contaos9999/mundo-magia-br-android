#!/usr/bin/env bash
set -euo pipefail
umask 077
candidate=83a08453338ea0c3361c1e781ff49d60317b8756
mkdir -p rnf13-results
test "$(git rev-parse HEAD^)" = "$candidate"
# Prove that the isolated evidence commit changes no production source.
test "$(git diff --name-only "$candidate" HEAD | sort)" = "$(printf '%s\n' \
  .github/workflows/home-assistant-native.yml \
  app/src/androidTest/java/br/com/mundomagia/app/Rnf13ProcessDeathTest.kt \
  scripts/rnf13_process_death_lab.py \
  scripts/run_rnf13_process_death_lab.sh | sort)"
git diff --exit-code "$candidate" HEAD -- app/src/main core app/build.gradle.kts settings.gradle.kts matrizes
printf 'candidate=%s\nevidenceCommit=%s\nrun=%s\nattempt=%s\n' "$candidate" \
  "$(git rev-parse HEAD)" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" > rnf13-results/provenance.txt
fixture="$(mktemp -d -t mmb-rnf13.XXXXXXXX)"
overlay=app/src/debug
assets=app/src/androidTest/assets
test ! -e "$overlay"
test ! -e "$assets/rnf13-token.txt"
cleanup() {
  rm -rf "$fixture" "$overlay"
  rm -f "$assets/rnf13-token.txt"
}
trap cleanup EXIT
mkdir -p "$overlay/res/raw" "$overlay/res/xml" "$assets"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=MMB-RNF13-CI \
  -addext subjectAltName=IP:10.0.2.2,IP:127.0.0.1 \
  -keyout "$fixture/key.pem" -out "$fixture/certificate.pem" >/dev/null 2>&1
python3 -c 'import secrets; print(secrets.token_urlsafe(32))' > "$fixture/token.txt"
cp "$fixture/token.txt" "$assets/rnf13-token.txt"
cp "$fixture/certificate.pem" "$overlay/res/raw/rnf13_ci.pem"
cat > "$overlay/AndroidManifest.xml" <<'MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:networkSecurityConfig="@xml/rnf13_network" />
</manifest>
MANIFEST
cat > "$overlay/res/xml/rnf13_network.xml" <<'NETWORK'
<network-security-config>
    <domain-config cleartextTrafficPermitted="false">
        <domain includeSubdomains="false">10.0.2.2</domain>
        <trust-anchors><certificates src="@raw/rnf13_ci" /></trust-anchors>
    </domain-config>
</network-security-config>
NETWORK
python3 -m py_compile scripts/rnf13_process_death_lab.py
bash scripts/run_gradle_checked.sh :app:assembleDebug :app:assembleDebugAndroidTest --no-daemon
app=br.com.mundomagia.app
adb uninstall "$app.test" >/dev/null 2>&1 || true
adb uninstall "$app" >/dev/null 2>&1 || true
adb install app/build/outputs/apk/debug/app-debug.apk
adb install app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell getprop ro.build.version.sdk >> rnf13-results/provenance.txt
sha256sum app/build/outputs/apk/debug/app-debug.apk \
  app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >> rnf13-results/provenance.txt
python3 scripts/rnf13_process_death_lab.py "$fixture"

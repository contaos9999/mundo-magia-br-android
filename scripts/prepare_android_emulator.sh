#!/usr/bin/env bash
# Bounded SDK provisioning, never rerun instrumentation or relax a test.
set -euo pipefail
api="${1:?Android API required}"
[[ "$api" =~ ^(31|33|34|35)$ ]]
: "${ANDROID_HOME:?Android SDK location required}"
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
install() {
  local rc
  set +e
  sdkmanager --install emulator "system-images;android-${api};google_apis;x86_64" --channel=0 2>&1 | tee "$log"
  rc=${PIPESTATUS[0]}
  set -e
  return "$rc"
}
if install; then
  :
else
  rc=$?
  if ! grep -Fq 'Premature EOF' "$log"; then
    exit "$rc"
  fi
  echo "::warning::Android SDK package transfer interrupted before any test; one bounded provisioning retry."
  sleep 30
  install || exit $?
fi
test -x "$ANDROID_HOME/emulator/emulator"
test -s "$ANDROID_HOME/system-images/android-$api/google_apis/x86_64/system.img"
"$ANDROID_HOME/emulator/emulator" -version

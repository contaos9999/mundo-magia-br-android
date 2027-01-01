#!/usr/bin/env bash
set -euo pipefail
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
export ANDROID_HOME="$root/sdk" PATH="$root/bin:$PATH" CALLS="$root/calls" WAITS="$root/waits" PULSE="$root/pulse" APT_CALLS="$root/apt-calls"
mkdir -p "$root/bin" "$ANDROID_HOME/emulator" "$ANDROID_HOME/system-images/android-35/google_apis/x86_64"
printf '#!/bin/sh\ntest -f "$PULSE" || exit 127\necho fixture emulator\n' > "$ANDROID_HOME/emulator/emulator"
chmod +x "$ANDROID_HOME/emulator/emulator"
printf fixture > "$ANDROID_HOME/system-images/android-35/google_apis/x86_64/system.img"
cat > "$root/bin/ldconfig" <<'STUB'
#!/bin/sh
test "$1" = -p || exit 2
if test -f "$PULSE"; then printf 'libpulse.so.0 (libc6,x86-64) => /fixture/libpulse.so.0\n'; fi
STUB
cat > "$root/bin/sudo" <<'STUB'
#!/bin/sh
echo "$*" >> "$APT_CALLS"
case "$*" in
  'apt-get update') exit 0;;
  'apt-get install -y --no-install-recommends libpulse0')
    if test "$MODE" = aptfail; then exit 13; fi
    touch "$PULSE";;
  *) exit 2;;
esac
STUB
cat > "$root/bin/sdkmanager" <<'STUB'
#!/usr/bin/env bash
echo "$*" >> "$CALLS"
case "$MODE" in
  ok|missing) exit 0;;
  eof) if [ "$(wc -l < "$CALLS")" -eq 2 ]; then exit 0; fi; echo 'Premature EOF'; exit 7;;
  still) echo 'Premature EOF'; exit 7;;
  other) echo 'license rejected'; exit 9;;
  *) exit 99;;
esac
STUB
printf '#!/bin/sh\necho "$1" >> "$WAITS"\n' > "$root/bin/sleep"
chmod +x "$root/bin/"*
for mode in ok eof still other missing aptfail; do
  export MODE="$mode"
  : > "$CALLS"; : > "$WAITS"; : > "$APT_CALLS"; rc=0
  touch "$PULSE"
  case "$mode" in missing|aptfail) rm "$PULSE";; esac
  # The rehearsed interruption must announce itself, but not as a warning of this run.
  bash scripts/prepare_android_emulator.sh 35 > "$root/said" 2>&1 || rc=$?
  sed 's/^::warning::/(ensaio) /' "$root/said"
  case "$mode" in
    eof|still) test "$(grep -c '^::warning::' "$root/said")" = 1;;
    *) if grep -q '^::warning::' "$root/said"; then exit 1; fi;;
  esac
  case "$mode" in
    ok|missing) test "$rc" = 0; test "$(wc -l < "$CALLS")" = 1; test ! -s "$WAITS";;
    eof) test "$rc" = 0; test "$(wc -l < "$CALLS")" = 2; test "$(cat "$WAITS")" = 30;;
    still) test "$rc" = 7; test "$(wc -l < "$CALLS")" = 2; test "$(cat "$WAITS")" = 30;;
    other) test "$rc" = 9; test "$(wc -l < "$CALLS")" = 1; test ! -s "$WAITS";;
    aptfail) test "$rc" = 13; test ! -s "$CALLS"; test ! -s "$WAITS";;
  esac
  if test "$mode" != aptfail; then
    test "$(sort -u "$CALLS")" = "--install emulator system-images;android-35;google_apis;x86_64 --channel=0"
  fi
  case "$mode" in
    missing|aptfail) test "$(cat "$APT_CALLS")" = "$(printf 'apt-get update\napt-get install -y --no-install-recommends libpulse0')";;
    *) test ! -s "$APT_CALLS";;
  esac
  if test "$mode" = missing; then test -f "$PULSE"; fi
done
echo 'Six provisioning and host-runtime recovery fixtures passed.'

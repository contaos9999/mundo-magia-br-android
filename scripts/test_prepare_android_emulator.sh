#!/usr/bin/env bash
set -euo pipefail
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
export ANDROID_HOME="$root/sdk" PATH="$root/bin:$PATH" CALLS="$root/calls" WAITS="$root/waits"
mkdir -p "$root/bin" "$ANDROID_HOME/emulator" "$ANDROID_HOME/system-images/android-35/google_apis/x86_64"
printf '#!/bin/sh\necho fixture emulator\n' > "$ANDROID_HOME/emulator/emulator"
chmod +x "$ANDROID_HOME/emulator/emulator"
printf fixture > "$ANDROID_HOME/system-images/android-35/google_apis/x86_64/system.img"
cat > "$root/bin/sdkmanager" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$CALLS"
case "$MODE" in
  ok) exit 0;;
  eof) if [ "$(wc -l < "$CALLS")" -eq 2 ]; then exit 0; fi; echo 'Premature EOF'; exit 7;;
  still) echo 'Premature EOF'; exit 7;;
  other) echo 'license rejected'; exit 9;;
esac
EOF
printf '#!/bin/sh\necho "$1" >> "$WAITS"\n' > "$root/bin/sleep"
chmod +x "$root/bin/sdkmanager" "$root/bin/sleep"
for mode in ok eof still other; do
  export MODE="$mode"
  : > "$CALLS"; : > "$WAITS"; rc=0
  bash scripts/prepare_android_emulator.sh 35 || rc=$?
  case "$mode" in
    ok) test "$rc" = 0; test "$(wc -l < "$CALLS")" = 1; test ! -s "$WAITS";;
    eof) test "$rc" = 0; test "$(wc -l < "$CALLS")" = 2; test "$(cat "$WAITS")" = 30;;
    still) test "$rc" = 7; test "$(wc -l < "$CALLS")" = 2; test "$(cat "$WAITS")" = 30;;
    other) test "$rc" = 9; test "$(wc -l < "$CALLS")" = 1; test ! -s "$WAITS";;
  esac
  test "$(sort -u "$CALLS")" = "--install emulator system-images;android-35;google_apis;x86_64 --channel=0"
done
echo 'Four provisioning-only recovery fixtures passed.'

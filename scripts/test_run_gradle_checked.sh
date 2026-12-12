#!/usr/bin/env bash
# Validate retry decisions with local stubs, no network and no Gradle build.
set -euo pipefail
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
export PATH="$root:$PATH" FIXTURE_CALLS="$root/calls" FIXTURE_WAITS="$root/waits" FIXTURE_PROBES="$root/probes"
cat > "$root/gradle" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$FIXTURE_CALLS"
case "$FIXTURE_MODE" in
  ok) exit 0;;
  testfail) echo '> Task :app:test FAILED'; exit 3;;
  unrelated) echo 'Plugin unrelated could not resolve plugin artifact'; exit 4;;
  ksp|kspstill|longwait|unavailable)
    if [ "$FIXTURE_MODE" = ksp ] && [ "$(wc -l < "$FIXTURE_CALLS")" -eq 2 ]; then exit 0; fi
    echo "Plugin [id: 'com.google.devtools.ksp', version: '2.0.21-1.0.28', artifact: 'com.google.devtools.ksp:symbol-processing-gradle-plugin:2.0.21-1.0.28', apply: false] was not found"
    echo 'could not resolve plugin artifact'; exit 5;;
esac
EOF
cat > "$root/curl" <<'EOF'
#!/usr/bin/env bash
echo probe >> "$FIXTURE_PROBES"
delay=42
status=429
if [ "$FIXTURE_MODE" = longwait ]; then delay=181; fi
if [ "$FIXTURE_MODE" = unavailable ]; then status=503; fi
while [ "$#" -gt 0 ]; do
  if [ "$1" = --dump-header ]; then shift; printf 'Retry-After: %s\r\n' "$delay" > "$1"; fi
  shift
done
printf '%s' "$status"
EOF
cat > "$root/sleep" <<'EOF'
#!/usr/bin/env bash
echo "$1" >> "$FIXTURE_WAITS"
EOF
chmod +x "$root/gradle" "$root/curl" "$root/sleep"
for scenario in ok testfail unrelated ksp kspstill longwait unavailable; do
  : > "$FIXTURE_CALLS"; : > "$FIXTURE_WAITS"; : > "$FIXTURE_PROBES"
  export FIXTURE_MODE="$scenario"
  rc=0
  bash scripts/run_gradle_checked.sh :app:assembleDebug --no-daemon || rc=$?
  case "$scenario" in
    ok) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    testfail) test "$rc" = 3; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    unrelated) test "$rc" = 4; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    ksp) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 2;;
    kspstill) test "$rc" = 5; test "$(wc -l < "$FIXTURE_CALLS")" = 2;;
    longwait|unavailable) test "$rc" = 5; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
  esac
  case "$scenario" in
    ok|testfail|unrelated) test ! -s "$FIXTURE_PROBES"; test ! -s "$FIXTURE_WAITS";;
    ksp|kspstill) test "$(wc -l < "$FIXTURE_PROBES")" = 1; test "$(cat "$FIXTURE_WAITS")" = 42;;
    longwait|unavailable) test "$(wc -l < "$FIXTURE_PROBES")" = 1; test ! -s "$FIXTURE_WAITS";;
  esac
  test "$(sort -u "$FIXTURE_CALLS")" = ":app:assembleDebug --no-daemon"
done
echo 'Seven retry-control scenarios passed (fixture only).'

# A restored dependency cache must never cause a network probe or online retry.
for scenario in ok kspstill testfail; do
  : > "$FIXTURE_CALLS"; : > "$FIXTURE_WAITS"; : > "$FIXTURE_PROBES"
  export FIXTURE_MODE="$scenario"
  rc=0
  MMB_GRADLE_OFFLINE=true bash scripts/run_gradle_checked.sh :app:assembleDebug --no-daemon || rc=$?
  case "$scenario" in
    ok) test "$rc" = 0;;
    kspstill) test "$rc" = 5;;
    testfail) test "$rc" = 3;;
  esac
  test "$(wc -l < "$FIXTURE_CALLS")" = 1
  test "$(cat "$FIXTURE_CALLS")" = "--offline :app:assembleDebug --no-daemon"
  test ! -s "$FIXTURE_PROBES"
  test ! -s "$FIXTURE_WAITS"
done
echo 'Three offline no-network-retry scenarios passed (fixture only).'

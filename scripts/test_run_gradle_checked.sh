#!/usr/bin/env bash
# Validate retry decisions with local stubs, no network and no Gradle build.
set -euo pipefail
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
# The stubs report the version the real build declares.
FIXTURE_KSP="$(sed -n 's/.*id("com\.google\.devtools\.ksp") version "\([^"]*\)".*/\1/p' build.gradle.kts)"
test -n "$FIXTURE_KSP"
export FIXTURE_KSP
export PATH="$root:$PATH" FIXTURE_CALLS="$root/calls" FIXTURE_WAITS="$root/waits" FIXTURE_PROBES="$root/probes"
cat > "$root/gradle" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$FIXTURE_CALLS"
case "$FIXTURE_MODE" in
  ok) exit 0;;
  testfail) echo '> Task :app:test FAILED'; exit 3;;
  unrelated) echo 'Plugin unrelated could not resolve plugin artifact'; exit 4;;
  ksp|kspstill|longwait|http200|http502|http503|http504|http404|network|tls|wrongcoord|taskstarted)
    case "$FIXTURE_MODE" in
      ksp|http200|http502|http503|http504|network)
        if [ "$(wc -l < "$FIXTURE_CALLS")" -eq 2 ]; then exit 0; fi;;
    esac
    if [ "$FIXTURE_MODE" = wrongcoord ]; then
      echo "Plugin [id: 'com.google.devtools.ksp', version: '$FIXTURE_KSP'] was not found"
      echo 'could not resolve plugin artifact'; exit 5
    fi
    if [ "$FIXTURE_MODE" = taskstarted ]; then echo '> Task :app:compileDebugKotlin'; fi
    echo "Plugin [id: 'com.google.devtools.ksp', version: '$FIXTURE_KSP', artifact: 'com.google.devtools.ksp:symbol-processing-gradle-plugin:$FIXTURE_KSP', apply: false] was not found"
    echo 'could not resolve plugin artifact'; exit 5;;
esac
EOF
cat > "$root/curl" <<'EOF'
#!/usr/bin/env bash
echo probe >> "$FIXTURE_PROBES"
delay=42
status=429
if [ "$FIXTURE_MODE" = longwait ]; then delay=181; fi
transport=0
case "$FIXTURE_MODE" in
  http200) status=200;;
  http502) status=502;;
  http503) status=503;;
  http504) status=504;;
  http404) status=404;;
  network) status=000; transport=7;;
  tls) status=000; transport=60;;
esac
while [ "$#" -gt 0 ]; do
  if [ "$1" = --dump-header ]; then shift; printf 'Retry-After: %s\r\n' "$delay" > "$1"; fi
  shift
done
printf '%s' "$status"
exit "$transport"
EOF
cat > "$root/sleep" <<'EOF'
#!/usr/bin/env bash
echo "$1" >> "$FIXTURE_WAITS"
EOF
chmod +x "$root/gradle" "$root/curl" "$root/sleep"
for scenario in ok testfail unrelated ksp kspstill longwait http200 http502 http503 http504 http404 network tls wrongcoord taskstarted; do
  : > "$FIXTURE_CALLS"; : > "$FIXTURE_WAITS"; : > "$FIXTURE_PROBES"
  export FIXTURE_MODE="$scenario"
  rc=0
  bash scripts/run_gradle_checked.sh :app:assembleDebug --no-daemon || rc=$?
  case "$scenario" in
    ok) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    testfail) test "$rc" = 3; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    unrelated) test "$rc" = 4; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    ksp|http200|http502|http503|http504|network) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 2;;
    kspstill) test "$rc" = 5; test "$(wc -l < "$FIXTURE_CALLS")" = 2;;
    longwait|http404|tls|wrongcoord|taskstarted) test "$rc" = 5; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
  esac
  case "$scenario" in
    ok|testfail|unrelated|wrongcoord|taskstarted) test ! -s "$FIXTURE_PROBES"; test ! -s "$FIXTURE_WAITS";;
    ksp|kspstill|http200|http502|http503|http504|network) test "$(wc -l < "$FIXTURE_PROBES")" = 1; test "$(cat "$FIXTURE_WAITS")" = 42;;
    longwait|http404|tls) test "$(wc -l < "$FIXTURE_PROBES")" = 1; test ! -s "$FIXTURE_WAITS";;
  esac
  test "$(sort -u "$FIXTURE_CALLS")" = ":app:assembleDebug --no-daemon"
done
echo 'Fifteen retry-control scenarios passed (fixture only).'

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

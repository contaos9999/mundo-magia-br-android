#!/usr/bin/env bash
# Validate the retry decision with a stub executable, no network and no Gradle build.
set -euo pipefail
root="$(mktemp -d)"
trap 'rm -rf "$root"' EXIT
export PATH="$root:$PATH" FIXTURE_CALLS="$root/calls"
cat > "$root/gradle" <<'EOF'
#!/usr/bin/env bash
echo "$*" >> "$FIXTURE_CALLS"
case "$FIXTURE_MODE" in
  ok) exit 0;;
  testfail) echo '> Task :app:test FAILED'; exit 3;;
  unrelated) echo 'Plugin unrelated could not resolve plugin artifact'; exit 4;;
  ksp|kspstill)
    if [[ "$*" == *--refresh-dependencies* && "$FIXTURE_MODE" == ksp ]]; then exit 0; fi
    echo "Plugin [id: 'com.google.devtools.ksp', version: '2.0.21-1.0.28', artifact: 'com.google.devtools.ksp:symbol-processing-gradle-plugin:2.0.21-1.0.28', apply: false] was not found"
    echo 'could not resolve plugin artifact'; exit 5;;
esac
EOF
cat > "$root/curl" <<'EOF'
#!/usr/bin/env bash
exit 0
EOF
chmod +x "$root/gradle" "$root/curl"
for scenario in ok testfail unrelated ksp kspstill; do
  : > "$FIXTURE_CALLS"
  export FIXTURE_MODE="$scenario"
  rc=0
  bash scripts/run_gradle_checked.sh :app:assembleDebug --no-daemon || rc=$?
  case "$scenario" in
    ok) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    testfail) test "$rc" = 3; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    unrelated) test "$rc" = 4; test "$(wc -l < "$FIXTURE_CALLS")" = 1;;
    ksp) test "$rc" = 0; test "$(wc -l < "$FIXTURE_CALLS")" = 2; grep -Fq -- '--refresh-dependencies --info' "$FIXTURE_CALLS";;
    kspstill) test "$rc" = 5; test "$(wc -l < "$FIXTURE_CALLS")" = 2;;
  esac
done
echo 'Five retry-control scenarios passed (fixture only).'

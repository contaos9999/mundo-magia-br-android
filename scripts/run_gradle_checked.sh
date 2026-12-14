#!/usr/bin/env bash
# One bounded retry for the exact configuration-time KSP lookup failure.
# No retry for executed tasks, unclassified errors, or an offline cache contract.
set -euo pipefail
if [[ "${MMB_GRADLE_OFFLINE:-false}" == true ]]; then
  exec gradle --offline "$@"
fi
log="$(mktemp)"
headers="$(mktemp)"
trap 'rm -f "$log" "$headers"' EXIT
set +e
gradle "$@" 2>&1 | tee "$log"
rc=${PIPESTATUS[0]}
set -e
if [ "$rc" -eq 0 ]; then exit 0; fi
if ! grep -Fq "Plugin [id: 'com.google.devtools.ksp', version: '2.0.21-1.0.28'" "$log" ||
   ! grep -Fq 'com.google.devtools.ksp:symbol-processing-gradle-plugin:2.0.21-1.0.28' "$log" ||
   ! grep -Fq 'could not resolve plugin artifact' "$log" ||
   grep -Eq '^> Task |tests? completed, .*failed' "$log"; then
  exit "$rc"
fi
echo 'KSP configuration lookup failed; checking one exact public Maven Central artifact.'
version=2.0.21-1.0.28
url="https://repo.maven.apache.org/maven2/com/google/devtools/ksp/symbol-processing-gradle-plugin/$version/symbol-processing-gradle-plugin-$version.pom"
probe_rc=0
status="$(curl --proto '=https' --connect-timeout 10 --max-time 25 --silent --show-error --head \
  --dump-header "$headers" --output /dev/null --write-out '%{http_code}' "$url")" || probe_rc=$?
echo "KSP POM: HTTP $status; transport status $probe_rc"
if [ "$probe_rc" -eq 0 ]; then
  case "$status" in
    200|429|502|503|504) ;;
    *) echo 'Artifact endpoint response not classified as transient; stopping.'; exit "$rc" ;;
  esac
else
  case "$probe_rc:$status" in
    6:000|7:000|28:000|52:000|56:000) ;;
    *) echo 'Transport failure not classified as transient; stopping.'; exit "$rc" ;;
  esac
fi
retry_after="$(awk 'tolower($0) ~ /^retry-after:/ {sub(/^[^:]*:[[:space:]]*/, ""); sub(/\r$/, ""); value=$0} END {print value}' "$headers")"
script_dir="$(cd "$(dirname "$0")" && pwd)"
delay="$(python3 "$script_dir/maven_retry.py" "$retry_after")" || exit "$rc"
echo "Waiting $delay seconds before one configuration retry; no forced refresh of cached dependencies."
sleep "$delay"
if [[ "${MMB_KSP_PINNED_RECOVERY:-false}" == true ]]; then
  seed="$(mktemp -d)"
  trap 'rm -rf "$seed"; rm -f "$log" "$headers"' EXIT
  python3 "$script_dir/ksp_recovery.py" "$seed" || exit "$rc"
  MMB_KSP_SEED="$seed" gradle -I "$script_dir/ksp_recovery.init.gradle" "$@"
else
  gradle "$@"
fi

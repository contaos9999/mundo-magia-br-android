#!/usr/bin/env bash
# Retry only the exact configuration-time KSP lookup failure. Never retry a failed test.
set -euo pipefail
# A verified exact cache is an explicit offline build contract. No network
# retry is permitted if a cached dependency is incomplete.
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
   ! grep -Fq 'could not resolve plugin artifact' "$log" ||
   grep -Eq '^> Task .*FAILED|tests? completed, .*failed' "$log"; then
  exit "$rc"
fi
echo 'KSP configuration lookup failed; checking one exact public Maven Central artifact.'
version=2.0.21-1.0.28
url="https://repo.maven.apache.org/maven2/com/google/devtools/ksp/symbol-processing-gradle-plugin/$version/symbol-processing-gradle-plugin-$version.pom"
status="$(curl --proto '=https' --connect-timeout 10 --max-time 25 --silent --show-error --head \
  --dump-header "$headers" --output /dev/null --write-out '%{http_code}' "$url" || true)"
echo "KSP POM: HTTP $status"
case "$status" in
  200|429) ;;
  *) echo 'Artifact endpoint unavailable; stopping without repeating Gradle.'; exit "$rc" ;;
esac
retry_after="$(awk 'tolower($0) ~ /^retry-after:/ {sub(/^[^:]*:[[:space:]]*/, ""); sub(/\r$/, ""); value=$0} END {print value}' "$headers")"
script_dir="$(cd "$(dirname "$0")" && pwd)"
delay="$(python3 "$script_dir/maven_retry.py" "$retry_after")" || exit "$rc"
echo "Waiting $delay seconds before one configuration retry; no forced refresh of cached dependencies."
sleep "$delay"
gradle "$@"

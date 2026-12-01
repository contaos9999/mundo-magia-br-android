#!/usr/bin/env bash
# Retry only the exact configuration-time KSP lookup failure. Never retry a failed test.
set -euo pipefail
log="$(mktemp)"
trap 'rm -f "$log"' EXIT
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
echo 'KSP configuration lookup failed; checking exact public Maven Central artifacts.'
version=2.0.21-1.0.28
base=https://repo.maven.apache.org/maven2/com/google/devtools/ksp
for item in symbol-processing-gradle-plugin symbol-processing-api symbol-processing-common-deps; do
  url="$base/$item/$version/$item-$version.pom"
  # Only status and timing. No credentials, response body, mirrors, or TLS bypass.
  curl --proto '=https' --connect-timeout 10 --max-time 25 --silent --show-error --output /dev/null \
    --write-out "$item POM: HTTP %{http_code}; total %{time_total}s\n" "$url" || true
done
for extension in jar module; do
  curl --proto '=https' --connect-timeout 10 --max-time 25 --silent --show-error --head --output /dev/null \
    --write-out "KSP $extension: HTTP %{http_code}; total %{time_total}s\n" \
    "$base/symbol-processing-gradle-plugin/$version/symbol-processing-gradle-plugin-$version.$extension" || true
done
echo 'Retrying the same tasks once, with exact versions and refreshed dependency metadata.'
rm -f "$log"
exec gradle "$@" --refresh-dependencies --info

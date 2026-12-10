#!/usr/bin/env bash
set -euo pipefail
umask 077
tests=br.com.mundomagia.app.HomeAssistantIntegrationTest
debug_fixture=false
runner_args=()
case "${1:-}" in
  "")
    [[ $# == 0 ]] || exit 2
    tests+=',br.com.mundomagia.app.PersonalResidentialAssociationIntegrationTest'
    runner_args+=("-Pandroid.testInstrumentationRunnerArguments.mmbPersonalAssociation=true")
    ;;
  --personal-association-only)
    [[ $# == 1 ]] || exit 2
    tests=br.com.mundomagia.app.PersonalResidentialAssociationIntegrationTest
    runner_args+=("-Pandroid.testInstrumentationRunnerArguments.mmbPersonalAssociation=true")
    ;;
  --armed-light-only)
    [[ $# == 1 ]] || exit 2
    tests+='#armedLumosAndNoxEachWriteOnceToRealHomeAssistant'
    ;;
  --residential-safety-only)
    [[ $# == 1 ]] || exit 2
    tests+='#activeScheduledCommandIsRevokedAndAClosedWindowNeverDispatches,br.com.mundomagia.app.MainNavigationTest#sceneReviewRequiresSpecificConsentBeforeAuthorizingTvShutdown'
    debug_fixture=true
    runner_args+=("-Pandroid.testInstrumentationRunnerArguments.mmbScheduleSafety=true")
    ;;
  --adventure-only)
    [[ $# == 1 ]] || exit 2
    tests='br.com.mundomagia.app.MainNavigationTest#optionalAdventureSceneExecutesOnlyAfterValidPin'
    debug_fixture=true
    runner_args+=("-Pandroid.testInstrumentationRunnerArguments.mmbAdventureCast=true")
    ;;
  --adventure-cast-only)
    [[ $# == 1 ]] || exit 2
    tests='br.com.mundomagia.app.MainNavigationTest#optionalAdventureSceneExecutesOnlyAfterValidPin,br.com.mundomagia.app.Phase02CentralContractTest#androidCastEmitsOnlyAuthorizedFramesForWebReceiver'
    debug_fixture=true
    runner_args+=("-Pandroid.testInstrumentationRunnerArguments.mmbAdventureCast=true")
    ;;
  *) exit 2 ;;
esac
image=ghcr.io/home-assistant/home-assistant:2026.11.3
fixture="$(mktemp -d -t mmb-ha.XXXXXXXX)"
assets=app/src/androidTest/assets
mkdir -p "$assets"
container="mmb-ha-$RANDOM-$$"
debug_overlay=app/src/debug
created_debug_overlay=false
cleanup() {
  docker rm -f "$container" >/dev/null 2>&1 || true
  rm -f "$assets/mmb-ha-ci.pem" "$assets/mmb-ha-ci-token.txt"
  if [[ "$created_debug_overlay" == true ]]; then
    rm -f "$debug_overlay/AndroidManifest.xml" "$debug_overlay/res/raw/mmb_ha_ci.pem" "$debug_overlay/res/xml/mmb_ha_lab_network.xml"
    rmdir "$debug_overlay/res/raw" "$debug_overlay/res/xml" "$debug_overlay/res" "$debug_overlay" || true
  fi
  # Home Assistant writes private files as container root in this temporary bind mount.
  sudo -n rm -rf -- "$fixture"
}
trap cleanup EXIT
mkdir -p "$fixture/custom_components/mmb_fixture"
cp integrations/homeassistant/fixture/configuration.yaml "$fixture/configuration.yaml"
cp integrations/homeassistant/fixture/{manifest.json,__init__.py} "$fixture/custom_components/mmb_fixture/"
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=MMB-HA-CI \
  -addext subjectAltName=IP:10.0.2.2,IP:127.0.0.1 \
  -keyout "$fixture/key.pem" -out "$fixture/certificate.pem" >/dev/null 2>&1
docker pull "$image"
docker image inspect --format '{{index .RepoDigests 0}}' "$image" > homeassistant-provenance.txt
printf 'checkout=%s\n' "$(git rev-parse HEAD)" >> homeassistant-provenance.txt
docker run --name "$container" -d -p 127.0.0.1:8444:8444 -v "$fixture:/config" "$image" >/dev/null
ready=false
for attempt in $(seq 1 60); do
  if docker exec "$container" test -s /config/mmb_fixture_token &&
     curl --silent --show-error --max-time 3 --cacert "$fixture/certificate.pem" \
        --output /dev/null https://127.0.0.1:8444/api/ 2>/dev/null; then
    ready=true
    break
  fi
  sleep 2
done
if [ "$ready" != true ]; then
  docker logs --tail 70 "$container" >&2
  exit 1
fi
cp "$fixture/certificate.pem" "$assets/mmb-ha-ci.pem"
docker exec "$container" cat /config/mmb_fixture_token > "$assets/mmb-ha-ci-token.txt"
if [[ "$debug_fixture" == true ]]; then
  # Only the disposable debug APK trusts the ephemeral test CA for the emulator host.
  mkdir "$debug_overlay"
  created_debug_overlay=true
  mkdir -p "$debug_overlay/res/raw" "$debug_overlay/res/xml"
  cp "$fixture/certificate.pem" "$debug_overlay/res/raw/mmb_ha_ci.pem"
  cat > "$debug_overlay/AndroidManifest.xml" <<'LAB_MANIFEST'
<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <application android:networkSecurityConfig="@xml/mmb_ha_lab_network" />
</manifest>
LAB_MANIFEST
  cat > "$debug_overlay/res/xml/mmb_ha_lab_network.xml" <<'LAB_NETWORK'
<network-security-config>
    <domain-config cleartextTrafficPermitted="false">
        <domain includeSubdomains="false">10.0.2.2</domain>
        <trust-anchors><certificates src="@raw/mmb_ha_ci" /></trust-anchors>
    </domain-config>
</network-security-config>
LAB_NETWORK
fi
if [[ $# == 0 ]]; then
  PYTHONDONTWRITEBYTECODE=1 python3 integrations/alexa/https_lab.py \
    "$fixture/certificate.pem" "$fixture/key.pem" "$assets/mmb-ha-ci-token.txt" | tee alexa-ha-evidence.txt
fi
status=0
bash scripts/run_gradle_checked.sh :app:connectedDebugAndroidTest --no-daemon \
  "-Pandroid.testInstrumentationRunnerArguments.class=$tests" "${runner_args[@]}" || status=$?
if [[ $# == 0 ]]; then
  # Safe post-test probe: status/timing only, never token, response body or headers.
  # Distinguishes host HA/auth failure from the emulator path. No command is sent.
  if [[ "$status" != 0 ]]; then
    { printf 'host_post_test ';
      printf 'header = "Authorization: Bearer %s"\n' "$(cat "$assets/mmb-ha-ci-token.txt")" |
        curl --config - --silent --max-time 8 --cacert "$fixture/certificate.pem" --output /dev/null \
          --write-out 'http=%{http_code} connect_s=%{time_connect} tls_s=%{time_appconnect} total_s=%{time_total}\n' \
          https://127.0.0.1:8444/api/states/light.mmb_fixture_light || true;
      docker inspect --format 'container={{.State.Status}} restarts={{.RestartCount}} oom_killed={{.State.OOMKilled}} exit_code={{.State.ExitCode}}' "$container" || true;
      printf 'host_cpu_count=%s\n' "$(nproc)";
      printf 'host_loadavg='; cat /proc/loadavg;
      timeout 10 docker stats --no-stream --format 'container_cpu={{.CPUPerc}} container_memory={{.MemUsage}}' "$container" || true;
      # Probe the same authenticated read from inside HA to distinguish service
      # failure from Docker port forwarding/emulator transport. Never print the
      # response body, token, exception message, headers, or container logs.
      timeout 12 docker exec -i "$container" python3 - <<'HA_INTERNAL_PROBE' || true
import ssl
import time
import urllib.error
import urllib.request
from pathlib import Path
started = time.monotonic()
status = "000"
reason = "none"
try:
    context = ssl.create_default_context(cafile="/config/certificate.pem")
    token = Path("/config/mmb_fixture_token").read_text(encoding="ascii").strip()
    request = urllib.request.Request(
        "https://127.0.0.1:8444/api/states/light.mmb_fixture_light",
        headers={"Authorization": "Bearer " + token},
    )
    opener = urllib.request.build_opener(
        urllib.request.ProxyHandler({}),
        urllib.request.HTTPSHandler(context=context),
    )
    with opener.open(request, timeout=8) as response:
        status = str(response.status)
except urllib.error.HTTPError as error:
    status = str(error.code)
    reason = "http_error"
except Exception as error:
    reason = type(error).__name__
print(f"container_post_test http={status} reason={reason} total_ms={int((time.monotonic()-started)*1000)}")
HA_INTERNAL_PROBE
    } >> homeassistant-provenance.txt
  fi
  if ! adb logcat -d -v brief -s 'MMBR_RNF06:I' '*:S' > homeassistant-rnf06.txt; then
    echo "RNF-06 log capture failed" >&2
    [[ "$status" != 0 ]] || status=1
  fi
  if [[ "$status" == 0 ]] && ! grep -Fq 'RNF06_SUMMARY' homeassistant-rnf06.txt; then
    echo "RNF-06 summary missing" >&2
    status=1
  fi
fi
exit "$status"

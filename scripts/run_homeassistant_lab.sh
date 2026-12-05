#!/usr/bin/env bash
set -euo pipefail
umask 077
tests=br.com.mundomagia.app.HomeAssistantIntegrationTest
case "${1:-}" in
  "") [[ $# == 0 ]] || exit 2 ;;
  --armed-light-only)
    [[ $# == 1 ]] || exit 2
    tests+='#armedLumosAndNoxEachWriteOnceToRealHomeAssistant'
    ;;
  *) exit 2 ;;
esac
image=ghcr.io/home-assistant/home-assistant:2026.11.3
fixture="$(mktemp -d -t mmb-ha.XXXXXXXX)"
assets=app/src/androidTest/assets
mkdir -p "$assets"
container="mmb-ha-$RANDOM-$$"
cleanup() {
  docker rm -f "$container" >/dev/null 2>&1 || true
  rm -f "$assets/mmb-ha-ci.pem" "$assets/mmb-ha-ci-token.txt"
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
if [[ $# == 0 ]]; then
  PYTHONDONTWRITEBYTECODE=1 python3 integrations/alexa/https_lab.py \
    "$fixture/certificate.pem" "$fixture/key.pem" "$assets/mmb-ha-ci-token.txt" | tee alexa-ha-evidence.txt
fi
bash scripts/run_gradle_checked.sh :app:connectedDebugAndroidTest --no-daemon \
  "-Pandroid.testInstrumentationRunnerArguments.class=$tests"

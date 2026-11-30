#!/usr/bin/env bash
set -euo pipefail
# Temporary CI-only TLS root, no external server and no production credential.
root="$(mktemp -d)"
assets=app/src/androidTest/assets
mkdir -p "$assets"
umask 077
cleanup() {
  if [ -n "${pid:-}" ]; then kill "$pid" 2>/dev/null || true; fi
  rm -f "$assets/mmb-room-fixture.pem" "$assets/mmb-room-fixture-key.txt"
  rm -rf "$root"
}
trap cleanup EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=MMB-ci-room \
  -addext subjectAltName=IP:10.0.2.2,IP:127.0.0.1 \
  -keyout "$root/key.pem" -out "$root/cert.pem" >/dev/null 2>&1
openssl rand -hex 32 > "$root/owner"
cp "$root/cert.pem" "$assets/mmb-room-fixture.pem"
cp "$root/owner" "$assets/mmb-room-fixture-key.txt"
python3 integrations/multiplayer/server.py --host 127.0.0.1 --port 8443 --cert "$root/cert.pem" --key "$root/key.pem" --owner-key-file "$root/owner" &
pid=$!
for attempt in $(seq 1 20); do
  if openssl s_client -connect 127.0.0.1:8443 -CAfile "$root/cert.pem" -verify_return_error </dev/null >/dev/null 2>&1; then break; fi
  kill -0 "$pid"
  sleep 1
done
kill -0 "$pid"
gradle :app:connectedDebugAndroidTest --no-daemon

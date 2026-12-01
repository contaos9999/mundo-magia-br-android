#!/usr/bin/env bash
set -euo pipefail
# Temporary CI-only TLS root, no external server and no production credential.
root="$(mktemp -d)"
assets=app/src/androidTest/assets
mkdir -p "$assets"
umask 077
cleanup() {
  if [ -n "${pid:-}" ]; then kill "$pid" 2>/dev/null || true; fi
  rm -f "$assets/mmb-room-fixture.pem" "$assets/mmb-room-fixture-key.txt" "$assets/mmb-league-fixture.txt"
  rm -rf "$root"
}
trap cleanup EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=MMB-ci-room \
  -addext subjectAltName=IP:10.0.2.2,IP:127.0.0.1 \
  -keyout "$root/key.pem" -out "$root/cert.pem" >/dev/null 2>&1
openssl rand -hex 32 > "$root/owner"
cp "$root/cert.pem" "$assets/mmb-room-fixture.pem"
cp "$root/owner" "$assets/mmb-room-fixture-key.txt"
mkdir -m 700 "$root/league"
python3 - "$root/league/players.json" "$assets/mmb-league-fixture.txt" <<'LEAGUE_FIXTURE'
import hashlib
import json
import secrets
import sys
from pathlib import Path
players = {name: secrets.token_hex(32) for name in ("host", "guest")}
Path(sys.argv[1]).write_text(json.dumps({
    name: hashlib.sha256(key.encode()).hexdigest() for name, key in players.items()
}))
Path(sys.argv[2]).write_text("\n".join(players.values()) + "\n")
LEAGUE_FIXTURE
python3 integrations/multiplayer/server.py --league-directory "$root/league" --host 127.0.0.1 --port 8443 --cert "$root/cert.pem" --key "$root/key.pem" --owner-key-file "$root/owner" &
pid=$!
for attempt in $(seq 1 20); do
  if openssl s_client -connect 127.0.0.1:8443 -CAfile "$root/cert.pem" -verify_return_error </dev/null >/dev/null 2>&1; then break; fi
  kill -0 "$pid"
  sleep 1
done
kill -0 "$pid"
bash scripts/run_gradle_checked.sh :app:connectedDebugAndroidTest --no-daemon

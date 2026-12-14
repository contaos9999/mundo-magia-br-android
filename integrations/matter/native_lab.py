"""Exercise the HTTPS broker and a real CHIP software light in an isolated CI fabric."""
import argparse
import hashlib
import json
import secrets
import ssl
import subprocess
import tempfile
import threading
import time
import urllib.error
import urllib.request
from pathlib import Path

from controller import CANDIDATE_CHIP_REVISION, CHIP_REVISION, Controller, secret_hash
from server import Server


def assert_rejected(post, operation, body, **kwargs):
    try:
        post(operation, body, **kwargs)
    except urllib.error.HTTPError as error:
        with error:
            assert error.code == 403, error.code
            assert json.load(error) == {"error": "rejected-or-unconfirmed"}
    else:
        raise AssertionError(f"Broker accepted a denied {operation} request")


def exercise(post, configure, revision):
    allowed = {"id": "lab-light"}
    unknown = {"id": "outside-allowlist"}
    assert post("list", {}) == {"lights": [{**allowed, "dimming": True}]}
    initial = post("read", allowed)
    assert initial["id"] == allowed["id"] and initial["confirmed"] is True
    assert type(initial["on"]) is bool
    assert_rejected(post, "list", {}, credential=secrets.token_hex(32))
    assert_rejected(post, "read", unknown)
    assert_rejected(post, "prepare", {**unknown, "action": "on", "level": None,
                                      "request": secrets.token_hex(32)})

    def prepare(action, level=None, request=None):
        body = {**allowed, "action": action, "level": level, "request": request or secrets.token_hex(32)}
        authorization = post("prepare", body)
        assert authorization["expiresInSeconds"] == 5
        return {**body, "lease": authorization["lease"]}

    on = prepare("on")
    assert post("set", on)["confirmed"] is True
    assert post("read", allowed)["on"] is True
    assert_rejected(post, "set", on)
    replay = prepare("off", request=on["request"])
    assert_rejected(post, "set", replay)
    assert post("read", allowed)["on"] is True

    assert post("set", prepare("level", 127)) == {
        **allowed, "on": True, "level": 127, "confirmed": True,
    }
    assert post("read", allowed)["level"] == 127
    assert post("set", prepare("off"))["confirmed"] is True
    assert post("read", allowed)["on"] is False

    expired = prepare("on")
    time.sleep(5.1)
    assert_rejected(post, "set", expired)
    assert post("read", allowed)["on"] is False

    revoked = prepare("on")
    replacement = secrets.token_hex(32)
    configure(replacement)
    assert_rejected(post, "set", revoked)
    assert_rejected(post, "set", revoked, credential=replacement)
    assert post("read", allowed, credential=replacement)["on"] is False

    configure(replacement, enabled=False)
    assert_rejected(post, "read", allowed, credential=replacement)
    return {
        "sdkRevision": revision,
        "transport": "HTTPS with an isolated, ephemeral trust anchor",
        "device": "connectedhomeip Linux software light",
        "observations": [
            "Discovered the commissioned light and read its initial state",
            "Confirmed on, level 127 and off in separate attribute reads",
            "Rejected repeated lease and repeated request ID without changing state",
            "Rejected an unknown device and an invalid credential",
            "Rejected expired leases, rotated credentials and disabled access",
            "Confirmed no state change after rejected dispatches",
        ],
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("binary", type=Path)
    parser.add_argument("fabric", type=Path)
    parser.add_argument("--evidence", type=Path)
    parser.add_argument("--sdk-revision", choices=(CHIP_REVISION, CANDIDATE_CHIP_REVISION), default=CHIP_REVISION)
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as directory:
        folder = Path(directory)
        binary_hash = hashlib.sha256()
        with args.binary.open("rb") as binary:
            for chunk in iter(lambda: binary.read(1024 * 1024), b""):
                binary_hash.update(chunk)

        path = folder / "config.json"
        credential = secrets.token_hex(32)
        config = {
            "schema": 1, "revision": args.sdk_revision, "binary": str(args.binary.resolve()),
            "binarySha256": binary_hash.hexdigest(), "fabricDirectory": str(args.fabric.resolve()),
            "lights": [{"id": "lab-light", "node": 1, "endpoint": 1, "dimming": True}],
        }

        def configure(token, enabled=True):
            replacement = folder / "config.tmp"
            replacement.write_text(json.dumps({**config, "tokenSha256": secret_hash(token), "enabled": enabled}))
            replacement.chmod(0o600)
            replacement.replace(path)

        configure(credential)
        key = folder / "key.pem"
        cert = folder / "certificate.pem"
        subprocess.run([
            "openssl", "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
            "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost",
            "-keyout", str(key), "-out", str(cert),
        ], check=True, capture_output=True)
        tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        tls.minimum_version = ssl.TLSVersion.TLSv1_2
        tls.load_cert_chain(cert, key)
        client_tls = ssl.create_default_context(cafile=str(cert))
        with Server(("127.0.0.1", 0), Controller(path, expected_revision=args.sdk_revision), tls) as server:
            worker = threading.Thread(target=server.serve_forever, daemon=True)
            worker.start()
            try:
                def post(operation, body, *, credential=credential):
                    request = urllib.request.Request(
                        f"https://localhost:{server.server_port}/v1/{operation}",
                        data=json.dumps(body).encode(),
                        headers={"Content-Type": "application/json", "Authorization": f"Bearer {credential}"},
                    )
                    with urllib.request.urlopen(request, context=client_tls, timeout=80) as response:
                        return json.load(response)

                evidence = exercise(post, configure, args.sdk_revision)
            finally:
                server.shutdown()
                worker.join()
        if args.evidence:
            args.evidence.write_text(json.dumps(evidence, indent=2) + "\n")
        print(json.dumps(evidence), flush=True)


if __name__ == "__main__":
    main()

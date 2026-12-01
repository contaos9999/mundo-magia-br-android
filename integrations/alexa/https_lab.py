"""Real Alexa adapter calls a CI-only OAuth fixture and an official Home Assistant instance."""
import base64
import hmac
import json
import secrets
import ssl
import sys
import tempfile
import threading
import time
from http.server import BaseHTTPRequestHandler, HTTPServer
from pathlib import Path
from urllib.parse import parse_qs
from urllib.error import HTTPError

from ha_service import HomeAssistantLightService, HttpsJson
from smart_home import handle


def run(cert, key, ha_token_file):
    client = "mmb-ci"
    secret = secrets.token_urlsafe()
    access = secrets.token_urlsafe()
    expected_auth = "Basic " + base64.b64encode(f"{client}:{secret}".encode()).decode()
    authorized = threading.Event()
    authorized.set()
    tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version = ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(cert, key)

    class IntrospectionFixture(BaseHTTPRequestHandler):
        def log_message(self, *_):
            pass

        def do_POST(self):
            with self.server.authorization_lock:
                length = int(self.headers.get("Content-Length", "0"))
                permitted_client = hmac.compare_digest(self.headers.get("Authorization", ""), expected_auth)
                if self.path != "/introspect" or not permitted_client or not 1 <= length <= 12000:
                    self.send_error(403)
                    return
                token = parse_qs(self.rfile.read(length).decode("ascii")).get("token", [""])[0]
                active = authorized.is_set() and hmac.compare_digest(token, access)
                payload = {"active": active}
                if active:
                    payload.update(iss="mmb-ci-oauth", aud="mmb-ci-alexa", sub="parent",
                                   scope="mmb:lights", exp=int(time.time()) + 300)
                raw = json.dumps(payload).encode()
                self.send_response(200)
                self.send_header("Content-Type", "application/json")
                self.send_header("Content-Length", str(len(raw)))
                self.end_headers()
                self.wfile.write(raw)

    def directive(namespace, name, *, token=access, endpoint="light-ci", event=None):
        scope = {"type": "BearerToken", "token": token}
        header = {"namespace": namespace, "name": name, "payloadVersion": "3",
                  "messageId": event or secrets.token_hex(16), "correlationToken": "isolated-ci"}
        if name == "Discover":
            return {"directive": {"header": header, "payload": {"scope": scope}}}
        return {"directive": {"header": header, "endpoint": {"scope": scope, "endpointId": endpoint}, "payload": {}}}

    def result_kind(response):
        return response["event"]["payload"].get("type") or response["event"]["header"]["name"]

    with tempfile.TemporaryDirectory() as directory, HTTPServer(("127.0.0.1", 0), IntrospectionFixture) as server:
        server.authorization_lock = threading.Lock()
        server.socket = tls.wrap_socket(server.socket, server_side=True)
        runner = threading.Thread(target=server.serve_forever, daemon=True)
        runner.start()
        try:
            config = Path(directory) / "adapter.json"
            ledger = Path(directory) / "reservations.sqlite"
            config.write_text(json.dumps({
                "issuer": "mmb-ci-oauth", "audience": "mmb-ci-alexa", "client_id": client,
                "client_secret": secret, "introspection_url": f"https://127.0.0.1:{server.server_port}/introspect",
                "ha_base": "https://127.0.0.1:8444", "ha_token": ha_token_file.read_text().strip(),
                "subjects": {"parent": {"light-ci": {"entity": "light.mmb_fixture_light", "name": "Luz autorizada"}}},
            }))
            config.chmod(0o600)
            transport = HttpsJson(ca_file=str(cert))

            def resolve(message):
                # Recreate the service for every directive, like separate invocations.
                return handle(message, HomeAssistantLightService(config, ledger, http=transport))

            def read(entity, wanted, *, startup=False):
                deadline = time.monotonic() + (60 if startup else 10)
                while time.monotonic() < deadline:
                    try:
                        state = transport.request(
                            f"https://127.0.0.1:8444/api/states/{entity}",
                            headers={"Authorization": "Bearer " + ha_token_file.read_text().strip()},
                        )["state"]
                    except HTTPError as exc:
                        # HA's HTTP endpoint may be ready before the fixture entity exists.
                        # Only the initial fixture readiness check may retry 404.
                        if not startup or exc.code != 404:
                            raise
                        time.sleep(0.25)
                        continue
                    if state == wanted:
                        return
                    time.sleep(0.1)
                raise AssertionError(f"Home Assistant fixture {entity} did not report {wanted}")

            discovered = resolve(directive("Alexa.Discovery", "Discover"))
            assert [item["endpointId"] for item in discovered["event"]["payload"]["endpoints"]] == ["light-ci"]
            assert result_kind(resolve(directive("Alexa", "ReportState", endpoint="unlisted"))) == "NO_SUCH_ENDPOINT"
            assert result_kind(resolve(directive("Alexa", "ReportState", token=secrets.token_urlsafe()))) == "INVALID_AUTHORIZATION_CREDENTIAL"
            read("light.mmb_fixture_light", "off", startup=True)
            read("light.mmb_other_light", "off", startup=True)

            for name, expected in [("TurnOn", "on"), ("TurnOff", "off")]:
                request = directive("Alexa.PowerController", name)
                result = resolve(request)
                assert result_kind(result) in {"Response", "ENDPOINT_UNREACHABLE"}
                if result_kind(result) == "Response":
                    assert result["context"]["properties"][0]["value"] == expected.upper()
                read("light.mmb_fixture_light", expected)
                assert result_kind(resolve(request)) == "ENDPOINT_UNREACHABLE"
                state = resolve(directive("Alexa", "ReportState"))
                assert result_kind(state) == "StateReport"
                assert state["context"]["properties"][0]["value"] == expected.upper()
            authorized.clear()
            assert result_kind(resolve(directive("Alexa.PowerController", "TurnOn"))) == "INVALID_AUTHORIZATION_CREDENTIAL"
            read("light.mmb_fixture_light", "off")
            read("light.mmb_other_light", "off")
            print("Alexa handler: HTTPS introspection fixture and real HA readback, filtered discovery, durable replay, revoked token")
        finally:
            server.shutdown()
            runner.join()


if __name__ == "__main__":
    run(*(Path(value) for value in sys.argv[1:]))

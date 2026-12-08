#!/usr/bin/env python3
"""RNF-13 host-side TLS fixture and two-process adjudicator.

No production devices, credentials or HA instance. The endpoint implements only
the narrow HA-compatible API needed by the production Android scene. Its state
and request ledger live outside the killed app process.
"""
import hashlib
import http.server
import json
import pathlib
import re
import ssl
import subprocess
import sys
import threading
import time

APP = "br.com.mundomagia.app"
RUNNER = APP + ".test/androidx.test.runner.AndroidJUnitRunner"
CLASS = APP + ".Rnf13ProcessDeathTest"
FIRST, SECOND = "light.rnf13_first", "light.rnf13_second"
RESULT = pathlib.Path("rnf13-results")
RESULT.mkdir(exist_ok=True)
fixture = pathlib.Path(sys.argv[1])
token = (fixture / "token.txt").read_text().strip()
start_time = time.monotonic()
lock = threading.Lock()
release_second = threading.Event()
events = []
states = {FIRST: "off", SECOND: "off"}
proof = {"status": "FAILED", "criterion": "RNF-13", "fixture": "isolated HA-compatible HTTPS service"}

def now():
    return round(time.monotonic() - start_time, 6)

def snapshot():
    with lock:
        return {"events": [dict(e) for e in events], "states": dict(states)}

def adb(*args, timeout=20, check=True):
    return subprocess.run(["adb", *args], capture_output=True, text=True,
                          timeout=timeout, check=check)

def pid():
    return adb("shell", "pidof", APP, timeout=4, check=False).stdout.strip()

class Handler(http.server.BaseHTTPRequestHandler):
    def log_message(self, *_):
        pass

    def response(self, code, body):
        data = json.dumps(body).encode()
        self.send_response(code)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        try:
            self.wfile.write(data)
        except (BrokenPipeError, ConnectionResetError, ssl.SSLError):
            pass

    def event(self, method, entity, valid):
        with lock:
            events.append({"method": method, "entity": entity,
                           "valid": valid, "at": now()})

    def do_GET(self):
        entity = self.path.removeprefix("/api/states/")
        valid = (self.path == "/api/states/" + entity and entity in states and
                 self.headers.get("Authorization") == "Bearer " + token)
        self.event("GET", entity, valid)
        if not valid:
            self.response(403, {})
            return
        if entity == SECOND:
            # First action is already observed. Prevent the next write until
            # the host has proven that the original app process is dead.
            release_second.wait(10)
        with lock:
            value = states[entity]
        self.response(200, {"entity_id": entity, "state": value, "attributes": {}})

    def do_POST(self):
        try:
            size = int(self.headers.get("Content-Length", "0"))
            if not 0 < size <= 4096:
                raise ValueError("size")
            entity = json.loads(self.rfile.read(size)).get("entity_id")
        except (ValueError, AttributeError):
            entity = None
        valid = (self.path == "/api/services/light/turn_on" and entity in states and
                 self.headers.get("Authorization") == "Bearer " + token)
        with lock:
            events.append({"method": "POST", "entity": entity, "valid": valid, "at": now()})
            if valid:
                states[entity] = "on"
        self.response(200 if valid else 403, [] if valid else {})

EXPECTED = [("GET", FIRST), ("POST", FIRST), ("GET", FIRST), ("GET", SECOND)]

def check_ledger():
    observed = snapshot()
    assert [(e["method"], e["entity"]) for e in observed["events"]] == EXPECTED, observed
    assert all(e["valid"] for e in observed["events"]), observed
    assert observed["states"] == {FIRST: "on", SECOND: "off"}, observed
    return observed

server = http.server.ThreadingHTTPServer(("127.0.0.1", 8444), Handler)
tls = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
tls.load_cert_chain(fixture / "certificate.pem", fixture / "key.pem")
server.socket = tls.wrap_socket(server.socket, server_side=True)
threading.Thread(target=server.serve_forever, daemon=True).start()

seed = None
try:
    proof["candidate"] = subprocess.check_output(["git", "rev-parse", "HEAD^"], text=True).strip()
    proof["evidenceCommit"] = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
    proof["certificateSha256"] = hashlib.sha256(
        ssl.PEM_cert_to_DER_cert((fixture / "certificate.pem").read_text())).hexdigest()
    assert not snapshot()["events"]
    with (RESULT / "interrupted-instrumentation.txt").open("w") as log:
        seed = subprocess.Popen(["adb", "shell", "am", "instrument", "-w", "-r",
                                 "-e", "class", CLASS + "#startAuthorizedSceneAndAwaitExternalTermination",
                                 "-e", "mmbRnf13", "true", RUNNER], stdout=log, stderr=subprocess.STDOUT)
        deadline = time.monotonic() + 150
        while time.monotonic() < deadline:
            observed = snapshot()
            if len(observed["events"]) >= 4:
                break
            assert seed.poll() is None, "First instrumentation exited before active scene"
            time.sleep(0.05)
        before = check_ledger()
        assert seed.poll() is None, "First instrumentation not alive during scene"
        old_pid = pid()
        assert re.fullmatch(r"[1-9][0-9]*", old_pid), old_pid
        proof["beforeTermination"] = before
        proof["oldPid"] = int(old_pid)
        # The production transport has a five-second read timeout. Prove death
        # while the second read is blocked, before that timeout could complete.
        assert now() - before["events"][-1]["at"] < 4
        proof["terminationRequestedAt"] = now()
        adb("shell", "am", "force-stop", APP, timeout=4)
        dead_deadline = time.monotonic() + 2
        while pid() and time.monotonic() < dead_deadline:
            time.sleep(0.05)
        assert not pid(), "Old application process survived force-stop"
        proof["oldProcessAbsentAt"] = now()
        assert proof["oldProcessAbsentAt"] - before["events"][-1]["at"] < 5, proof
        release_second.set()
        seed.wait(timeout=15)
    interrupted = (RESULT / "interrupted-instrumentation.txt").read_text()
    assert "OK (1 test)" not in interrupted, "Interrupted method must not complete"
    assert f"rnf13_seed_pid={old_pid}" in interrupted, interrupted[-4000:]
    check_ledger()

    proof["restartRequestedAt"] = now()
    result = adb("shell", "am", "instrument", "-w", "-r",
                 "-e", "class", CLASS + "#restartLoadsDefinitionWithoutRestoringAuthorizationOrReplay",
                 "-e", "mmbRnf13", "true", "-e", "oldPid", old_pid, RUNNER,
                 timeout=180, check=False)
    text = result.stdout + result.stderr
    (RESULT / "restart-instrumentation.txt").write_text(text)
    assert result.returncode == 0 and "OK (1 test)" in text, text[-4000:]
    assert not re.search(r"FAILURES|INSTRUMENTATION_FAILED|INSTRUMENTATION_ABORTED", text), text[-4000:]
    m = re.search(r"rnf13_restart_pid=([0-9]+)", text)
    assert m and int(m.group(1)) != int(old_pid), text[-4000:]
    assert "rnf13_restart_observed=true" in text, text[-4000:]
    proof["newPid"] = int(m.group(1))
    proof["restartCompletedAt"] = now()
    assert proof["restartCompletedAt"] - proof["restartRequestedAt"] >= 65
    proof["afterRestart"] = check_ledger()
    proof["writeCountBeforeTermination"] = 1
    proof["writeCountAfterRestart"] = 1
    proof["status"] = "PASS"
finally:
    release_second.set()
    if seed is not None and seed.poll() is None:
        adb("shell", "am", "force-stop", APP, check=False)
        seed.kill()
        seed.wait()
    proof["finalLedger"] = snapshot()
    (RESULT / "rnf13-proof.json").write_text(json.dumps(proof, indent=2) + "\n")
    server.shutdown()
    server.server_close()

print("RNF-13 PASS: original PID terminated during scene, distinct PID, exactly one write and no replay")

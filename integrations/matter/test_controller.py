import unittest, tempfile, os, hashlib, json, time, socket, ssl, subprocess, threading, urllib.request, urllib.error
from unittest.mock import patch
from pathlib import Path
from server import Server
from controller import read_value,Controller,Rejected,CHIP_REVISION,secret_hash,ChipTool
def drip(port,cert,stage):
    """Connects and sends one byte at a time; returns how long the server put up with it."""
    began=time.monotonic()
    raw=socket.create_connection(("127.0.0.1",port),timeout=5)
    try:
        line=raw if stage=="handshake" else ssl.create_default_context(cafile=cert).wrap_socket(raw,server_hostname="localhost")
        data=b"\x16\x03\x01\x02\x00"+b"\x01"*400 if stage=="handshake" else b"POST /v1/list HTTP/1.1\r\nX-Slow: "+b"a"*400
        with line:
            line.settimeout(.1)
            for n in range(len(data)):
                line.sendall(data[n:n+1])
                try:
                    if line.recv(1)==b"":break
                except TimeoutError:pass
    except OSError:pass
    finally:raw.close()
    return time.monotonic()-began

class NativeMatterTest(unittest.TestCase):
    def test_exact_attribute_path_and_values(self):
        log="CHIP:TOO: Endpoint: 1 Cluster: 0x0000_0006 Attribute 0x0000_0000 DataVersion: 22\nCHIP:TOO:   OnOff: TRUE\n"
        self.assertIs(True,read_value(log,1,6,"OnOff"))
        for bad in (log+log,log.replace("Endpoint: 1","Endpoint: 2"),log.replace("TRUE","maybe"),"OnOff: TRUE"):
            with self.assertRaises(Rejected):read_value(bad,1,6,"OnOff")
        descriptor="CHIP:TOO: Endpoint: 1 Cluster: 0x0000_001D Attribute 0x0000_0000 DataVersion: 22\nCHIP:TOO: DeviceType: 257\n"
        self.assertTrue(read_value(descriptor,1,29,"DeviceType"))
        # Exact observed CHIP v1.4.2.0 format from run 46533618670.
        actual="[1796080817.578] [11956:11958] [TOO] Endpoint: 1 Cluster: 0x0000_001D Attribute 0x0000_0000 DataVersion: 1368609337\n[1796080817.578] [11956:11958] [TOO]   DeviceTypeList: 1 entries\n[1796080817.578] [11956:11958] [TOO]       DeviceType: 268 (Color Temperature Light)\n"
        self.assertTrue(read_value(actual,1,29,"DeviceType"))
        for bad in (actual.replace("268","266"),actual+"CHIP:TOO: DeviceType: invalid\n",actual+"CHIP:TOO: DeviceType: 266 (Door Lock)\n"):
            with self.assertRaises(Rejected):read_value(bad,1,29,"DeviceType")
        with self.assertRaises(Rejected):read_value(descriptor.replace("257","266"),1,29,"DeviceType")
    def test_allowlist_revocation_and_durable_replay(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);fabric=root/"fabric";fabric.mkdir(mode=0o700)
            binary=root/"chip-tool";binary.write_text("fixture");binary.chmod(0o700)
            token="a"*64
            config={"schema":1,"revision":CHIP_REVISION,"enabled":True,"binary":str(binary),"binarySha256":hashlib.sha256(binary.read_bytes()).hexdigest(),"fabricDirectory":str(fabric),"tokenSha256":secret_hash(token),"lights":[{"id":"light","node":1,"endpoint":1,"dimming":True}]}
            path=root/"config.json";path.write_text(json.dumps(config));path.chmod(0o600)
            c=Controller(path);self.assertEqual(config,c.load(token))
            with self.assertRaises(Rejected):c.load("b"*64)
            c.reserve(fabric,"c"*64)
            with self.assertRaises(Rejected):Controller(path).reserve(fabric,"c"*64)
            config["enabled"]=False;path.write_text(json.dumps(config))
            with self.assertRaises(Rejected):c.load(token)
    def test_dispatch_requires_fresh_exact_lease_and_no_preflight_replay(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);fabric=root/"fabric";fabric.mkdir(mode=0o700)
            binary=root/"chip-tool";binary.write_text("fixture");binary.chmod(0o700)
            token="a"*64
            config={"schema":1,"revision":CHIP_REVISION,"enabled":True,"binary":str(binary),"binarySha256":hashlib.sha256(binary.read_bytes()).hexdigest(),"fabricDirectory":str(fabric),"tokenSha256":secret_hash(token),"lights":[{"id":"light","node":1,"endpoint":1,"dimming":True}]}
            path=root/"config.json";path.write_text(json.dumps(config));path.chmod(0o600)
            c=Controller(path);body={"id":"light","request":"b"*64,"action":"off","level":None}
            with patch("controller.ChipTool") as factory:
                port=factory.return_value;port.light.return_value=True;port.on.return_value=True
                with self.assertRaises(Rejected):c.handle("set",token,body)
                lease=c.handle("prepare",token,body)["lease"]
                port.set.assert_not_called()
                c.leases[lease]["expires"]=time.monotonic()-1
                with self.assertRaises(Rejected):c.handle("set",token,{**body,"lease":lease})
                port.set.assert_not_called()
                lease=c.handle("prepare",token,body)["lease"]
                with self.assertRaises(Rejected):c.handle("set",token,{**body,"action":"on","lease":lease})
                port.set.assert_not_called()
                lease=c.handle("prepare",token,body)["lease"];port.on.return_value=False
                self.assertTrue(c.handle("set",token,{**body,"lease":lease})["confirmed"])
                port.set.assert_called_once_with(1,1,"off",None)
                with self.assertRaises(Rejected):c.handle("set",token,{**body,"lease":lease})
                port.set.assert_called_once()
    def test_binary_digest_portable_and_tamper_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp);fabric=root/"fabric";fabric.mkdir(mode=0o700)
            binary=root/"chip-tool";binary.write_bytes(b"fixture"*200000);binary.chmod(0o700)
            digest=hashlib.sha256(binary.read_bytes()).hexdigest()
            port=ChipTool(binary,digest,fabric)
            port.verify_binary()
            binary.write_bytes(b"changed")
            with self.assertRaises(Rejected):port.verify_binary()
    def test_a_slow_client_does_not_keep_the_house_waiting(self):
        class Lamps:
            """Takes longer than the client is given to speak, like a real native command."""
            def handle(self,action,token,body):
                time.sleep(1.5)
                return {"action":action}
        with tempfile.TemporaryDirectory() as tmp:
            key=Path(tmp)/"key";cert=Path(tmp)/"cert"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1","-subj","/CN=localhost","-addext","subjectAltName=DNS:localhost","-keyout",str(key),"-out",str(cert)],check=True,capture_output=True)
            ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key)
            server=Server(("127.0.0.1",0),Lamps(),ctx);server.patience=1
            worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
            client=ssl.create_default_context(cafile=str(cert))
            def ask():
                req=urllib.request.Request(f"https://localhost:{server.server_port}/v1/list",data=b"{}",headers={"Content-Type":"application/json","Authorization":"Bearer "+"a"*64})
                with urllib.request.urlopen(req,context=client,timeout=5) as reply:
                    self.assertNotIn("Python",reply.headers.get("Server"))
                    return json.load(reply)
            try:
                for stage in ("handshake","request"):
                    self.assertLess(drip(server.server_port,str(cert),stage),4)
                    self.assertEqual({"action":"list"},ask())
                with patch("server.json.loads",side_effect=RecursionError),self.assertRaises(urllib.error.HTTPError) as refused:ask()
                with refused.exception as answer:self.assertEqual(403,answer.code)
            finally:server.shutdown();server.server_close();worker.join(3)
if __name__=="__main__":unittest.main()

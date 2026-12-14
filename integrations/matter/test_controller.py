import unittest, tempfile, os, hashlib, json, time
from unittest.mock import patch
from pathlib import Path
from controller import read_value,Controller,Rejected,CHIP_REVISION,secret_hash,ChipTool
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
if __name__=="__main__":unittest.main()

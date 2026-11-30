import unittest, tempfile, os, hashlib, json
from pathlib import Path
from controller import read_value,Controller,Rejected,CHIP_REVISION,secret_hash
class NativeMatterTest(unittest.TestCase):
    def test_exact_attribute_path_and_values(self):
        log="CHIP:TOO: Endpoint: 1 Cluster: 0x0000_0006 Attribute 0x0000_0000 DataVersion: 22\nCHIP:TOO:   OnOff: TRUE\n"
        self.assertIs(True,read_value(log,1,6,"OnOff"))
        for bad in (log+log,log.replace("Endpoint: 1","Endpoint: 2"),log.replace("TRUE","maybe"),"OnOff: TRUE"):
            with self.assertRaises(Rejected):read_value(bad,1,6,"OnOff")
        descriptor="CHIP:TOO: Endpoint: 1 Cluster: 0x0000_001D Attribute 0x0000_0000 DataVersion: 22\nCHIP:TOO: DeviceType: 257\n"
        self.assertTrue(read_value(descriptor,1,29,"DeviceType"))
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
if __name__=="__main__":unittest.main()

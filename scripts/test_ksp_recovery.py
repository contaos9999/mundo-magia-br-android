import hashlib
from io import BytesIO
from pathlib import Path
import tempfile
import unittest
from ksp_recovery import get_artifact, read_pins, MIRROR

class RecoveryTests(unittest.TestCase):
    def test_manifest(self):
        self.assertEqual(len(read_pins(Path(__file__).with_name("ksp_recovery.sha256"))),14)
    def test_cache_and_mirror_integrity(self):
        data=b"pinned fixture"
        row=("com/google/devtools/ksp/test/1.0-1.0/test-1.0-1.0.jar",
             hashlib.sha256(data).hexdigest(),"test","1.0-1.0","test-1.0-1.0.jar")
        class Source:
            def __init__(self, payload):
                self.payload=payload
                self.calls=[]
            def open(self,url,timeout):
                self.calls.append((url,timeout))
                return BytesIO(self.payload)
        with tempfile.TemporaryDirectory() as tmp:
            cache=Path(tmp)
            source=Source(data)
            self.assertEqual(get_artifact(row,cache,source),data)
            self.assertEqual(source.calls,[(MIRROR+row[0],25)])
            path=cache/"com.google.devtools.ksp"/row[2]/row[3]/"fixture"/row[4]
            path.parent.mkdir(parents=True)
            path.write_bytes(data)
            source=Source(b"bad")
            self.assertEqual(get_artifact(row,cache,source),data)
            self.assertEqual(source.calls,[])
            path.write_bytes(b"bad cache")
            with self.assertRaises(ValueError):
                get_artifact(row,cache,source)
            self.assertEqual(get_artifact(row,cache,Source(data)),data)
            shared=cache/"shared"
            member=shared/row[0]
            member.parent.mkdir(parents=True)
            member.write_bytes(data)
            source=Source(b"bad")
            self.assertEqual(get_artifact(row,cache,source,shared),data)
            self.assertEqual(source.calls,[])
            member.write_bytes(b"corrupt shared")
            with self.assertRaises(ValueError):
                get_artifact(row,cache,Source(b"bad"),shared)
            self.assertEqual(get_artifact(row,cache,Source(data),shared),data)
            member.unlink()
            path.write_bytes(data)
            member.symlink_to(path)
            source=Source(b"bad")
            self.assertEqual(get_artifact(row,cache,source,shared),data)
            self.assertEqual(source.calls,[])
            path.write_bytes(b"bad")
            with self.assertRaises(ValueError):
                get_artifact(row,cache,Source(b"bad"),shared)

if __name__=="__main__":
    unittest.main()

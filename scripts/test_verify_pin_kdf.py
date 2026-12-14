#!/usr/bin/env python3
"""Synthetic metadata fixtures exercise verification only, not native code."""
import json, struct, tempfile, unittest, zipfile
from pathlib import Path
from verify_pin_kdf import ABIS, LICENSE, LIBS, SIGNED, digest, inputs, verify

HEAD="a"*40

def elf(abi,alignment=16384):
    cls,machine=ABIS[abi]
    raw=bytearray(128)
    raw[:6]=b"\x7fELF"+bytes([cls,1])
    struct.pack_into("<HH",raw,16,3,machine)
    if cls==2:
        struct.pack_into("<Q",raw,32,64)
        struct.pack_into("<HH",raw,54,56,1)
        struct.pack_into("<IIQQQQQQ",raw,64,1,5,0,0,0,128,128,alignment)
    else:
        struct.pack_into("<I",raw,28,64)
        struct.pack_into("<HH",raw,42,32,1)
        struct.pack_into("<IIIIIIII",raw,64,1,0,0,0,128,128,5,alignment)
    return bytes(raw)

class NativeBundle(unittest.TestCase):
    def setUp(self):
        self.tmp=tempfile.TemporaryDirectory()
        self.root=Path(self.tmp.name)/"bundle"
        self.root.mkdir()
        for abi in ABIS:
            p=self.root/f"jni/{abi}/libmmb_pin_kdf.so"
            p.parent.mkdir(parents=True)
            p.write_bytes(elf(abi))
            (self.root/f"elf-{abi}.txt").write_text("NEEDED [libc.so]\nBIND_NOW\n")
        p=self.root/LICENSE;p.parent.mkdir(parents=True);p.write_bytes(b"fixture license\n"*100)
        (self.root/"provenance.json").write_text(json.dumps({**inputs(),"checkout":HEAD}))
        self.sums()
    def tearDown(self):
        self.tmp.cleanup()
    def sums(self):
        (self.root/"SHA256SUMS").write_text("".join(digest(self.root/p)+"  "+p+"\n" for p in sorted(SIGNED)))
    def test_valid(self):
        self.assertEqual(verify(self.root,HEAD),HEAD)
    def test_tampering(self):
        (self.root/"jni/x86_64/libmmb_pin_kdf.so").write_bytes(b"changed")
        with self.assertRaisesRegex(ValueError,"digest"):verify(self.root)
    def test_wrong_checkout(self):
        with self.assertRaisesRegex(ValueError,"checkout"):verify(self.root,"b"*40)
    def test_wrong_abi(self):
        (self.root/"jni/x86_64/libmmb_pin_kdf.so").write_bytes(elf("arm64-v8a"));self.sums()
        with self.assertRaisesRegex(ValueError,"machine"):verify(self.root)
    def test_alignment(self):
        (self.root/"jni/arm64-v8a/libmmb_pin_kdf.so").write_bytes(elf("arm64-v8a",4096));self.sums()
        with self.assertRaisesRegex(ValueError,"16KiB"):verify(self.root)
    def test_private_dependency(self):
        (self.root/"elf-x86_64.txt").write_text("NEEDED [libcrypto.so]\nBIND_NOW\n");self.sums()
        with self.assertRaisesRegex(ValueError,"shared-library"):verify(self.root)
    def test_extra_file(self):
        (self.root/"unexpected").touch()
        with self.assertRaisesRegex(ValueError,"unexpected"):verify(self.root)
    def test_apk_exact_bytes(self):
        apk=Path(self.tmp.name)/"fixture.apk"
        with zipfile.ZipFile(apk,"w") as z:
            for p in LIBS:z.write(self.root/p,p.replace("jni/","lib/",1))
            z.write(self.root/LICENSE,"META-INF/MMBR-OPENSSL-LICENSE.txt")
        self.assertEqual(verify(self.root,HEAD,apk),HEAD)
        with zipfile.ZipFile(apk,"a") as z:
            z.writestr("lib/unknown/libmmb_pin_kdf.so",b"unexpected")
        with self.assertRaisesRegex(ValueError,"ABI"):verify(self.root,HEAD,apk)
if __name__=="__main__":
    unittest.main()

#!/usr/bin/env python3
"""Verify canonical PIN native bundle, exact reviewed inputs and APK bytes."""
import argparse, hashlib, json, re, struct, subprocess, zipfile
from pathlib import Path

ROOT=Path(__file__).resolve().parent.parent
ABIS={"armeabi-v7a":(1,40),"arm64-v8a":(2,183),"x86":(1,3),"x86_64":(2,62)}
LIBS={f"jni/{abi}/libmmb_pin_kdf.so" for abi in ABIS}
APK_ABIS={"conventional":frozenset(ABIS),"matter":frozenset(("arm64-v8a","x86_64")),"matter-virtual":frozenset(("x86_64",))}
LICENSE="notices/META-INF/MMBR-OPENSSL-LICENSE.txt"
FILES=LIBS|{LICENSE}
REPORTS={f"elf-{abi}.txt" for abi in ABIS}
SIGNED=FILES|REPORTS
SOURCE_SHA="809c73022dfbda5dc7c6c6908cb838d59cbbace61c02f4e6b5cbf0b3c456ca03"
UPSTREAM_COMMIT="938b2b47eb2a7c2d12fd0f23aa14b560249883ca"
NDK="28.2.13676358"

def require(ok,message):
    if not ok: raise ValueError(message)

def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def inputs():
    return {"schema":1,"openssl":"3.5.10","source_sha256":SOURCE_SHA,
            "upstream_commit":UPSTREAM_COMMIT,"ndk":NDK,"min_api":31,
            "abis":sorted(ABIS),"builder_sha256":digest(ROOT/"scripts/build_pin_kdf.sh"),
            "wrapper_sha256":digest(ROOT/"integrations/pin-kdf/pin_kdf.c")}

def checkout():
    return subprocess.check_output(["git","-C",str(ROOT),"rev-parse","HEAD"],text=True).strip()

def verify_elf(raw,abi):
    cls,machine=ABIS[abi]
    require(len(raw)>64 and raw[:4]==b"\x7fELF" and raw[4]==cls and raw[5]==1,"wrong ELF class/endian: "+abi)
    require(struct.unpack_from("<HH",raw,16)==(3,machine),"wrong ELF type/machine: "+abi)
    if cls==2:
        off=struct.unpack_from("<Q",raw,32)[0]
        size,num=struct.unpack_from("<HH",raw,54)
        fmt="<IIQQQQQQ"; align_index=7; offset_index=2; virtual_index=3
    else:
        off=struct.unpack_from("<I",raw,28)[0]
        size,num=struct.unpack_from("<HH",raw,42)
        fmt="<IIIIIIII"; align_index=7; offset_index=1; virtual_index=2
    require(0<num<=256 and size>=struct.calcsize(fmt) and off+size*num<=len(raw),"bad ELF program headers")
    loads=0
    for i in range(num):
        row=struct.unpack_from(fmt,raw,off+i*size)
        if row[0]==1:
            loads+=1
            align=row[align_index]
            require(align>=16384 and align&(align-1)==0 and
                    row[offset_index]%align==row[virtual_index]%align,"ELF load segment not 16KiB aligned")
    require(loads>0,"no ELF load segments")

def verify(out,expected_checkout=None,apk=None,apk_mode="conventional"):
    require(apk_mode in APK_ABIS,"unknown APK mode")
    require(apk is not None or apk_mode=="conventional","APK mode requires APK")
    require(out.is_dir() and not out.is_symlink(),"native bundle absent")
    paths=list(out.rglob("*"))
    require(not any(p.is_symlink() for p in paths),"symlink in bundle")
    require({p.relative_to(out).as_posix() for p in paths if p.is_file()}==FILES|REPORTS|{"SHA256SUMS","provenance.json"},"unexpected native bundle files")
    meta=json.loads((out/"provenance.json").read_text())
    actual_checkout=meta.pop("checkout",None)
    require(meta==inputs() and isinstance(actual_checkout,str) and re.fullmatch("[0-9a-f]{40}",actual_checkout),"native source/recipe provenance mismatch")
    if expected_checkout is not None:
        require(actual_checkout==expected_checkout,"native producer checkout mismatch")
    rows=(out/"SHA256SUMS").read_text().splitlines()
    require(len(rows)==len(SIGNED) and all(re.fullmatch("[0-9a-f]{64}  [A-Za-z0-9_./-]+",r) for r in rows),"bad SHA manifest")
    sums={r[66:]:r[:64] for r in rows}
    require(set(sums)==SIGNED and all(digest(out/p)==d for p,d in sums.items()),"native artifact digest mismatch")
    require((out/LICENSE).stat().st_size>1000,"OpenSSL license absent")
    for abi in ABIS:
        verify_elf((out/f"jni/{abi}/libmmb_pin_kdf.so").read_bytes(),abi)
        report=(out/f"elf-{abi}.txt").read_text()
        needed=re.findall(r"NEEDED.*?\[([^\]]+)\]",report)
        require(bool(needed) and set(needed)<={"libc.so","libdl.so","libm.so"},"unexpected shared-library dependency: "+abi)
        require("BIND_NOW" in report,"missing immediate binding")
    if apk is not None:
        with zipfile.ZipFile(apk) as z:
            expected={f"lib/{abi}/libmmb_pin_kdf.so" for abi in APK_ABIS[apk_mode]}
            actual=[p for p in z.namelist() if p.endswith("/libmmb_pin_kdf.so")]
            require(set(actual)==expected and len(actual)==len(expected),"APK native ABI mismatch: "+apk_mode)
            for p in expected:
                require(hashlib.sha256(z.read(p)).hexdigest()==sums[p.replace("lib/","jni/",1)],"APK native bytes changed")
            require(z.read("META-INF/MMBR-OPENSSL-LICENSE.txt")== (out/LICENSE).read_bytes(),"APK license missing or changed")
    return actual_checkout

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("out",type=Path)
    parser.add_argument("--record",action="store_true")
    parser.add_argument("--checkout")
    parser.add_argument("--apk",type=Path)
    parser.add_argument("--apk-mode",choices=sorted(APK_ABIS),default="conventional")
    args=parser.parse_args()
    if args.record:
        p=args.out/"provenance.json"
        require(not p.exists(),"refuse replacing native provenance")
        p.write_text(json.dumps({**inputs(),"checkout":checkout()},sort_keys=True)+"\n")
    print("Verified native PIN source/ABIs:",verify(args.out,args.checkout,args.apk,args.apk_mode))

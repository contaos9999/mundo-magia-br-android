#!/usr/bin/env python3
"""Assemble SDK artifacts from both pinned upstream Android builds, no demo APK."""
import hashlib
import pathlib
import shutil
import sys
import zipfile

REV = "3bcdd56ba54fb88b2afb4bfef575014671df7aa7"
JARS = ("CHIPController.jar", "CHIPInteractionModel.jar", "OnboardingPayload.jar",
        "AndroidPlatform.jar", "libMatterJson.jar", "libMatterTlv.jar",
        "CHIPClusters.jar", "CHIPClusterID.jar")
LIBS = ("libCHIPController.so", "libc++_shared.so")

def classes(path):
    with zipfile.ZipFile(path) as z:
        names = [n for n in z.namelist() if n.endswith(".class")]
        if not names or len(names) != len(set(names)):
            raise ValueError(f"Invalid classes: {path.name}")
        return {n: hashlib.sha256(z.read(n)).hexdigest() for n in names}

def checked(root, abi, patch_sha):
    if (root / "revision.txt").read_text().strip() != REV:
        raise ValueError("Wrong upstream revision")
    if (root / "patch.sha256").read_text().strip() != patch_sha:
        raise ValueError("Wrong Matter SDK local patch")
    expected = {f"jars/{j}" for j in JARS} | {f"jni/{abi}/{s}" for s in LIBS}
    entries = {}
    for line in (root / "SHA256SUMS").read_text().splitlines():
        digest, name = line.split("  ", 1)
        if name in entries or name not in expected:
            raise ValueError("Invalid artifact manifest")
        entries[name] = digest
    if entries.keys() != expected:
        raise ValueError("Missing SDK binaries")
    for name, digest in entries.items():
        p = root / name
        if not p.is_file() or p.is_symlink() or hashlib.sha256(p.read_bytes()).hexdigest() != digest:
            raise ValueError(f"Hash mismatch: {name}")
    return entries

def main():
    arm, x64, out, patch = map(pathlib.Path, sys.argv[1:])
    patch_sha = hashlib.sha256(patch.read_bytes()).hexdigest()
    if out.exists():
        raise ValueError("Output must not already exist")
    checked(arm, "arm64-v8a", patch_sha)
    checked(x64, "x86_64", patch_sha)
    for name in JARS:
        if classes(arm / "jars" / name) != classes(x64 / "jars" / name):
            raise ValueError(f"Java classes differ across builds: {name}")
    (out / "jars").mkdir(parents=True)
    for name in JARS:
        shutil.copyfile(arm / "jars" / name, out / "jars" / name)
    for root, abi in ((arm, "arm64-v8a"), (x64, "x86_64")):
        for name in LIBS:
            target = out / "jni" / abi / name
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(root / "jni" / abi / name, target)
    shutil.copyfile(arm / "LICENSE", out / "LICENSE")
    (out / "revision.txt").write_text(REV + "\n")
    (out / "patch.sha256").write_text(patch_sha + "\n")
    paths = sorted(p for sub in ("jars", "jni") for p in (out / sub).rglob("*") if p.is_file())
    (out / "SHA256SUMS").write_text("".join(f"{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(out).as_posix()}\n" for p in paths))

if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Supply the pinned Android SDK build with verified Maven Central artifacts."""
import argparse
import hashlib
from pathlib import Path
import re
import subprocess
from tempfile import NamedTemporaryFile
from urllib.request import urlopen
from urllib.error import HTTPError
from time import sleep
from maven_retry import retry_delay

CENTRAL = "https://repo.maven.apache.org/maven2/"
UPSTREAM_SCRIPT = Path("third_party/java_deps/set_up_java_deps.sh")
UNUSED_JAR = "google-collect-1.0-rc1.jar"
UPSTREAM_ROW = re.compile(r'^download_jar "([^"]+)" "([^"]+)" "([^"]+)"$', re.MULTILINE)
LOCK_ROW = re.compile(r"([0-9a-f]{64})  ([A-Za-z0-9_.-]+(?:/[A-Za-z0-9_.-]+)+\.jar)")
MAX_ARTIFACT_BYTES = 8 * 1024 * 1024


def read_lock(lock: Path) -> dict[str, str]:
    rows = [LOCK_ROW.fullmatch(line) for line in lock.read_text().splitlines()]
    if not rows or any(row is None for row in rows):
        raise ValueError("Invalid Matter Java dependency lock")
    hashes = {row[2]: row[1] for row in rows}
    names = {Path(coordinate).name for coordinate in hashes}
    if (len(rows) != len(hashes) or len(names) != len(hashes)
            or any(part in (".", "..") for coordinate in hashes for part in coordinate.split("/"))):
        raise ValueError("Ambiguous Matter Java dependency lock")
    return hashes


def verified_cached(target: Path, digest: str) -> bytes | None:
    if target.is_file() and not target.is_symlink():
        with target.open("rb") as cached:
            data = cached.read(MAX_ARTIFACT_BYTES + 1)
        if len(data) <= MAX_ARTIFACT_BYTES and hashlib.sha256(data).hexdigest() == digest:
            return data
    return None


def verified_download(coordinate: str, digest: str, target: Path) -> bytes:
    data = verified_cached(target, digest)
    if data is not None:
        return data
    for attempt in range(2):
        try:
            with urlopen(CENTRAL + coordinate, timeout=45) as response:
                data = response.read(MAX_ARTIFACT_BYTES + 1)
        except HTTPError as error:
            if error.code != 429 or attempt:
                raise
            delay = retry_delay(error.headers.get("Retry-After") if error.headers else None)
            if delay is None:
                raise
            error.close()
            print(f"Maven Central HTTP 429: waiting {delay}s for one retry.", flush=True)
            sleep(delay)
            continue
        if len(data) > MAX_ARTIFACT_BYTES or hashlib.sha256(data).hexdigest() != digest:
            raise ValueError(f"SHA-256 mismatch: {coordinate}")
        return data
    raise RuntimeError("Unreachable download state")


def atomic_write(target: Path, data: bytes) -> None:
    with NamedTemporaryFile(dir=target.parent, delete=False) as temporary:
        name = Path(temporary.name)
        try:
            temporary.write(data)
            temporary.close()
            name.replace(target)
        finally:
            name.unlink(missing_ok=True)


def checked_dir(path: Path) -> None:
    path.mkdir(parents=True, exist_ok=True)
    if path.is_symlink() or not path.is_dir():
        raise ValueError("Unsafe dependency directory")


def prefetch(lock: Path, cache: Path) -> None:
    hashes = read_lock(lock)
    checked_dir(cache)
    for coordinate, digest in hashes.items():
        target = cache / Path(coordinate).name
        data = verified_download(coordinate, digest, target)
        atomic_write(target, data)
        print(f"SHA-256 verified: {target.name}", flush=True)


def prepare(chip: Path, lock: Path, verified_dir: Path | None = None) -> None:
    upstream = chip / UPSTREAM_SCRIPT
    source = upstream.read_text()
    declarations = UPSTREAM_ROW.findall(source)
    expected = {f"{path.rstrip('/')}/{jar}" for _, path, jar in declarations if jar != UNUSED_JAR}
    unused = [row for row in declarations if row[2] == UNUSED_JAR]
    hashes = read_lock(lock)
    if hashes.keys() != expected or len(unused) != 1:
        raise ValueError("Matter SDK Java dependency declarations changed")

    # The legacy WSO2 download has no consumer in the pinned upstream tree.
    references = subprocess.run(
        ["git", "grep", "-n", "-F", UNUSED_JAR, "--", ".", f":!{UPSTREAM_SCRIPT}"],
        cwd=chip,
        capture_output=True,
        text=True,
    )
    if references.returncode != 1:
        raise ValueError(f"Cannot confirm the legacy JAR is unused: {references.stdout}{references.stderr}")

    artifacts = upstream.parent / "artifacts"
    checked_dir(artifacts)
    if verified_dir is not None and (verified_dir.is_symlink() or not verified_dir.is_dir()):
        raise ValueError("Verified dependency directory unavailable")
    for coordinate, digest in hashes.items():
        target = artifacts / Path(coordinate).name
        if verified_dir is None:
            data = verified_download(coordinate, digest, target)
        else:
            # Artifact/cache transport is not trusted. Both architecture jobs verify every byte.
            # No fallback network request when using the shared verified bundle.
            data = verified_cached(verified_dir / target.name, digest)
            if data is None:
                raise ValueError(f"Missing or invalid verified dependency: {target.name}")
        atomic_write(target, data)
        print(f"SHA-256 verified: {target.name}", flush=True)

    legacy_line = "download_jar " + " ".join(f'"{part}"' for part in unused[0])
    upstream.write_text(source.replace(legacy_line + "\n", ""))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("chip", type=Path)
    parser.add_argument("lock", type=Path)
    modes = parser.add_mutually_exclusive_group()
    modes.add_argument("--prefetch", type=Path, metavar="CACHE_DIR")
    modes.add_argument("--verified-dir", type=Path, metavar="BUNDLE_DIR")
    args = parser.parse_args()
    if args.prefetch is not None:
        prefetch(args.lock, args.prefetch)
    else:
        prepare(args.chip, args.lock, args.verified_dir)

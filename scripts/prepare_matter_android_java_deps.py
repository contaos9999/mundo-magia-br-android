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


def verified_download(coordinate: str, digest: str, target: Path) -> bytes:
    if target.is_file() and not target.is_symlink():
        with target.open("rb") as cached:
            data = cached.read(MAX_ARTIFACT_BYTES + 1)
        if len(data) <= MAX_ARTIFACT_BYTES and hashlib.sha256(data).hexdigest() == digest:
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


def prepare(chip: Path, lock: Path) -> None:
    upstream = chip / UPSTREAM_SCRIPT
    source = upstream.read_text()
    declarations = UPSTREAM_ROW.findall(source)
    expected = {f"{path.rstrip('/')}/{jar}" for _, path, jar in declarations if jar != UNUSED_JAR}
    unused = [row for row in declarations if row[2] == UNUSED_JAR]

    rows = [LOCK_ROW.fullmatch(line) for line in lock.read_text().splitlines()]
    if not rows or any(row is None for row in rows):
        raise ValueError("Invalid Matter Java dependency lock")
    hashes = {row[2]: row[1] for row in rows}
    if len(rows) != len(hashes) or hashes.keys() != expected or len(unused) != 1:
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
    artifacts.mkdir(exist_ok=True)
    for coordinate, digest in hashes.items():
        target = artifacts / Path(coordinate).name
        data = verified_download(coordinate, digest, target)
        with NamedTemporaryFile(dir=artifacts, delete=False) as temporary:
            temporary.write(data)
        Path(temporary.name).replace(target)
        print(f"SHA-256 verified: {target.name}", flush=True)

    legacy_line = "download_jar " + " ".join(f'"{part}"' for part in unused[0])
    upstream.write_text(source.replace(legacy_line + "\n", ""))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("chip", type=Path)
    parser.add_argument("lock", type=Path)
    args = parser.parse_args()
    prepare(args.chip, args.lock)

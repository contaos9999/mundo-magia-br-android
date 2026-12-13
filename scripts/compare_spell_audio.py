#!/usr/bin/env python3
"""Local, read-only audio screening. Not a listening test or permission to replace media."""
import argparse
import array
import hashlib
import json
import math
import os
from pathlib import Path
import re
import subprocess
import sys

RATE = 24000
MAX_SECONDS = 120
MAX_BYTES = 64 * 1024 * 1024
ID = re.compile(r"[a-z0-9_]{1,80}")
HEX = re.compile(r"[0-9a-f]{64}")


def require(ok, message):
    if not ok:
        raise ValueError(message)


def local_file(root, relative, expected):
    require(isinstance(relative, str) and isinstance(expected, str) and HEX.fullmatch(expected), "Invalid audio identity")
    path = Path(relative)
    require(not path.is_absolute() and path.parts and all(p not in ("..", ".") for p in path.parts), "Invalid relative path")
    source = root / path
    require(all(not p.is_symlink() for p in [source, *source.parents] if p != root.parent), "Symbolic links are not allowed")
    require(source.resolve().is_relative_to(root) and source.is_file() and 0 < source.stat().st_size <= MAX_BYTES, "Invalid local audio")
    with source.open("rb") as stream:
        require(hashlib.file_digest(stream, "sha256").hexdigest() == expected, "Audio digest differs")
    return source


def command(args):
    result = subprocess.run(args, capture_output=True, timeout=45, check=False)
    require(result.returncode == 0, "Audio probe or decode failed")
    return result.stdout


def db(value):
    return round(20 * math.log10(max(value, 1e-6)), 3)


def measure(source):
    probe = json.loads(command(["ffprobe", "-v", "error", "-protocol_whitelist", "file", "-format_whitelist", "mp3,wav,ogg,flac", "-show_streams", "-show_format", "-of", "json", str(source)]))
    streams = [s for s in probe["streams"] if s.get("codec_type") == "audio"]
    require(len(streams) == 1 and all(s.get("codec_type") == "audio" for s in probe["streams"]), "Expected an audio-only file with one stream")
    stream = streams[0]
    duration = float(probe["format"]["duration"])
    require(math.isfinite(duration) and 0 < duration <= MAX_SECONDS, "Audio duration outside screening bounds")
    require(1 <= int(stream["channels"]) <= 2 and 8000 <= int(stream["sample_rate"]) <= 192000, "Unsupported audio parameters")
    raw = command(["ffmpeg", "-nostdin", "-v", "error", "-xerror", "-protocol_whitelist", "file", "-format_whitelist", "mp3,wav,ogg,flac", "-threads", "1", "-i", str(source), "-map", "0:a:0", "-vn", "-sn", "-dn", "-t", str(MAX_SECONDS + 1), "-ac", "1", "-ar", str(RATE), "-f", "f32le", "pipe:1"])
    require(len(raw) % 4 == 0 and RATE // 10 <= len(raw) // 4 <= RATE * MAX_SECONDS, "Decoded duration outside screening bounds")
    samples = array.array("f"); samples.frombytes(raw)
    if sys.byteorder != "little": samples.byteswap()
    require(all(math.isfinite(x) for x in samples), "Non-finite decoded samples")
    peak = max(abs(x) for x in samples)
    rms = math.sqrt(sum(x*x for x in samples) / len(samples))
    block = RATE // 100
    active = [i for i in range(0, len(samples), block) if math.sqrt(sum(x*x for x in samples[i:i+block]) / len(samples[i:i+block])) >= 10 ** (-45/20)]
    require(active, "No audible region above screening threshold")
    return {"codec": stream["codec_name"], "sample_rate": int(stream["sample_rate"]), "channels": int(stream["channels"]),
            "duration_ms": round(1000*len(samples)/RATE), "peak_dbfs_24k_mono": db(peak), "rms_dbfs_24k_mono": db(rms),
            "near_full_scale_fraction": round(sum(abs(x) >= .999 for x in samples)/len(samples), 8),
            "leading_silence_ms": round(1000*active[0]/RATE), "trailing_silence_ms": round(1000*max(0,len(samples)-active[-1]-block)/RATE)}


def assess(old, new):
    # Screening thresholds only; neither codec nor higher loudness proves quality.
    flags = []
    if new["near_full_scale_fraction"] > old["near_full_scale_fraction"] + .001: flags.append("more_near_full_scale_samples")
    if new["leading_silence_ms"] > old["leading_silence_ms"] + 50: flags.append("longer_initial_silence")
    if abs(new["rms_dbfs_24k_mono"] - old["rms_dbfs_24k_mono"]) > 6: flags.append("large_level_change")
    if abs(new["duration_ms"] - old["duration_ms"]) > max(500, old["duration_ms"]*.3): flags.append("large_duration_change")
    return {"decision": "KEEP_APPROVED_PENDING_LISTENING_AND_ANDROID", "review_flags": flags, "automatic_replacement": False}


def compare(root, rows):
    require(isinstance(rows, list) and 1 <= len(rows) <= 310, "Invalid pair list")
    root = Path(root).resolve(strict=True)
    require(root.is_dir(), "Invalid local root")
    cache, seen, results = {}, set(), []
    for row in rows:
        require(isinstance(row, dict) and set(row) == {"id", "baseline", "candidate"} and isinstance(row["id"], str) and ID.fullmatch(row["id"]), "Invalid pair")
        for key in ("baseline", "candidate"):
            item = row[key]
            require(isinstance(item, dict) and set(item) == {"path", "sha256"}, "Invalid media reference")
        identity = (row["id"], row["baseline"]["sha256"], row["candidate"]["sha256"])
        require(all(isinstance(x, str) for x in identity) and identity not in seen, "Duplicate audio pair")
        seen.add(identity)
        pair = {}
        for key in ("baseline", "candidate"):
            item = row[key]
            path = local_file(root, item["path"], item["sha256"])
            digest = item["sha256"]
            if digest not in cache: cache[digest] = measure(path)
            pair[key] = {"sha256": digest, **cache[digest]}
        results.append({"id": row["id"], **pair, **assess(pair["baseline"], pair["candidate"])})
    return {"schema": 1, "scope": "objective_screening_only", "pairs": results, "automatic_replacement": False}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for key in ("root", "pairs", "out"): p.add_argument("--"+key, type=Path, required=True)
    args = p.parse_args()
    require(os.environ.get("GITHUB_ACTIONS") != "true", "Private audio screening is local only")
    require(args.pairs.stat().st_size <= 1024 * 1024, "Pair manifest too large")
    result = compare(args.root, json.loads(args.pairs.read_text(encoding="utf-8")))
    fd = os.open(args.out, os.O_WRONLY | os.O_CREAT | os.O_EXCL | os.O_NOFOLLOW, 0o600)
    with os.fdopen(fd, "w", encoding="utf-8") as output: json.dump(result, output, ensure_ascii=False, sort_keys=True)
    print(json.dumps({"pairs_screened": len(result["pairs"]), "pairs_flagged": sum(bool(x["review_flags"]) for x in result["pairs"]), "automatic_replacement": False}))


if __name__ == "__main__": main()

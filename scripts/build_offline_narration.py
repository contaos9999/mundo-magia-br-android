#!/usr/bin/env python3
"""Build finite offline narration from the compiled canonical Kotlin inventory."""
import base64
import hashlib
import json
import pathlib
import re
import subprocess
import sys
import tempfile

def run(args, **kw):
    return subprocess.run(args, check=True, timeout=60, **kw)

def main():
    source, root = map(pathlib.Path, sys.argv[1:])
    if root.exists():
        raise ValueError("Output must not exist")
    audio = root / "assets" / "narration"
    audio.mkdir(parents=True)
    rows = {}
    ids = set()
    for line in source.read_text(encoding="utf-8").splitlines():
        ident, key, data = line.split("\t")
        raw = base64.b64decode(data, validate=True)
        text = raw.decode("utf-8")
        if ident in ids or not re.fullmatch("[a-zA-Z0-9_:-]+", ident) or not 1 <= len(text) <= 500 or hashlib.sha256(raw).hexdigest() != key:
            raise ValueError("Invalid editorial source")
        ids.add(ident)
        rows.setdefault(key, {"text": text, "ids": []})["ids"].append(ident)
    if len(ids) != 255 or not 200 <= len(rows) <= 255:
        raise ValueError("Incomplete canonical narration catalogue")
    with tempfile.TemporaryDirectory() as tmp:
        wav = pathlib.Path(tmp) / "voice.wav"
        for key, row in sorted(rows.items()):
            raw = row["text"].encode("utf-8")
            run(["espeak-ng", "-v", "pt-br", "-s", "145", "-a", "75", "--stdin", "-w", str(wav)], input=raw)
            dest = audio / (key + ".ogg")
            run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", str(wav), "-map_metadata", "-1",
                 "-ac", "1", "-ar", "22050", "-c:a", "libvorbis", "-q:a", "3", str(dest)])
            info = json.loads(run(["ffprobe", "-v", "error", "-show_format", "-show_streams", "-of", "json", str(dest)], capture_output=True).stdout)
            duration = float(info["format"]["duration"])
            streams = info["streams"]
            if not .1 <= duration <= 90 or len(streams) != 1 or streams[0]["codec_name"] != "vorbis" or streams[0]["channels"] != 1:
                raise ValueError("Invalid voice file")
            run(["ffmpeg", "-nostdin", "-v", "error", "-xerror", "-i", str(dest), "-f", "null", "-"], stdout=subprocess.DEVNULL)
            row["durationSeconds"] = duration
            row["sha256"] = hashlib.sha256(dest.read_bytes()).hexdigest()
            # Machine phonemes are an inspection aid, not an official or human-approved pronunciation.
            row["ipaMachine"] = run(["espeak-ng", "-v", "pt-br", "-q", "--ipa", "--stdin"], input=raw, capture_output=True).stdout.decode("utf-8").strip()
            row["pronunciationReviewed"] = False
    (audio / "inventory.txt").write_text("".join(k+"\n" for k in sorted(rows)))
    (root / "SHA256SUMS").write_text("".join(f"{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.relative_to(root).as_posix()}\n" for p in sorted(audio.iterdir())))
    versions = {name: run(args, capture_output=True).stdout.decode("utf-8", errors="replace").splitlines()[0]
                for name,args in (("espeak-ng",["espeak-ng","--version"]),("ffmpeg",["ffmpeg","-version"]))}
    (root / "narration-provenance.json").write_text(json.dumps({"locale":"pt-BR","source":"compiled original editorial content",
        "engine":versions,"humanReview":False,"uniqueFiles":len(rows),"entries":len(ids),"clips":rows},ensure_ascii=False,indent=2)+"\n")

if __name__ == "__main__":
    main()

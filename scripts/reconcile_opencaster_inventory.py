#!/usr/bin/env python3
"""Reconcile a local pinned media manifest and independently recorded prior evidence.

No downloading, decoding, signing or certification. Normalized report schema 1:
{schema, archive_sha256, manifest_sha256, decoder, decode_log_sha256, files:[
 {member, sha256, decode: PASS|FAIL|NOT_RUN|NOT_MEDIA}]}. The prior report and
archive hashes MUST come from a trusted prior record, not from the report itself.
A hash match establishes identity, not license, decoder truth or Android PASS.
"""
import argparse
from collections import Counter
import csv
import hashlib
import json
import os
from pathlib import Path
import re

PIN = "8aee1a66f0f6a2db85c84e29cb84a2ec5590189f6618a4b06d6017a49bacf0f3"
PREFIX = "zz_spell_assets/957/957/assets/"
MEDIA_SUFFIXES = {"mp3", "mp4", "ogg", "wav", "m4a", "aac", "flac", "webm", "mov", "mkv", "avi"}
HEX = re.compile(r"[0-9a-f]{64}")
MAX_ENTRIES = 4096


def require(condition, message):
    if not condition:
        raise ValueError(message)


def sha(raw):
    return hashlib.sha256(raw).hexdigest()


def valid_hash(value):
    return isinstance(value, str) and HEX.fullmatch(value) is not None


def safe_name(name):
    return isinstance(name, str) and 1 <= len(name) <= 512 and not any(
        c in "\\:" or ord(c) <= 31 or 127 <= ord(c) <= 159 for c in name
    ) and all(0 < len(part) <= 255 and part not in (".", "..") for part in name.split("/"))


def parse_manifest(raw, expected=PIN):
    require(0 < len(raw) <= 1024 * 1024 and sha(raw) == expected, "Manifesto divergente")
    rows, folded = {}, set()
    for line in raw.decode("utf-8", errors="strict").splitlines():
        if not line:
            continue
        digest, separator, member = line.partition("  ")
        require(separator and valid_hash(digest) and safe_name(member) and member.lower() != "sha256sums.txt",
                "Entrada de manifesto inválida")
        require(member.lower() not in folded, "Entrada duplicada")
        folded.add(member.lower())
        rows[member] = digest
        require(len(rows) <= MAX_ENTRIES, "Manifesto excede limite")
    require(rows, "Manifesto vazio")
    return rows


def normalized(value):
    return "".join(c for c in value.lower() if c.isalnum())


def canonical_names(path):
    with Path(path).open(encoding="utf-8-sig", newline="") as source:
        rows = list(csv.DictReader(source, delimiter=";"))
    require(len(rows) == 62, "Catálogo canônico não contém 62 linhas")
    result = {}
    for row in rows:
        ident, name = row["ID"], row["Nome"]
        require(re.fullmatch(r"[a-z0-9_]+", ident) and name and ident not in result, "ID canônico inválido")
        result[ident] = {normalized(ident), normalized(name)}
    return result


def route(member):
    suffix = member.rsplit(".", 1)[-1].lower()
    if suffix not in MEDIA_SUFFIXES:
        return "non_media", ""
    if not member.startswith(PREFIX) or "/" in member[len(PREFIX):] or suffix not in ("mp3", "mp4"):
        return "unrouted_media", ""
    stem = member[len(PREFIX):].lower().rsplit(".", 1)[0]
    sound = re.fullmatch(r"sfx_(.+)_cast_0[1-5]", stem)
    payoff = re.fullmatch(r"(.+)_video_payoff", stem)
    if suffix == "mp3" and sound:
        return "spell_sound", sound[1]
    if suffix == "mp4" and payoff:
        return "spell_video", payoff[1]
    if suffix == "mp4" and stem.startswith("sfx_patronus_"):
        return "patronus", stem.removeprefix("sfx_patronus_")
    if suffix == "mp4" and stem.startswith("spellcasting_mishap_"):
        return "mishap", stem
    exact = {("mp4", "payoff_maxlevel"): "celebration", ("mp4", "tutorial_end_transition"): "duel_intro",
             ("mp3", "sfx_wandawake_long"): "wake", ("mp3", "sfx_wandmovement_generalloop"): "movement"}
    if (suffix, stem) in exact:
        return exact[suffix, stem], stem
    if suffix == "mp3" and stem.startswith("ui_choose_house_"):
        return "house", stem.removeprefix("ui_choose_house_")
    return "supplemental", stem


def summarize(rows, names):
    counts, sound_ids, video_ids = Counter(), set(), set()
    unmatched = 0
    for member in rows:
        kind, subject = route(member)
        counts[kind] += 1
        if kind in ("spell_sound", "spell_video"):
            matches = [ident for ident, keys in names.items() if normalized(subject) in keys]
            if len(matches) != 1:
                unmatched += 1
            elif kind == "spell_sound":
                sound_ids.add(matches[0])
            else:
                video_ids.add(matches[0])
    return {"manifest_files": len(rows), "categories": dict(sorted(counts.items())),
            "routable_media": len(rows) - counts["non_media"] - counts["unrouted_media"],
            "unrouted_media": counts["unrouted_media"], "canonical_sound_ids": len(sound_ids),
            "canonical_video_ids": len(video_ids), "unmapped_spell_media": unmatched}


def reconcile_prior(raw, expected_report, expected_archive, expected_manifest, rows):
    require(valid_hash(expected_report) and valid_hash(expected_archive), "Faltam hashes independentes do registro anterior")
    require(0 < len(raw) <= 8 * 1024 * 1024 and sha(raw) == expected_report, "Relatório anterior divergente")
    report = json.loads(raw)
    require(isinstance(report, dict) and set(report) == {"schema", "archive_sha256", "manifest_sha256", "decoder", "decode_log_sha256", "files"}, "Esquema de relatório desconhecido")
    require(type(report["schema"]) is int and report["schema"] == 1 and report["archive_sha256"] == expected_archive and report["manifest_sha256"] == expected_manifest, "Relatório pertence a outro pacote")
    require(isinstance(report["decoder"], str) and 0 < len(report["decoder"]) <= 256 and valid_hash(report["decode_log_sha256"]), "Identidade do decodificador/log inválida")
    files = report["files"]
    require(isinstance(files, list) and len(files) == len(rows), "Cobertura de relatório incompleta")
    seen, counts = set(), Counter()
    for row in files:
        require(isinstance(row, dict) and set(row) == {"member", "sha256", "decode"}, "Linha de evidência inválida")
        member, digest, status = row["member"], row["sha256"], row["decode"]
        require(isinstance(member, str) and member in rows and member not in seen and digest == rows[member], "Arquivo ausente, duplicado ou divergente")
        seen.add(member)
        allowed = {"NOT_MEDIA"} if route(member)[0] == "non_media" else {"PASS", "FAIL", "NOT_RUN"}
        require(isinstance(status, str) and status in allowed, "Estado de decodificação incompatível")
        counts[status] += 1
    require(seen == set(rows), "Inventário anterior incompleto")
    return {"status": "PRIOR_RECORD_RECONCILED", "reported_decode": dict(sorted(counts.items())),
            "prior_report_sha256": expected_report, "archive_sha256": expected_archive,
            "decode_log_sha256": report["decode_log_sha256"], "material_android_pass": False}


def read_bounded(path, limit):
    with Path(path).open("rb") as source:
        raw = source.read(limit + 1)
    require(len(raw) <= limit, "Insumo excede limite")
    return raw


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--manifest", required=True, type=Path)
    parser.add_argument("--canonical", type=Path, default=Path("matrizes/catalogue62-1/adjudicacao_individual_62.csv"))
    parser.add_argument("--prior-report", type=Path)
    parser.add_argument("--prior-report-sha256")
    parser.add_argument("--archive-sha256")
    args = parser.parse_args()
    require(os.environ.get("GITHUB_ACTIONS") != "true", "Auditoria local autorizada apenas")
    raw = read_bounded(args.manifest, 1024 * 1024)
    rows = parse_manifest(raw)
    summary = {"manifest_sha256": sha(raw), **summarize(rows, canonical_names(args.canonical)),
               "status": "MANIFEST_ONLY", "material_android_pass": False}
    if args.prior_report:
        report = read_bounded(args.prior_report, 8 * 1024 * 1024)
        summary.update(reconcile_prior(report, args.prior_report_sha256, args.archive_sha256, sha(raw), rows))
    else:
        require(not args.prior_report_sha256 and not args.archive_sha256, "Hashes sem relatório anterior")
    print(json.dumps(summary, sort_keys=True, ensure_ascii=False))


if __name__ == "__main__":
    main()

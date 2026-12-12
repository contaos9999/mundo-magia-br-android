"""Check owner-reported playback and review against the fixed private inventory."""
import argparse
import hashlib
import json
import re
from pathlib import Path
from zipfile import ZipFile

ARCHIVE_SHA = "216eb951bb6d94aaf300836eeda9f5a47de82992b9a714d4c3776dba0a28372b"
PRIOR_SHA = "d0ef8e371f5d6ca9aeb41785c885d2b922c4e4d956bacbba6db320a261dfc753"
KEY = r"[0-9a-f]{64}"
HEADER = re.compile(r"MMBR62 retomada seletiva API (\d+); package=br\.com\.mundomagia\.app\.homolog62\.resume")
ROW = re.compile(rf"(NARRACAO_HERDADA|NARRACAO|REVISAO) ({KEY}) (\S+)")
VALUES = {
    "NARRACAO_HERDADA": {"OK_REPORTADO"},
    "NARRACAO": {"OK", "OK_SALVO_LOCAL"},
    "REVISAO": {"OK", "REVISAR"},
}


def digest(path):
    with path.open("rb") as source:
        return hashlib.file_digest(source, "sha256").hexdigest()


def load_inventory(archive, inherited):
    if digest(archive) != ARCHIVE_SHA or digest(inherited) != PRIOR_SHA:
        raise ValueError("Arquivo narrativo ou lista herdada diferente da evidência fixada")
    with ZipFile(archive) as bundle:
        if bundle.testzip() is not None:
            raise ValueError("CRC inválido da narração")
        keys = bundle.read("assets/narration/inventory.txt").decode("ascii").splitlines()
        clips = json.loads(bundle.read("narration-provenance.json"))["clips"]
    prior = inherited.read_text(encoding="ascii").splitlines()
    editorial = {key for key, clip in clips.items() if clip.get("origin", "").startswith("Piper")}
    if (len(keys) != 275 or len(set(keys)) != 275 or set(keys) != clips.keys()
            or not all(re.fullmatch(KEY, key) for key in keys)
            or len(prior) != 47 or len(set(prior)) != 47 or len(editorial) != 86
            or not set(prior) <= set(keys) - editorial):
        raise ValueError("Escopo do inventário ou dos resultados herdados inválido")
    return set(keys), set(prior), editorial


def adjudicate(report, inventory, prior, editorial):
    lines = report.strip().splitlines()
    header = HEADER.fullmatch(lines[0].strip()) if lines else None
    if not header:
        raise ValueError("Cabeçalho do APK de retomada ausente")
    entries = {kind: {} for kind in VALUES}
    for line in lines[1:]:
        line = line.strip()
        row = ROW.fullmatch(line)
        if not row:
            if line.startswith(("NARRACAO ", "NARRACAO_HERDADA ", "REVISAO ")):
                raise ValueError("Linha de evidência inválida")
            continue
        kind, key, result = row.groups()
        if key in entries[kind] or result not in VALUES[kind]:
            raise ValueError("Resultado duplicado ou inválido para a chave " + key)
        entries[kind][key] = result
    inherited = entries["NARRACAO_HERDADA"].keys()
    completed = entries["NARRACAO"].keys()
    reviews = entries["REVISAO"]
    if inherited != prior or not completed <= inventory - prior or not reviews.keys() <= completed & editorial:
        raise ValueError("Chave fora do escopo, evidência herdada incompleta ou revisão sem reprodução")
    if any(line.startswith("NARRACOES_DIGITAIS_CONSOLIDADAS=") for line in lines) and len(completed) != len(inventory - prior):
        raise ValueError("Totais declarados incompatíveis com a evidência individual")
    missing = inventory - prior - completed
    correction = {key for key, verdict in reviews.items() if verdict == "REVISAR"}
    return {
        "api": int(header[1]),
        "scope": "owner_reported_private_playback_and_editorial_review",
        "reported_inherited_count": len(prior),
        "reported_resumed_count": len(completed),
        "missing_playback_keys": sorted(missing),
        "missing_review_keys": sorted(editorial - reviews.keys()),
        "review_correction_keys": sorted(correction),
        "playback_complete": not missing,
        "editorial_review_complete_and_accepted": not (editorial - reviews.keys() or correction),
        "execution_binary_independently_attested": False,
        "certified": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--archive", type=Path, required=True)
    parser.add_argument("--inherited", type=Path, required=True)
    parser.add_argument("--report", type=Path, required=True)
    args = parser.parse_args()
    result = adjudicate(args.report.read_text(encoding="utf-8-sig"), *load_inventory(args.archive, args.inherited))
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()

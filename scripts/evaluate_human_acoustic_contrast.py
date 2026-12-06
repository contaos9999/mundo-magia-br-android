#!/usr/bin/env python3
"""Evaluate licensed human PCM against the preserved acoustic rules without recalibration."""
import argparse
import json
import tempfile
import wave
from collections import Counter
from pathlib import Path
from zipfile import ZipFile

from evaluate_embedded_voice import checked_file, digest, load_cases
from evaluate_phonetic_voice import (
    CADU_SHA, JEFF_SHA, MODEL_SHA, PILOT_SHA, VOCAB_SHA,
    adjudicate, ctc_templates, decode, offline, scores_for, synthesize,
)

BASELINE_SHA256 = "7386d4c33718bc2b54cc8e87bbb7d2ebb69685fa04623111225918fbc39e71c3"
ROLES = {"negative", "lexical_control", "cross_language_control", "positive"}


def baseline(path):
    if digest(path) != BASELINE_SHA256:
        raise ValueError("Acoustic baseline archive has changed")
    with ZipFile(path) as archive:
        initial, augmented = (json.loads(archive.read(name).splitlines()[-1])
                              for name in ("run-receipt.jsonl", "augmented-receipt.jsonl"))
        per_command = json.loads(archive.read("per-command-receipt.json"))
    return initial, augmented, per_command


def clip_cases(manifest):
    rows = json.loads(manifest.read_text(encoding="utf-8"))["cases"]
    seen = set()
    for row in rows:
        identifier = row["id"]
        if (not row["license"] or not row["source"] or identifier in seen or row["role"] not in ROLES
                or (row["role"] == "negative") != (row["expected"] is None)):
            raise ValueError(f"Missing or inconsistent clip provenance: {identifier}")
        if row["role"] == "positive" and row["locale"].lower().split("-")[:2] != ["pt", "br"]:
            raise ValueError(f"Positive command lacks a documented pt-BR recording: {identifier}")
        seen.add(identifier)
        path = checked_file(manifest.parent, row["wav"], row["wav_sha256"])
        with wave.open(str(path), "rb") as wav:
            if (wav.getframerate(), wav.getsampwidth(), wav.getnchannels(), wav.getcomptype()) != (16000, 2, 1, "NONE"):
                raise ValueError(f"Invalid WAV format: {identifier}")
            frames = wav.getnframes()
            if not 0 < frames <= 160000 or len(wav.readframes(frames)) != 2 * frames:
                raise ValueError(f"Invalid WAV length: {identifier}")
        yield row, path


def rebuild_templates(lab, augmented, session, blank, cadu, jeff):
    from piper import PiperVoice

    pilot = lab / "pilot/manifest.json"
    if digest(pilot) != PILOT_SHA:
        raise ValueError("Canonical pilot manifest has changed")
    vocabulary, clips = load_cases(pilot)
    transcriptions = {r["wav"]: r["transcription"] for r in json.loads(pilot.read_text())["cases"]}
    expected = {(r["name"], r["source"]): (r["sha256"], r["phones"]) for r in augmented["templates"]}
    variants = {name: {} for name in vocabulary}
    voices = [("Piper Cadu", PiperVoice.load(cadu)), ("Piper Jeff", PiperVoice.load(jeff))]
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        for path, name, category in clips:
            if name is None or path.name.startswith(("fast-", "quiet-")):
                continue
            candidates = [("eSpeak canonical pilot", path)]
            for index, (speaker, voice) in enumerate(voices):
                fixture = synthesize(voice, work, f"template-{index}", transcriptions[path.name], 1.0, category)
                candidates.append((speaker, fixture))
            for source, fixture in candidates:
                pcm_sha256 = digest(fixture)
                required = expected.pop((name, source))
                if pcm_sha256 != required[0]:
                    raise ValueError(f"Template PCM hash changed for {name} ({source})")
                phones, _ = decode(session, fixture, blank)
                if len(phones) != required[1]:
                    raise ValueError(f"Template token length changed for {name} ({source})")
                variants[name][source] = phones
    if expected or any(not any(sources.values()) for sources in variants.values()):
        raise ValueError("Some original templates were not recovered")
    return variants


def compare_clip(sequence, logits, blank, banks, initial, per_command):
    base, expanded = [scores_for(sequence, logits, templates, lattice, blank) for templates, lattice in banks]
    scores = {}
    for method, ranking in expanded.items():
        best = ranking[0][1] if ranking else None
        limits = per_command["methods"][method]["gates"].get(best, (-1., 0.))
        scores[method] = {
            "initial_best": base[method][:2],
            "initial_match": adjudicate(base[method], *initial["thresholds"][method]),
            "expanded_best": ranking[:2],
            "per_command_match": adjudicate(ranking, *limits),
        }
    return scores


def counts(cases):
    report = {}
    for role in sorted({case["role"] for case in cases}):
        selected = [case for case in cases if case["role"] == role]
        results = {"total": len(selected), "locales": dict(Counter(case["locale"] for case in selected))}
        for method in ("ctc", "edit"):
            for rule in ("initial_match", "per_command_match"):
                got = [c["result"][method][rule] for c in selected]
                results[f"{method}_{rule}"] = {
                    "accepted": sum(value is not None for value in got),
                    "correct": sum(value is not None and value == case["expected"]
                                   for value, case in zip(got, selected)),
                }
        report[role] = results
    return report


def main():
    import onnxruntime as ort

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--lab", type=Path, required=True)
    parser.add_argument("--baseline", type=Path, required=True)
    parser.add_argument("--manifest", type=Path, required=True)
    args = parser.parse_args()
    initial, augmented, per_command = baseline(args.baseline)
    clips = list(clip_cases(args.manifest))
    if not clips:
        raise ValueError("The human contrast manifest is empty")
    model = args.lab / "phonetic/model/model_int8.onnx"
    vocab_path = args.lab / "phonetic/model/vocab.json"
    cadu = args.lab / "piper/pt_BR-cadu-medium.onnx"
    jeff = args.lab / "phonetic/jeff/pt_BR-jeff-medium.onnx"
    for path, expected in ((model, MODEL_SHA), (vocab_path, VOCAB_SHA), (cadu, CADU_SHA), (jeff, JEFF_SHA)):
        if digest(path) != expected:
            raise ValueError(f"Acoustic dependency hash changed: {path.name}")
    for path in (cadu, jeff):
        if digest(Path(str(path) + ".json")) != augmented["piper_configs"][path.name]:
            raise ValueError(f"Voice configuration hash changed: {path.name}")
    vocab = json.loads(vocab_path.read_text())
    symbols = {index: token for token, index in vocab.items()}
    blank = vocab["<pad>"]
    offline()
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = 2
    opts.inter_op_num_threads = 1
    session = ort.InferenceSession(str(model), opts, providers=["CPUExecutionProvider"])
    templates = rebuild_templates(args.lab, augmented, session, blank, cadu, jeff)
    if any(row["expected"] is not None and row["expected"] not in templates for row, _ in clips):
        raise ValueError("An expected command is absent from the frozen vocabulary")
    banks = []
    for skip_jeff in (True, False):
        bank = {name: {phones for source, phones in variants.items()
                       if phones and (not skip_jeff or source != "Piper Jeff")}
                for name, variants in templates.items()}
        banks.append((bank, ctc_templates(bank, blank)))
    measured = []
    for row, path in clips:
        sequence, logits = decode(session, path, blank)
        phones = [symbols[index] for index in sequence]
        measured.append({**row, "phones": phones, "has_k": any(p.startswith("k") for p in phones),
                         "result": compare_clip(sequence, logits, blank, banks, initial, per_command)})
    print(json.dumps({
        "model_sha256": MODEL_SHA, "vocab_sha256": VOCAB_SHA, "baseline_sha256": BASELINE_SHA256,
        "manifest_sha256": digest(args.manifest), "ort_version": ort.__version__,
        "synthetic_templates_verified": sum(map(len, templates.values())),
        "offline_control": "seccomp TSYNC socket/connect/send denial",
        "scope": "external human contrast, frozen decisions, no Android certification",
        "summary": counts(measured), "cases": measured,
    }, ensure_ascii=False, indent=2, sort_keys=True))


if __name__ == "__main__":
    main()

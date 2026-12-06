#!/usr/bin/env python3
"""Screen low-resource spectral templates with a held-out PT-BR voice."""
import argparse
import json
import resource
import tempfile
from pathlib import Path
from time import perf_counter

import numpy as np

from evaluate_embedded_voice import digest, load_cases
from evaluate_phonetic_voice import (
    CADU_SHA, DEV_NEGATIVES, EVAL_NEGATIVES, FABER_SHA, JEFF_SHA, PILOT_SHA,
    input_specs, offline, outcome, pcm, select, synthesize,
)


PILOT_NAMES = {
    "lumos", "nox", "protego", "reparo", "expelliarmus", "wingardium leviosa",
    "brilho dourado", "nebuliria", "vortice sereno", "guardaluz",
}
FRAMES = 32
WINDOW = 400
HOP = 160
MEL_BANDS = 32


def filter_bank():
    hertz = np.arange(257) * (16000 / 512)
    mel = lambda f: 2595 * np.log10(1 + f / 700)
    anchors = 700 * (10 ** (np.linspace(mel(120), mel(7600), MEL_BANDS + 2) / 2595) - 1)
    left, center, right = (x[None, :] for x in (anchors[:-2], anchors[1:-1], anchors[2:]))
    bank = np.maximum(0, np.minimum((hertz[:, None] - left) / (center - left),
                                    (right - hertz[:, None]) / (right - center)))
    dct = np.cos(np.pi * (np.arange(MEL_BANDS)[:, None] + .5)
                 * np.arange(1, 13)[None, :] / MEL_BANDS) * np.sqrt(2 / MEL_BANDS)
    return bank.astype(np.float32), dct.astype(np.float32)


def coefficients(values, bank, dct):
    if len(values) < 3200:
        return None
    raw = np.lib.stride_tricks.sliding_window_view(values, WINDOW)[::HOP]
    energy = np.sqrt(np.square(raw).mean(axis=1))
    if energy.max() < 30:
        return None
    live = np.flatnonzero(energy >= max(25, .10 * energy.max()))
    first, last = max(0, live[0] - 2), min(len(raw), live[-1] + 3)
    if last - first < 7:
        return None
    emphasized = values[1:] - .97 * values[:-1]
    windows = np.lib.stride_tricks.sliding_window_view(np.r_[values[0], emphasized], WINDOW)[::HOP]
    magnitude = (np.abs(np.fft.rfft(windows[first:last] * np.hanning(WINDOW), 512)) ** 2).astype(np.float32)
    cepstra = np.log(np.maximum(magnitude @ bank, 1.0)) @ dct
    cepstra = (cepstra - cepstra.mean(axis=0)) / np.maximum(cepstra.std(axis=0), 1)
    coordinates = np.linspace(0, len(cepstra) - 1, FRAMES)
    result = np.column_stack([np.interp(coordinates, np.arange(len(cepstra)), column)
                              for column in cepstra.T]).astype(np.float32)
    return np.column_stack((result, np.gradient(result, axis=0) * .5))


def compare(query, template_vectors, names):
    if query is None:
        return []
    template_mass = (template_vectors**2).sum(axis=2)[:, :, None]
    query_mass = (query**2).sum(axis=1)[None, None, :]
    squared = np.maximum(0, (template_mass + query_mass - 2 * (template_vectors @ query.T)) / query.shape[1])
    accumulated = np.full((len(names), FRAMES + 1, FRAMES + 1), np.inf, dtype=np.float32)
    accumulated[:, 0, 0] = 0
    band = 5
    for diagonal in range(2, 2 * FRAMES + 1):
        i = np.arange(max(1, diagonal - FRAMES), min(FRAMES, diagonal - 1) + 1)
        j = diagonal - i
        keep = abs(i-j) <= band
        i, j = i[keep], j[keep]
        accumulated[:, i, j] = np.minimum(
            accumulated[:, i-1, j-1], np.minimum(accumulated[:, i, j-1], accumulated[:, i-1, j])
        ) + squared[:, i-1, j-1]
    scores = {}
    for name, value in zip(names, accumulated[:, FRAMES, FRAMES] / FRAMES):
        scores[name] = min(scores.get(name, float("inf")), float(value))
    return sorted((score, name) for name, score in scores.items())


def rank(specs, work, voice, speaker, bank, dct, vectors, names):
    rows = []
    for identifier, expected, category, text, existing, speed in specs:
        path = existing or synthesize(voice, work, identifier, text, speed, category)
        started = perf_counter()
        scores = compare(coefficients(pcm(path), bank, dct), vectors, names)
        rows.append({"id": identifier, "expected": expected, "category": category, "text": text,
                     "source": "Google FLEURS" if category == "leitura_ptbr" else speaker,
                     "wav_sha256": digest(path), "acoustic_ms": round((perf_counter() - started)*1000, 3),
                     "rankings": {"dtw": scores}})
    return rows


def main():
    from piper import PiperVoice

    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--lab", type=Path, required=True)
    args = parser.parse_args()
    lab = args.lab
    manifest = lab / "pilot/manifest.json"
    cadu = lab / "piper/pt_BR-cadu-medium.onnx"
    jeff = lab / "phonetic/jeff/pt_BR-jeff-medium.onnx"
    faber = lab / "phonetic/faber/pt_BR-faber-medium.onnx"
    for path, expected in ((manifest, PILOT_SHA), (cadu, CADU_SHA), (jeff, JEFF_SHA), (faber, FABER_SHA)):
        if digest(path) != expected:
            raise ValueError(f"Hash mismatch: {path.name}")
    _, original = load_cases(manifest)
    transcriptions = {row["wav"]: row["transcription"] for row in json.loads(manifest.read_text())["cases"]}
    bank, dct = filter_bank()
    offline()
    started = perf_counter()
    development = [("Piper Cadu", PiperVoice.load(cadu)), ("Piper Jeff", PiperVoice.load(jeff))]
    with tempfile.TemporaryDirectory() as folder:
        work = Path(folder)
        entries = {}
        names, vectors, template_receipt = [], [], []
        for path, name, category in original:
            if name not in PILOT_NAMES or path.name.startswith(("fast-", "quiet-")):
                continue
            entries[name] = transcriptions[path.name]
            templates = [("eSpeak canonical pilot", path)]
            for i, (speaker, voice) in enumerate(development):
                templates.append((speaker, synthesize(voice, work, f"enroll-{len(entries)}-{i}",
                                                      entries[name], 1, category)))
            for source, fixture in templates:
                feature = coefficients(pcm(fixture), bank, dct)
                if feature is None:
                    raise ValueError(f"Template unavailable: {fixture.name}")
                names.append(name)
                vectors.append(feature)
                template_receipt.append({"name": name, "source": source, "wav_sha256": digest(fixture)})
        if set(entries) != PILOT_NAMES:
            raise ValueError("Incomplete spectral pilot vocabulary")
        vectors = np.array(vectors)
        development_specs = input_specs(entries, DEV_NEGATIVES, .9)
        calibration = [row for speaker, voice in development
                       for row in rank(development_specs, work, voice, speaker, bank, dct, vectors, names)]
        gate = select(calibration, "dtw")
        evaluation_specs = input_specs(entries, EVAL_NEGATIVES, 1.1)
        evaluation_specs.extend((path.stem, None, "leitura_ptbr", transcriptions[path.name], path, None)
                                for path, _, category in original if category == "conversation")
        evaluation = rank(evaluation_specs, work, PiperVoice.load(faber), "Piper Faber", bank, dct, vectors, names)
    print(json.dumps({
        "scope": "ten-command host screening, no learned recognizer; never Android certification",
        "offline_control": "seccomp socket/connect/send denial",
        "evaluation_voice": "Piper Faber", "template_receipt": template_receipt,
        "piper_assets": {p.name: {"model_sha256": digest(p), "config_sha256": digest(Path(str(p)+".json"))}
                         for p in (cadu, jeff, faber)},
        "duration_s": round(perf_counter() - started, 2),
        "peak_rss_kib": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
        "fixed_gate": gate, "calibration": outcome(calibration, "dtw", *gate),
        "evaluation": outcome(evaluation, "dtw", *gate),
    }, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()

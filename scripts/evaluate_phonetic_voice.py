#!/usr/bin/env python3
"""Host screening of an extensible phonetic vocabulary using locally decoded PCM."""
import argparse
import ctypes
import errno
import json
import resource
import socket
import subprocess
import tempfile
import wave
from collections import Counter
from importlib.metadata import version
from pathlib import Path
from time import perf_counter

import numpy as np

from evaluate_embedded_voice import digest, load_cases

MODEL_SHA = "ccc9099a2609c587bc0f37530bd4c3e090b8cdcdae51c9a8b0ea9cab0510609c"
CADU_SHA = "d5a662e3f606d5a49dd29ba9ce90c304ae45dd9543f8b0c773bcb0de282499de"
FABER_SHA = "75e913eb463db0b6ac7ddf68d3e4c9ac19ace36dc3b710a81039b448352b8ffc"
VOCAB_SHA = "d732ab2456c0c017930001dc9af0b41b3b93d25b2eb9740bf9d925508d7d87d0"
JEFF_SHA = "82ddcdb01a0342f078bd89ce2815eda27185818d15e15f06fb9a72ac3bce94e1"
PILOT_SHA = "c6a5fb8c710fe1a8f86c81694841463f37d0ef72e7f26bd44dc7b84959ef9705"

DEV_NEGATIVES = {
    "cotidiano": ["Trouxe o copo para a mesa.", "Passei pela escada agora.", "O brilho do sol mudou.", "Fale de novo mais tarde."],
    "confundivel": ["Nós", "Luz", "Proteção", "Expulse", "Vórtice pequeno", "Brinco dourado"],
    "parcial": ["Expelli", "Wingardium", "Dourado", "Boreal"],
    "repetido": ["Nox Nox", "Lumos Lumos", "Lumos Nox"],
    "narracao": ["Para testar o feitiço Nox, diga o nome uma vez.", "Agora pratique Protego e trace a guia."],
    "tv": ["O novo episódio começa às nove.", "Na tela aparece um brilho dourado."],
}
EVAL_NEGATIVES = {
    "cotidiano": ["Feche a cortina, por favor.", "Procurei o meu livro no quarto.", "Nós fizemos o reparo na janela.", "O vento agitou a varanda."],
    "confundivel": ["Fluxo", "Noz", "Protegido", "Lua nova", "Pétala da rosa", "Escudo dourado"],
    "parcial": ["Expélia", "Leviosa", "Sere", "Protê"],
    "repetido": ["Protego Protego", "Reparo Reparo", "Nox Lumos"],
    "narracao": ["Aprenda agora o feitiço Lumos e pratique traçando a guia.", "O feitiço Reparo faz parte do treino combinado."],
    "tv": ["Estamos ao vivo com o placar da rodada.", "Na série, eles disseram Nox antes de sair."],
}

def offline():
    library = ctypes.CDLL("libseccomp.so.2")
    library.seccomp_init.argtypes = [ctypes.c_uint32]
    library.seccomp_init.restype = ctypes.c_void_p
    library.seccomp_syscall_resolve_name.argtypes = [ctypes.c_char_p]
    library.seccomp_rule_add.argtypes = [ctypes.c_void_p, ctypes.c_uint32, ctypes.c_int, ctypes.c_uint]
    library.seccomp_attr_set.argtypes = [ctypes.c_void_p, ctypes.c_uint, ctypes.c_uint32]
    library.seccomp_load.argtypes = [ctypes.c_void_p]
    library.seccomp_release.argtypes = [ctypes.c_void_p]
    policy = library.seccomp_init(0x7fff0000)
    if not policy:
        raise RuntimeError("Cannot initialize seccomp")
    try:
        if library.seccomp_attr_set(policy, 4, 1):
            raise RuntimeError("Cannot synchronize the offline policy with all threads")
        for name in (b"socket", b"connect", b"sendto", b"sendmsg", b"sendmmsg"):
            identifier = library.seccomp_syscall_resolve_name(name)
            if identifier < 0 or library.seccomp_rule_add(policy, 0x50000 | errno.EPERM, identifier, 0):
                raise RuntimeError(f"Cannot restrict {name}")
        if library.seccomp_load(policy):
            raise RuntimeError("Cannot activate offline policy")
    finally:
        library.seccomp_release(policy)
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM):
            raise RuntimeError("Offline control created a socket")
    except OSError as error:
        if error.errno != errno.EPERM:
            raise


def pcm(path):
    with wave.open(str(path), "rb") as wav:
        if (wav.getframerate(), wav.getnchannels(), wav.getsampwidth()) != (16000, 1, 2):
            raise ValueError(f"Wrong WAV format: {path.name}")
        return np.frombuffer(wav.readframes(wav.getnframes()), dtype="<i2").astype(np.float32)


def decode(session, path, blank):
    values = pcm(path)
    # Silence is rejected before standardized amplitude could magnify numerical noise.
    if len(values) < 3200 or np.sqrt(np.mean(np.square(values))) < 16:
        return (), None
    values -= values.mean()
    values /= max(values.std(), 1e-5)
    logits = session.run(["logits"], {"input_values": values[None, :]})[0][0]
    best = logits.argmax(axis=1)
    collapsed = tuple(int(value) for index, value in enumerate(best)
                      if value != blank and (index == 0 or value != best[index-1]))
    return collapsed, logits


def synthesize(voice, work, filename, text, speed, category):
    from piper import SynthesisConfig

    source = work / "source.wav"
    result = work / f"{filename}.wav"
    with wave.open(str(source), "wb") as wav:
        voice.synthesize_wav(text, wav, syn_config=SynthesisConfig(
            length_scale=speed, noise_scale=0, noise_w_scale=0, normalize_audio=False))
    filters = ["-af", "highpass=f=300,lowpass=f=3100,acompressor"] if category == "tv" else []
    subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-y", "-i", str(source), *filters,
                    "-map_metadata", "-1", "-ar", "16000", "-ac", "1", "-c:a", "pcm_s16le", str(result)],
                   check=True, timeout=15)
    return result


def edit(left, right):
    row = list(range(len(right) + 1))
    for i, first in enumerate(left, 1):
        other = [i]
        for j, second in enumerate(right, 1):
            other.append(min(row[j] + 1, other[-1] + 1, row[j-1] + (first != second)))
        row = other
    return row[-1] / max(len(left), len(right), 1)


def ctc_templates(templates, blank):
    entries = [(label, variant) for label, values in templates.items() for variant in sorted(values) if variant]
    width = max(2*len(value)+1 for _, value in entries)
    phones = np.full((len(entries), width), blank, dtype=np.intp)
    valid = np.zeros_like(phones, dtype=bool)
    stops = []
    for i, (_, value) in enumerate(entries):
        end = 2*len(value)
        phones[i, 1:end:2] = value
        valid[i, :end+1] = True
        stops.append(end)
    can_skip = np.zeros_like(phones, dtype=bool)
    can_skip[:, 2:] = (phones[:, 2:] != blank) & (phones[:, 2:] != phones[:, :-2])
    return [label for label, _ in entries], phones, valid, can_skip, np.array(stops)


def ctc_distances(logits, labels, phones, valid, can_skip, stops, blank):
    if logits is None:
        return []
    normalized = logits - logits.max(axis=1, keepdims=True)
    path = np.full(phones.shape, -np.inf, dtype=np.float32)
    path[:, 0] = 0
    for frame in normalized:
        step = np.pad(path[:, :-1], ((0, 0), (1, 0)), constant_values=-np.inf)
        skip = np.pad(path[:, :-2], ((0, 0), (2, 0)), constant_values=-np.inf)
        path = np.maximum(np.maximum(path, step), np.where(can_skip, skip, -np.inf)) + frame[phones]
        path[~valid] = -np.inf
    rows = np.arange(len(labels))
    best = np.maximum(path[rows, stops], path[rows, stops-1])
    costs = {}
    speech_frames = max(1, int(np.count_nonzero(logits.argmax(axis=1) != blank)))
    for label, value in zip(labels, best):
        cost = -float(value) / speech_frames
        if np.isfinite(cost):
            costs[label] = min(costs.get(label, float("inf")), cost)
    return sorted((score, label) for label, score in costs.items())


def scores_for(phone_seq, logits, templates, lattice, blank):
    if not phone_seq:
        return {"edit": [], "ctc": []}
    return {
        "edit": sorted((min(edit(phone_seq, variant) for variant in values), label)
                       for label, values in templates.items()),
        "ctc": ctc_distances(logits, *lattice, blank),
    }


def adjudicate(scores, maximum, margin):
    if not scores or scores[0][0] > maximum:
        return None
    if len(scores) > 1 and (scores[1][0] == scores[0][0] or scores[1][0] - scores[0][0] < margin):
        return None
    return scores[0][1]


def outcome(rows, method, maximum, margin, command_gates=None):
    positive = Counter()
    correct = Counter()
    wrong_spell = 0
    negatives = Counter()
    false_accepts = Counter()
    results = []
    for row in rows:
        ranking = row["rankings"][method]
        limits = (maximum, margin)
        if command_gates is not None and ranking:
            limits = command_gates.get(ranking[0][1], (-1., 0.))
        got = adjudicate(ranking, *limits)
        expected = row["expected"]
        if expected is not None:
            positive[expected] += 1
            correct[expected] += got == expected
            wrong_spell += got is not None and got != expected
        else:
            negatives[row["category"]] += 1
            false_accepts[row["category"]] += got is not None
        results.append({**{key: value for key, value in row.items() if key != "rankings"},
                        "matched": got, "top_candidates": ranking[:2]})
    macro = np.mean([correct[label] / count for label, count in positive.items()])
    return {
        "macro_recall": float(macro), "positive_count": sum(positive.values()),
        "correct_count": sum(correct.values()), "wrong_spell": wrong_spell,
        "per_command": {label: {"correct": correct[label], "total": n} for label, n in positive.items()},
        "negatives": sum(negatives.values()), "false_accepts": sum(false_accepts.values()),
        "negative_categories": {name: {"total": n, "hits": false_accepts[name]} for name, n in negatives.items()},
        "cases": results,
    }


def select(rows, method):
    limits = np.linspace(0.0, 0.65, 27) if method == "edit" else np.linspace(0.0, 2.0, 41)
    margins = (0.0, 0.025, 0.05, 0.075, 0.10, 0.15, 0.20)
    best = None
    for limit in limits:
        for margin in margins:
            result = outcome(rows, method, float(limit), margin)
            if result["false_accepts"] or result["wrong_spell"]:
                continue
            candidate = (result["macro_recall"], -float(limit), margin)
            if best is None or candidate > best:
                best = candidate
    if best is None:
        return -1.0, 0.0
    return -best[1], best[2]


def select_by_command(rows, method):
    """An unsafe threshold for one command must not unlock it or disable unrelated commands."""
    labels = {row["expected"] for row in rows if row["expected"] is not None}
    gates = {}
    for label in sorted(labels):
        candidates = [
            row for row in rows if row["rankings"][method] and row["rankings"][method][0][1] == label
        ]
        gates[label] = (select(candidates, method)
                        if any(row["expected"] == label for row in candidates) else (-1., 0.))
    return gates


def read_scores(receipt_path):
    """Regrade the existing acoustic scores without opening the model or replaying PCM."""
    receipt = json.loads(receipt_path.read_text().splitlines()[-1])
    results = {"scope": "scoring only; original PCM evidence retained",
               "input_receipt_sha256": digest(receipt_path), "methods": {}}
    for method, partitions in receipt["methods"].items():
        rows = {}
        for key in ("calibration", "evaluation"):
            rows[key] = [{**case, "rankings": {method: case["top_candidates"]}}
                         for case in partitions[key]["cases"]]
        gates = select_by_command(rows["calibration"], method)
        results["methods"][method] = {
            "gates": gates,
            "disabled_commands": [name for name, (maximum, _) in gates.items() if maximum < 0],
            **{key: outcome(value, method, -1., 0., gates) for key, value in rows.items()},
        }
    print(json.dumps(results, ensure_ascii=False, sort_keys=True))


def score_rows(specs, session, work, voice, templates, lattice, blank, speaker):
    rows = []
    for identifier, expected, category, text, path, speed in specs:
        if path is None:
            path = synthesize(voice, work, identifier, text, speed, category)
        started = perf_counter()
        phones, logits = decode(session, path, blank)
        inferred = perf_counter()
        rankings = scores_for(phones, logits, templates, lattice, blank)
        ended = perf_counter()
        rows.append({
            "id": identifier, "expected": expected, "category": category, "text": text,
            "source": {"leitura_ptbr": "FLEURS test", "silencio": "canonical pilot",
                       "ruido": "deterministic synthetic noise"}.get(category, speaker),
            "speed": speed, "wav_sha256": digest(path), "phones": len(phones),
            "inference_ms": round((inferred-started)*1000, 2),
            "acoustic_ms": round((ended-started)*1000, 2), "rankings": rankings,
        })
    return rows


def input_specs(expected_text, negatives, speed):
    specs = [(f"spell-{index:02d}", label, "positive", text, None, speed + (index % 3-1) * .10)
             for index, (label, text) in enumerate(sorted(expected_text.items()))]
    specs.extend((f"{category}-{index:02d}", None, category, text, None, speed)
                 for category, texts in negatives.items() for index, text in enumerate(texts))
    return specs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--lab", type=Path)
    mode.add_argument("--score-receipt", type=Path)
    parser.add_argument("--augment-pronunciations", action="store_true",
                        help="Add Jeff templates and reserve Faber for evaluation")
    args = parser.parse_args()
    if args.score_receipt is not None:
        if args.augment_pronunciations:
            parser.error("--augment-pronunciations requires --lab")
        read_scores(args.score_receipt)
        return
    import onnxruntime as ort
    from piper import PiperVoice

    root = args.lab
    manifest = root / "pilot/manifest.json"
    audio_model = root / "phonetic/model/model_int8.onnx"
    vocab_path = root / "phonetic/model/vocab.json"
    cadu = root / "piper/pt_BR-cadu-medium.onnx"
    jeff = root / "phonetic/jeff/pt_BR-jeff-medium.onnx"
    faber = root / "phonetic/faber/pt_BR-faber-medium.onnx"
    inputs = [(manifest, PILOT_SHA), (audio_model, MODEL_SHA), (vocab_path, VOCAB_SHA),
              (cadu, CADU_SHA), (jeff, JEFF_SHA)]
    if args.augment_pronunciations:
        inputs.append((faber, FABER_SHA))
    for file, sha in inputs:
        if digest(file) != sha:
            raise ValueError(f"Hash mismatch: {file.name}")
    vocabulary, pilot = load_cases(manifest)
    metadata = {row["wav"]: row["transcription"] for row in json.loads(manifest.read_text())["cases"]}
    blank = json.loads(vocab_path.read_text())["<pad>"]
    offline()
    options = ort.SessionOptions()
    options.intra_op_num_threads = 2
    options.inter_op_num_threads = 1
    session = ort.InferenceSession(str(audio_model), options, providers=["CPUExecutionProvider"])
    development_voices = [("Piper Cadu", PiperVoice.load(cadu))]
    evaluation_model, evaluation_name = jeff, "Piper Jeff"
    if args.augment_pronunciations:
        development_voices.append(("Piper Jeff", PiperVoice.load(jeff)))
        evaluation_model, evaluation_name = faber, "Piper Faber"
    expected_text = {}
    templates = {label: set() for label in vocabulary}
    template_receipt = []
    started = perf_counter()
    with tempfile.TemporaryDirectory() as temporary:
        work = Path(temporary)
        for path, label, category in pilot:
            if category != "positive" or path.name.startswith(("fast-", "quiet-")):
                continue
            phones, _ = decode(session, path, blank)
            if not phones:
                raise ValueError(f"Empty prompt template: {path.name}")
            templates[label].add(phones)
            expected_text[label] = metadata[path.name]
            template_receipt.append({"name": label, "source": "eSpeak canonical pilot",
                                     "sha256": digest(path), "phones": len(phones)})
            for speaker, voice in development_voices:
                prompt = synthesize(voice, work, f"template-{len(expected_text)}", expected_text[label],
                                    1.0, category)
                phones, _ = decode(session, prompt, blank)
                if phones:
                    templates[label].add(phones)
                template_receipt.append({"name": label, "source": speaker,
                                         "sha256": digest(prompt), "phones": len(phones)})
        if set(expected_text) != vocabulary or any(not v for v in templates.values()):
            raise ValueError("Incomplete template coverage")
        lattice = ctc_templates(templates, blank)
        calibration = []
        for speaker, voice in development_voices:
            calibration.extend(score_rows(input_specs(expected_text, DEV_NEGATIVES, 0.90),
                                          session, work, voice, templates, lattice, blank, speaker))
        thresholds = {name: select(calibration, name) for name in ("edit", "ctc")}
        print(json.dumps({"thresholds_calibrated_before_evaluation": thresholds}, sort_keys=True), flush=True)
        eval_voice = PiperVoice.load(evaluation_model)
        evaluate = input_specs(expected_text, EVAL_NEGATIVES, 1.10)
        evaluate.extend((path.stem, None, "leitura_ptbr", metadata[path.name], path, None)
                        for path, _, category in pilot if category == "conversation")
        evaluate.extend((path.stem, None, "silencio", None, path, None)
                        for path, _, category in pilot if category == "silence")
        rng = np.random.default_rng(7031)
        noise = work / "ruido-ventilacao.wav"
        waveform = np.convolve(rng.normal(0, 650, 32000), np.ones(20)/20, mode="same")
        with wave.open(str(noise), "wb") as wav:
            wav.setparams((1, 2, 16000, 0, "NONE", "not compressed"))
            wav.writeframes(waveform.astype("<i2").tobytes())
        evaluate.append((noise.stem, None, "ruido", None, noise, None))
        evaluation = score_rows(evaluate, session, work, eval_voice, templates, lattice, blank, evaluation_name)
    receipt = {"scope": "host screening; never Android certification", "model_sha256": MODEL_SHA,
               "vocab_sha256": digest(vocab_path), "canonical_pilot_sha256": PILOT_SHA,
               "piper_cadu_sha256": CADU_SHA, "piper_jeff_sha256": JEFF_SHA,
               "development_voices": [speaker for speaker, _ in development_voices],
               "evaluation_voice": evaluation_name, "evaluation_model_sha256": digest(evaluation_model),
               "piper_configs": {p.name: digest(Path(str(p)+".json")) for p in {cadu, jeff, evaluation_model}},
               "versions": {name: version(name) for name in ("onnxruntime", "numpy", "piper-tts")},
               "offline_control": "seccomp blocked socket/connect/send; AF_INET socket returned EPERM",
               "templates": template_receipt, "thresholds": thresholds, "methods": {},
               "duration_s_after_model_load": round(perf_counter()-started, 2),
               "peak_rss_kib": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss}
    for method, (maximum, margin) in thresholds.items():
        receipt["methods"][method] = {"calibration": outcome(calibration, method, maximum, margin),
                                      "evaluation": outcome(evaluation, method, maximum, margin)}
    print(json.dumps(receipt, ensure_ascii=False, sort_keys=True), flush=True)


if __name__ == "__main__":
    main()

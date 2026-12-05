#!/usr/bin/env python3
"""Screen a local acoustic model against hashed PCM fixtures."""
import argparse
from array import array
import hashlib
from importlib.metadata import version
import json
import math
from pathlib import Path
import resource
import sys
from time import perf_counter
import unicodedata
import wave


NEGATIVE_CATEGORIES = ('conversation', 'tv', 'narration', 'silence', 'confusable')


def digest(path):
    with path.open('rb') as stream:
        return hashlib.file_digest(stream, 'sha256').hexdigest()


def normalize(text):
    return ' '.join(''.join(c for c in unicodedata.normalize('NFD', text.strip().lower())
                            if not unicodedata.category(c).startswith('M')).split())


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def checked_file(root, relative, sha):
    candidate = root / relative
    path = candidate.resolve()
    require(path.is_relative_to(root.resolve()) and path.is_file(), 'Missing or out-of-scope fixture')
    require(digest(path) == sha, 'Fixture hash mismatch')
    return path


def model_digest(root):
    require(root.is_dir() and not root.is_symlink(), 'Local model directory missing')
    h = hashlib.sha256()
    files = sorted(root.rglob('*'))
    require(files and all(not p.is_symlink() for p in files), 'Empty or linked model tree')
    for p in files:
        if p.is_file():
            h.update(p.relative_to(root).as_posix().encode() + b'\0' + digest(p).encode() + b'\n')
    return h.hexdigest()


def load_cases(manifest):
    data = json.loads(manifest.read_text(encoding='utf-8'))
    vocab = {normalize(s) for s in data['vocabulary']}
    require(vocab and '' not in vocab and len(vocab) == len(data['vocabulary']), 'Invalid vocabulary')
    cases = []
    seen = set()
    for row in data['cases']:
        require(row['category'] in ('positive', *NEGATIVE_CATEGORIES), 'Unknown category')
        expected = normalize(row['expected']) if row['expected'] is not None else None
        require((row['category'] == 'positive') == (expected in vocab), 'Invalid expected label')
        require(row['category'] == 'positive' or expected is None, 'Negative must reject')
        path = checked_file(manifest.parent, row['wav'], row['sha256'])
        require(row['sha256'] not in seen, 'Duplicate audio')
        seen.add(row['sha256'])
        with wave.open(str(path), 'rb') as wav:
            require((wav.getnchannels(), wav.getsampwidth(), wav.getframerate(), wav.getcomptype()) == (1, 2, 16000, 'NONE'), 'Requires mono 16 kHz PCM16 WAV')
            require(0 < wav.getnframes() <= 160000, 'Audio duration outside 0–10s')
            require(len(wav.readframes(wav.getnframes())) == 2 * wav.getnframes(), 'Truncated PCM fixture')
        cases.append((path, expected, row['category']))
    require(cases, 'Empty corpus')
    return vocab, cases


def screen(vocab, cases, decode):
    # Exact text is deliberately NOT a calibrated acoustic confidence or an authorization.
    counts = {name: {'total': 0, 'correct': 0} for name in sorted(vocab)}
    negatives = {name: {'total': 0, 'hits': 0} for name in NEGATIVE_CATEGORIES}
    wrong = 0
    results = []
    timings = []
    for path, expected, category in cases:
        started = perf_counter()
        text = normalize(decode(path))
        elapsed = (perf_counter() - started) * 1000
        timings.append(elapsed)
        hit = text if text in vocab else None
        if category == 'positive':
            counts[expected]['total'] += 1
            counts[expected]['correct'] += int(hit == expected)
            wrong += int(hit is not None and hit != expected)
        else:
            negatives[category]['total'] += 1
            negatives[category]['hits'] += int(hit is not None)
        results.append({'fixture': Path(path).name, 'category': category, 'expected': expected,
                        'matched_spell': hit, 'decode_ms': round(elapsed, 2)})
    sufficient = all(v['total'] >= 10 for v in counts.values()) and all(v['total'] >= 20 for v in negatives.values())
    measured = [v['correct'] / v['total'] for v in counts.values() if v['total']]
    macro_recall = sum(measured) / len(measured) if measured else None
    acceptable = (sufficient and macro_recall >= .95 and wrong == 0
                  and all(v['correct'] * 10 >= v['total'] * 9 for v in counts.values())
                  and all(v['hits'] == 0 for v in negatives.values()))
    return {'status': 'SCREEN_PASS' if acceptable else 'SCREEN_FAIL' if sufficient else 'INSUFFICIENT_CORPUS',
            'positive_by_spell': counts, 'negative_by_category': negatives, 'wrong_spell': wrong,
            'macro_recall_observed_classes': macro_recall, 'observed_classes': len(measured),
            'decode_p95_ms': round(sorted(timings)[math.ceil(.95 * len(timings)) - 1], 2) if timings else None,
            'cases': results,
            'material_certification': False, 'confidence_calibrated': False}


def open_vosk(root, vocabulary):
    from vosk import KaldiRecognizer, Model, SetLogLevel

    SetLogLevel(-1)
    model = Model(str(root.resolve()))
    out_of_vocabulary = sorted(word for word in {w for name in vocabulary for w in name.split()}
                               if model.vosk_model_find_word(word) < 0)

    def decode(path):
        recognizer = KaldiRecognizer(model, 16000)
        chunks = []
        with wave.open(str(path), 'rb') as wav:
            while data := wav.readframes(4000):
                if recognizer.AcceptWaveform(data):
                    chunks.append(json.loads(recognizer.Result()).get('text', ''))
        chunks.append(json.loads(recognizer.FinalResult()).get('text', ''))
        return ' '.join(chunks)

    vosk_version = version('vosk')
    return decode, {'engine_version': vosk_version, 'vosk_version': vosk_version,
                    'out_of_vocabulary_tokens': out_of_vocabulary}


def open_whisper(root, _vocabulary):
    from sherpa_onnx import OfflineRecognizer

    encoder, decoder, tokens = (root / filename for filename in (
        'tiny-encoder.int8.onnx', 'tiny-decoder.int8.onnx', 'tiny-tokens.txt'))
    require(all(path.is_file() for path in (encoder, decoder, tokens)), 'Incomplete Whisper tiny model')
    recognizer = OfflineRecognizer.from_whisper(
        encoder=str(encoder), decoder=str(decoder), tokens=str(tokens), language='pt', task='transcribe',
        num_threads=2, provider='cpu')

    def decode(path):
        with wave.open(str(path), 'rb') as wav:
            pcm = array('h', wav.readframes(wav.getnframes()))
        if sys.byteorder != 'little':
            pcm.byteswap()
        stream = recognizer.create_stream()
        stream.accept_waveform(16000, [sample / 32768 for sample in pcm])
        recognizer.decode_stream(stream)
        return stream.result.text

    return decode, {'engine_version': version('sherpa-onnx'), 'language': 'pt', 'threads': 2}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    engines = {'vosk': open_vosk, 'sherpa-whisper-tiny': open_whisper}
    p.add_argument('--engine', choices=engines, default='vosk')
    p.add_argument('--model', type=Path, required=True)
    p.add_argument('--model-tree-sha256', required=True)
    p.add_argument('--manifest', type=Path, required=True)
    p.add_argument('--manifest-sha256', required=True)
    args = p.parse_args()
    try:
        require(model_digest(args.model) == args.model_tree_sha256, 'Model tree hash mismatch')
        require(digest(args.manifest) == args.manifest_sha256, 'Corpus manifest hash mismatch')
        vocab, cases = load_cases(args.manifest)
        decode, metadata = engines[args.engine](args.model, vocab)
        cpu_start = resource.getrusage(resource.RUSAGE_SELF)
        report = screen(vocab, cases, decode)
        usage = resource.getrusage(resource.RUSAGE_SELF)
        cpu_seconds = usage.ru_utime + usage.ru_stime - cpu_start.ru_utime - cpu_start.ru_stime
        report.update(metadata, engine=args.engine, model_tree_sha256=args.model_tree_sha256,
                      manifest_sha256=args.manifest_sha256, decode_cpu_seconds=round(cpu_seconds, 3),
                      peak_rss_bytes=usage.ru_maxrss * (1 if sys.platform == 'darwin' else 1024),
                      fixture_hashes={path.name: digest(path) for path, _, _ in cases})
        print(json.dumps(report, ensure_ascii=False, sort_keys=True))
        return 0 if report['status'] == 'SCREEN_PASS' else 1
    except (OSError, ValueError, ImportError, KeyError, TypeError, RuntimeError, wave.Error) as exc:
        print(json.dumps({'status': 'BLOCKED', 'reason_type': type(exc).__name__, 'material_certification': False}))
        return 2


if __name__ == '__main__':
    raise SystemExit(main())

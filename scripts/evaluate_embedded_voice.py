#!/usr/bin/env python3
"""Host-only screening of a local Vosk candidate; never a Phase 02 certification."""
import argparse
import hashlib
import json
from pathlib import Path
import unicodedata
import wave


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
        require(row['category'] in {'positive', 'conversation', 'tv', 'narration', 'silence', 'confusable'}, 'Unknown category')
        expected = normalize(row['expected']) if row['expected'] is not None else None
        require((row['category'] == 'positive') == (expected in vocab), 'Invalid expected label')
        require(row['category'] == 'positive' or expected is None, 'Negative must reject')
        path = checked_file(manifest.parent, row['wav'], row['sha256'])
        require(row['sha256'] not in seen, 'Duplicate audio')
        seen.add(row['sha256'])
        with wave.open(str(path), 'rb') as wav:
            require((wav.getnchannels(), wav.getsampwidth(), wav.getframerate(), wav.getcomptype()) == (1, 2, 16000, 'NONE'), 'Requires mono 16 kHz PCM16 WAV')
            require(0 < wav.getnframes() <= 160000, 'Audio duration outside 0–10s')
        cases.append((path, expected, row['category']))
    require(cases, 'Empty corpus')
    return vocab, cases


def screen(vocab, cases, decode):
    # Exact text is deliberately NOT a calibrated acoustic confidence or an authorization.
    counts = {name: {'total': 0, 'correct': 0} for name in sorted(vocab)}
    negatives = {name: {'total': 0, 'hits': 0} for name in ('conversation', 'tv', 'narration', 'silence', 'confusable')}
    wrong = 0
    for path, expected, category in cases:
        text = normalize(decode(path))
        hit = text if text in vocab else None
        if category == 'positive':
            counts[expected]['total'] += 1
            counts[expected]['correct'] += int(hit == expected)
            wrong += int(hit is not None and hit != expected)
        else:
            negatives[category]['total'] += 1
            negatives[category]['hits'] += int(hit is not None)
    sufficient = all(v['total'] >= 10 for v in counts.values()) and all(v['total'] >= 20 for v in negatives.values())
    acceptable = sufficient and wrong == 0 and all(v['correct'] * 10 >= v['total'] * 9 for v in counts.values()) and all(v['hits'] == 0 for v in negatives.values())
    return {'status': 'SCREEN_PASS' if acceptable else 'SCREEN_FAIL' if sufficient else 'INSUFFICIENT_CORPUS',
            'positive_by_spell': counts, 'negative_by_category': negatives, 'wrong_spell': wrong,
            'material_certification': False, 'confidence_calibrated': False}


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--model', type=Path, required=True)
    p.add_argument('--model-tree-sha256', required=True)
    p.add_argument('--manifest', type=Path, required=True)
    p.add_argument('--manifest-sha256', required=True)
    args = p.parse_args()
    try:
        require(model_digest(args.model) == args.model_tree_sha256, 'Model tree hash mismatch')
        require(digest(args.manifest) == args.manifest_sha256, 'Corpus manifest hash mismatch')
        vocab, cases = load_cases(args.manifest)
        from vosk import Model, KaldiRecognizer, SetLogLevel
        from importlib.metadata import version
        SetLogLevel(-1)
        model = Model(str(args.model.resolve()))  # no language-based download
        def decode(path):
            rec = KaldiRecognizer(model, 16000)  # unrestricted grammar; do not force a spell
            chunks = []
            with wave.open(str(path), 'rb') as wav:
                while data := wav.readframes(4000):
                    if rec.AcceptWaveform(data):
                        chunks.append(json.loads(rec.Result()).get('text', ''))
            chunks.append(json.loads(rec.FinalResult()).get('text', ''))
            return ' '.join(chunks)
        report = screen(vocab, cases, decode)
        report.update(model_tree_sha256=args.model_tree_sha256, manifest_sha256=args.manifest_sha256, vosk_version=version('vosk'))
        print(json.dumps(report, ensure_ascii=False, sort_keys=True))
        return 0 if report['status'] == 'SCREEN_PASS' else 1
    except (OSError, ValueError, ImportError, KeyError, TypeError, RuntimeError, wave.Error) as exc:
        print(json.dumps({'status': 'BLOCKED', 'reason_type': type(exc).__name__, 'material_certification': False}))
        return 2


if __name__ == '__main__':
    raise SystemExit(main())

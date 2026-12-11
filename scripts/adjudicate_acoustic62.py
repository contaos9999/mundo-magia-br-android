#!/usr/bin/env python3
"""Private acoustic evidence validator. Never interprets MediaPlayer return as onset.
Input: metadata JSON and CSV of externally adjudicated intervals on one calibrated
clock. Raw captures stay local. Output is a provisional numerical gate, not a certificate.
"""
import argparse
import csv
import hashlib
import json
import math
import re
import statistics
import zipfile
from pathlib import Path

LIB_SHA = '826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b'
FIELDS = {'id', 'condition', 'accept_lo_ms', 'accept_hi_ms', 'onset_lo_ms',
          'onset_hi_ms', 'sync_error_ms', 'capture', 'capture_sha256'}

def need(ok, msg):
    if not ok:
        raise ValueError(msg)

def digest(path):
    h = hashlib.sha256()
    with path.open('rb') as f:
        for chunk in iter(lambda: f.read(1048576), b''):
            h.update(chunk)
    return h.hexdigest()

def canonical_ids(library):
    need(digest(library) == LIB_SHA, 'Unapproved audio library')
    with zipfile.ZipFile(library) as z:
        names = [Path(n).stem for n in z.namelist()
                 if re.fullmatch(r'spell_audio/[a-z_]+\.ogg', n)]
        need(len(names) == len(set(names)) == 62, 'Invalid catalogue')
    return set(names)

def local_file(root, name, expected, cache):
    need(bool(re.fullmatch(r'[0-9a-f]{64}', expected)), 'Invalid SHA-256')
    p = (root / name).resolve()
    need(p.is_relative_to(root.resolve()) and p.is_file(), 'Missing/private capture outside directory')
    if p not in cache:
        cache[p] = digest(p)
    need(cache[p] == expected, 'Capture digest mismatch')

def summarize(v):
    s = sorted(v)
    return {'n': len(s), 'median_ms': statistics.median(s),
            'p95_ms': s[math.ceil(.95 * len(s)) - 1], 'max_ms': s[-1]}

def evaluate(rows, ids, meta, root):
    need(meta.get('scope') == 'integrated_gesture_to_external_acoustic_onset', 'Wrong evidence scope')
    need(re.fullmatch(r'[0-9a-f]{40}', meta.get('candidate', '')) is not None, 'Exact candidate required')
    need(re.fullmatch(r'[0-9a-f]{64}', meta.get('apk_sha256', '')) is not None, 'APK digest required')
    need(meta.get('clock') == 'calibrated_shared_clock', 'Shared clock calibration required')
    need(bool(meta.get('method', '').strip()) and bool(meta.get('reviewer', '').strip()), 'Method and reviewer required')
    need(meta.get('offline_verified') is True, 'Offline condition not verified')
    cache = {}
    local_file(root, meta['calibration_file'], meta['calibration_sha256'], cache)
    seen = set()
    trials = []
    for r in rows:
        need(set(r) == FIELDS and None not in r.values(), 'Unexpected/incomplete CSV fields')
        ident = r['id']
        need(ident in ids and ident not in seen, 'Unknown or duplicate catalogue ID')
        seen.add(ident)
        need(r['condition'] in {'cold', 'warm'}, 'Invalid thermal/startup condition label')
        local_file(root, r['capture'], r['capture_sha256'], cache)
        a,b,c,d,e = [float(r[k]) for k in ('accept_lo_ms','accept_hi_ms','onset_lo_ms','onset_hi_ms','sync_error_ms')]
        need(all(math.isfinite(x) for x in (a,b,c,d,e)) and 0 <= a <= b and 0 <= c <= d and e >= 0, 'Invalid interval')
        lo, hi = c-b-e, d-a+e
        need(hi >= 0 and hi >= lo, 'Onset precedes acceptance beyond uncertainty')
        trials.append({'id': ident, 'condition': r['condition'], 'lower_ms': max(0,lo), 'upper_ms': hi})
    need(len(ids) == 62 and seen == ids, 'Exactly one primary observation per canonical ID required')
    need({t['condition'] for t in trials} == {'cold','warm'}, 'Cold and warm observations required')
    upper = summarize([t['upper_ms'] for t in trials])
    lower = summarize([t['lower_ms'] for t in trials])
    return {'candidate': meta['candidate'], 'apk_sha256': meta['apk_sha256'],
            'scope': meta['scope'], 'reviewer_declared': meta['reviewer'],
            'lower': lower, 'upper': upper,
            'by_condition_upper': {k:summarize([t['upper_ms'] for t in trials if t['condition']==k]) for k in ('cold','warm')},
            'conservative_numeric_gate': upper['median_ms'] <= 100 and upper['p95_ms'] <= 200,
            'requires_independent_capture_and_provenance_review': True,
            'certified': False, 'trials': trials}

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--library', type=Path, required=True)
    p.add_argument('--metadata', type=Path, required=True)
    p.add_argument('--csv', type=Path, required=True)
    p.add_argument('--capture-dir', type=Path, required=True)
    p.add_argument('--out', type=Path, required=True)
    a=p.parse_args()
    with a.csv.open(newline='',encoding='utf-8-sig') as f:
        reader=csv.DictReader(f)
        need(set(reader.fieldnames or []) == FIELDS and len(reader.fieldnames or []) == len(FIELDS), 'CSV header mismatch')
        result=evaluate(list(reader), canonical_ids(a.library), json.loads(a.metadata.read_text(encoding='utf-8')),a.capture_dir)
    with a.out.open('x',encoding='utf-8') as f:
        json.dump(result,f,indent=2,allow_nan=False)
        f.write('\n')
    return 0 if result['conservative_numeric_gate'] else 2

if __name__ == '__main__':
    raise SystemExit(main())

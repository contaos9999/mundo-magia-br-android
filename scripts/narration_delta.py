"""Incremental editorial narration only; never a producer of individual spell recordings."""
import base64
import hashlib
import json
import re
from pathlib import Path
import tempfile

LEGACY_ENTRIES = 255
CURRENT_ENTRIES = 275
IDENT = re.compile(r'(?:spell:[a-z_]+|guide:[a-z_]+|school:[a-z0-9-]+:(?:story|guide|question|review)|adventure:[a-z0-9-]+:[a-z0-9_-]+|game:[A-Z_]+:[0-2]|tutor:[A-Z_]+)')
KEY = re.compile(r'[0-9a-f]{64}')

def digest(raw):
    return hashlib.sha256(raw).hexdigest()

def compiled_inventory(path, expected):
    rows = {}
    ids = set()
    for line in Path(path).read_text(encoding='utf-8').splitlines():
        ident, key, data = line.split('\t')
        raw = base64.b64decode(data, validate=True)
        text = raw.decode('utf-8')
        if (not IDENT.fullmatch(ident) or ident in ids or not KEY.fullmatch(key)
                or digest(raw) != key or not 1 <= len(text) <= 500
                or any(ord(c) < 32 or 127 <= ord(c) <= 159 for c in text)):
            raise ValueError('Invalid compiled editorial row: ' + ident)
        ids.add(ident)
        rows.setdefault(key, {'text': text, 'ids': []})['ids'].append(ident)
    if len(ids) != expected or not 200 <= len(rows) <= expected:
        raise ValueError('Incomplete compiled editorial inventory')
    if expected == CURRENT_ENTRIES:
        counts = {prefix: sum(i.startswith(prefix + ':') for i in ids)
                  for prefix in ('spell', 'guide', 'school', 'adventure', 'game', 'tutor')}
        if counts != {'spell': 62, 'guide': 62, 'school': 112, 'adventure': 24, 'game': 9, 'tutor': 6}:
            raise ValueError('Unexpected catalogue62 editorial scope')
        if {i[6:] for i in ids if i.startswith('spell:')} != {i[6:] for i in ids if i.startswith('guide:')}:
            raise ValueError('Spell/guide IDs mismatch')
    return rows

def plan(previous, current):
    """previous is the already authenticated historical provenance's clips map."""
    for key in previous.keys() & current.keys():
        if previous[key]['text'] != current[key]['text']:
            raise ValueError('Text digest collision or inconsistent source')
    old_ids = {i: key for key, row in previous.items() for i in row['ids']}
    new_ids = {i: key for key, row in current.items() for i in row['ids']}
    return {'reused_keys': sorted(previous.keys() & current.keys()),
            'new_keys': sorted(current.keys() - previous.keys()),
            'retired_keys': sorted(previous.keys() - current.keys()),
            'added_ids': sorted(new_ids.keys() - old_ids.keys()),
            'retired_ids': sorted(old_ids.keys() - new_ids.keys()),
            'changed_ids': sorted(i for i in old_ids.keys() & new_ids.keys() if old_ids[i] != new_ids[i])}

def assemble(previous_meta, current, read_previous, generate_editorial, out):
    """Input provenance/archive must have passed pinned-source validation before this call.

    generate_editorial receives only the missing compiled explanatory/guide/story text.
    It returns (OGG bytes, metadata); no individual spell audio namespace is involved.
    Publish the output atomically only if every clip passes validation.
    """
    out = Path(out)
    if out.exists():
        raise ValueError('Output must not exist')
    previous = previous_meta['clips']
    delta = plan(previous, current)
    with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
        root = Path(tmp) / 'verified'
        audio = root / 'assets' / 'narration'
        audio.mkdir(parents=True)
        clips = {}
        for key, row in sorted(current.items()):
            if key in previous:
                prior = previous[key]
                payload = read_previous('assets/narration/' + key + '.ogg')
                info = dict(prior)
                if digest(payload) != prior['sha256']:
                    raise ValueError('Historical clip checksum mismatch')
                info['origin'] = 'verified-historical-bytes'
            else:
                payload, info = generate_editorial(row['text'])
                info = dict(info)
                info['origin'] = 'new-editorial-only'
            if (not payload.startswith(b'OggS') or info.get('sha256') != digest(payload)
                    or info.get('pronunciationReviewed') is not False
                    or not .1 <= info.get('durationSeconds', 0) <= 90):
                raise ValueError('Invalid editorial clip')
            info.update(text=row['text'], ids=row['ids'])
            (audio / (key + '.ogg')).write_bytes(payload)
            clips[key] = info
        (audio / 'inventory.txt').write_text(''.join(k + '\n' for k in sorted(clips)), encoding='ascii')
        (root / 'SHA256SUMS').write_text(''.join(f'{digest(p.read_bytes())}  {p.relative_to(root).as_posix()}\n' for p in sorted(audio.iterdir())), encoding='ascii')
        metadata = {'locale': 'pt-BR', 'humanReview': False, 'source': 'compiled editorial delta',
                    'entries': sum(len(r['ids']) for r in current.values()), 'uniqueFiles': len(clips),
                    'clips': clips, 'delta': delta, 'historicalEngine': previous_meta.get('engine'),
                    'newIndividualSpellRecordings': 0}
        (root / 'narration-provenance.json').write_text(json.dumps(metadata, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
        root.rename(out)
    return delta

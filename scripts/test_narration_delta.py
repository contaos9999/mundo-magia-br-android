import base64
import json
import tempfile
import unittest
from pathlib import Path
from narration_delta import assemble, compiled_inventory, digest, plan

# These are byte fixtures for the delta contract, NOT recordings or playback proof.
def row(text, ids):
    raw = b'OggS' + text.encode()
    return {'text': text, 'ids': ids, 'sha256': digest(raw),
            'durationSeconds': .5, 'pronunciationReviewed': False}

def inventory(rows):
    return {digest(text.encode()): row(text, ids) for text, ids in rows}

class DeltaTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.old = inventory([('Lumos. Luz.', ['spell:lumos']), ('Antigo.', ['guide:avis']), ('Instrução anterior.', ['school:year1:guide'])])
        self.new = inventory([('Lumos. Luz.', ['spell:lumos']), ('Nova instrução.', ['school:year1:guide']), ('Glacius. Gelo.', ['spell:glacius'])])
        self.calls = []
    def read(self, path):
        key = Path(path).stem
        return b'OggS' + self.old[key]['text'].encode()
    def generate(self, text):
        self.calls.append(text)
        return b'OggS' + text.encode(), row(text, [])
    def test_only_changed_and_new_bytes_generated(self):
        out = self.root / 'result'
        delta = assemble({'clips': self.old}, self.new, self.read, self.generate, out)
        self.assertEqual(set(self.calls), {'Nova instrução.', 'Glacius. Gelo.'})
        self.assertEqual(len(self.calls), 2)
        self.assertEqual(delta['changed_ids'], ['school:year1:guide'])
        self.assertEqual(delta['retired_ids'], ['guide:avis'])
        self.assertEqual(delta['added_ids'], ['spell:glacius'])
        key = digest(b'Lumos. Luz.')
        self.assertEqual((out / 'assets/narration' / (key+'.ogg')).read_bytes(), self.read(key+'.ogg'))
        self.assertEqual(set(p.stem for p in (out/'assets/narration').glob('*.ogg')), set(self.new))
        self.assertEqual(json.loads((out/'narration-provenance.json').read_text())['newIndividualSpellRecordings'], 0)
    def test_corrupt_historical_clip_fails_without_publication(self):
        out = self.root/'result'
        with self.assertRaises(ValueError):
            assemble({'clips': self.old}, self.new, lambda _: b'OggSbad', self.generate, out)
        self.assertFalse(out.exists())
    def test_invalid_new_clip_fails_without_publication(self):
        out = self.root/'result'
        with self.assertRaises(ValueError):
            assemble({'clips': self.old}, self.new, self.read, lambda _: (b'bad', {}), out)
        self.assertFalse(out.exists())
    def test_same_text_new_id_reuses_bytes(self):
        current = inventory([('Lumos. Luz.', ['spell:lumos','guide:lumos'])])
        result = plan(self.old, current)
        self.assertEqual(result['new_keys'], [])
        self.assertEqual(result['added_ids'], ['guide:lumos'])
    def test_duplicate_or_wrong_digest_rejected(self):
        p = self.root/'input.tsv'
        raw=b'Example.'
        line=f'spell:lumos\t{digest(raw)}\t{base64.b64encode(raw).decode()}\n'
        for content in (line*2, line.replace(digest(raw),'0'*64),line.replace('spell:lumos','spell_audio:lumos')):
            p.write_text(content)
            with self.assertRaises(ValueError): compiled_inventory(p, 275)
    def test_compiled_catalogue62_inventory(self):
        p=self.root/'input.tsv'
        ids=[f'{prefix}:id_{chr(97+i//26)}{chr(97+i%26)}' for prefix in ('spell','guide') for i in range(62)]
        ids += [f'school:lesson{i}:{s}' for i in range(28) for s in ('story','guide','question','review')]
        ids += [f'adventure:story{i}:node{j}' for i in range(4) for j in range(6)]
        ids += [f'game:{kind}:{i}' for kind in ('SPELL_QUIZ','MEMORY','MASTER_QUIZ') for i in range(3)]
        ids += [f'tutor:{g}' for g in ('UP','DOWN','RIGHT','LEFT','CIRCLE','ZIGZAG')]
        self.assertEqual(len(ids),275)
        p.write_text(''.join(f'{i}\t{digest(i.encode())}\t{base64.b64encode(i.encode()).decode()}\n' for i in ids))
        self.assertEqual(len(compiled_inventory(p,275)),275)
        with self.assertRaises(ValueError): compiled_inventory(p,255)

if __name__=='__main__': unittest.main()

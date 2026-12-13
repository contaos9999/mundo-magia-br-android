import json
from pathlib import Path
import stat
import tempfile
import unittest
import zipfile

import audit_opencaster_archive as audit


class ArchiveAuditTest(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory(); self.addCleanup(tmp.cleanup)
        self.root = Path(tmp.name)
        self.archive = self.root / 'pack.zip'
        self.log = self.root / 'decode.log'; self.log.write_bytes(b'fixture decode log')
        self.prefix = 'zz_spell_assets/957/957/assets/'
        self.files = {self.prefix + 'lumos_video_payoff.mp4': b'video fixture',
                      self.prefix + 'sfx_lumos_cast_01.mp3': b'audio fixture',
                      self.prefix + 'sfx_lumos_cast_02.mp3': b'audio fixture',
                      self.prefix + 'lumos_maxima_video_payoff.mp4': b'another fixture',
                      'spellbook.json': b'{}', 'extra.wav': b'wave fixture'}
        self.names = {'lumos': {'lumos'}, 'lumos_maxima': {'lumosmaxima'}}

    def make(self, files=None, extra=None, statuses=None):
        files = self.files if files is None else files
        hashes = {name: audit.sha(data) for name, data in files.items()}
        manifest = ''.join(h + '  ' + n + '\n' for n, h in hashes.items()).encode()
        self.pin = audit.sha(manifest)
        with zipfile.ZipFile(self.archive, 'w', compression=zipfile.ZIP_DEFLATED) as z:
            z.writestr('directory/', b'')
            for name, data in files.items(): z.writestr(name, data)
            z.writestr('SHA256SUMS.txt', manifest)
            if extra: z.writestr(*extra)
        self.archive_sha = audit.digest(self.archive)
        report = {'schema': 1, 'archive_sha256': self.archive_sha, 'manifest_sha256': self.pin,
                  'decoder': 'fixture only', 'decode_log_sha256': audit.digest(self.log),
                  'files': [{'member': n, 'sha256': h, 'decode': (statuses or {}).get(n, 'NOT_MEDIA' if audit.route(n)[0] == 'non_media' else 'PASS')} for n, h in hashes.items()]}
        self.prior = json.dumps(report).encode(); self.prior_sha = audit.sha(self.prior)

    def run_audit(self):
        return audit.audit(self.archive, self.archive_sha, self.prior, self.prior_sha, self.log, self.names, self.pin)

    def test_full_inventory_includes_nonmedia_directory_and_duplicate(self):
        self.make(); result = self.run_audit()
        self.assertEqual(len(self.files) + 2, result['entries'])
        self.assertEqual(0, result['new_decodes'])
        self.assertEqual(2, sum(r['duplicate_content'] for r in result['files']))
        self.assertEqual(1, result['categories']['unrouted_media'])
        self.assertTrue(all(not r['android_material_pass'] and not r['authorization_verified'] for r in result['files']))
        self.assertEqual('lumos_maxima', next(r['canonical_id'] for r in result['files'] if 'lumos_maxima' in r['member']))

    def test_archive_and_decode_log_identity_are_required(self):
        self.make(); self.log.write_bytes(b'changed')
        with self.assertRaisesRegex(ValueError, 'log digest'): self.run_audit()
        self.make(); self.archive_sha = '0'*64
        with self.assertRaisesRegex(ValueError, 'ZIP digest'): self.run_audit()

    def test_missing_unlisted_or_executable_member_is_rejected(self):
        self.make(extra=('unlisted.txt', b'x'))
        with self.assertRaisesRegex(ValueError, 'inventories differ'): self.run_audit()
        self.make(files={**self.files, 'bad.exe': b'x'})
        with self.assertRaisesRegex(ValueError, 'Executable'): self.run_audit()

    def test_symlink_and_unsafe_paths_are_rejected(self):
        link = zipfile.ZipInfo('link'); link.create_system = 3; link.external_attr = (stat.S_IFLNK | 0o777) << 16
        self.make(extra=(link, b'outside'))
        with self.assertRaisesRegex(ValueError, 'Non-regular'): self.run_audit()
        self.make(extra=('../escape', b'x'))
        with self.assertRaisesRegex(ValueError, 'Unsafe'): self.run_audit()

    def test_case_collision_and_file_parent_are_rejected(self):
        self.make(extra=('SPELLBOOK.JSON', b'x'))
        with self.assertRaisesRegex(ValueError, 'duplicate'): self.run_audit()
        self.make(extra=('spellbook.json/child', b'x'))
        with self.assertRaisesRegex(ValueError, 'parent'): self.run_audit()

    def test_failed_decode_and_unknown_id_are_not_approved(self):
        unknown = self.prefix + 'unknown_video_payoff.mp4'
        failed = self.prefix + 'lumos_video_payoff.mp4'
        self.make(files={**self.files, unknown: b'unknown'}, statuses={failed: 'FAIL'})
        rows = {r['member']: r for r in self.run_audit()['files']}
        self.assertEqual('DECODE_FAILED', rows[failed]['decision'])
        self.assertEqual('SUPPLEMENTAL_NO_UNIQUE_CANONICAL_ID', rows[unknown]['decision'])
        self.assertIsNone(rows[unknown]['canonical_id'])


if __name__ == '__main__':
    unittest.main()

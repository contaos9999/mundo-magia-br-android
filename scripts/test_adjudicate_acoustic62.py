import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from adjudicate_acoustic62 import evaluate, digest

class AuditTests(unittest.TestCase):
    def setUp(self):
        self.tmp = TemporaryDirectory(); self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        p=self.root/'capture.wav';p.write_bytes(b'synthetic test fixture, not real audio')
        h=digest(p)
        self.ids={f'id{i}' for i in range(62)}
        self.meta=dict(scope='integrated_gesture_to_external_acoustic_onset',candidate='a'*40,
                       apk_sha256='b'*64,clock='calibrated_shared_clock',method='fixture',reviewer='fixture',
                       offline_verified=True,calibration_file=p.name,calibration_sha256=h)
        self.rows=[dict(id=f'id{i}',condition='cold' if i==0 else 'warm',accept_lo_ms='10',accept_hi_ms='12',
                        onset_lo_ms='40',onset_hi_ms='45',sync_error_ms='3',capture=p.name,capture_sha256=h) for i in range(62)]
    def run_audit(self): return evaluate(self.rows,self.ids,self.meta,self.root)
    def test_full_conservative_pass_not_certified(self):
        r=self.run_audit();self.assertTrue(r['conservative_numeric_gate']);self.assertFalse(r['certified']);self.assertEqual(r['upper']['median_ms'],38)
    def test_uncertainty_fails_gate(self):
        for r in self.rows: r['sync_error_ms']='180'
        self.assertFalse(self.run_audit()['conservative_numeric_gate'])
    def test_duplicate_rejected(self):
        self.rows[-1]=self.rows[0];self.assertRaises(ValueError,self.run_audit)
    def test_missing_rejected(self):
        self.rows.pop();self.assertRaises(ValueError,self.run_audit)
    def test_wrong_scope_rejected(self):
        self.meta['scope']='start_return_proxy';self.assertRaises(ValueError,self.run_audit)
    def test_hash_rejected(self):
        self.rows[0]['capture_sha256']='0'*64;self.assertRaises(ValueError,self.run_audit)
    def test_offline_unverified_rejected(self):
        self.meta['offline_verified']=False;self.assertRaises(ValueError,self.run_audit)
    def test_nan_rejected(self):
        self.rows[0]['onset_hi_ms']='nan';self.assertRaises(ValueError,self.run_audit)
    def test_only_warm_rejected(self):
        self.rows[0]['condition']='warm';self.assertRaises(ValueError,self.run_audit)
    def test_onset_before_accept_rejected(self):
        self.rows[0]['onset_lo_ms']='0';self.rows[0]['onset_hi_ms']='1';self.assertRaises(ValueError,self.run_audit)

if __name__=='__main__': unittest.main()

import tempfile
import unittest
from pathlib import Path
from cryptography import x509
from cryptography.hazmat.primitives.asymmetric import ec
from matter_virtual_fixture import prepare, VID, PID, VID_OID, PID_OID


class FixtureTests(unittest.TestCase):
    def test_real_signatures_roles_and_no_private_key_in_android_assets(self):
        with tempfile.TemporaryDirectory() as tmp:
            public, key, provider = prepare(Path(tmp)/'fixture')
            self.assertEqual({'paa.der','pai.der','dac.der','cd-signer.der','paa.crl','pai.crl'},
                             {p.name for p in public.iterdir()})
            root, pai, dac, cd = [x509.load_der_x509_certificate((public/f).read_bytes()) for f in
                                  ('paa.der','pai.der','dac.der','cd-signer.der')]
            for child,parent in ((root,root),(pai,root),(dac,pai),(cd,cd)):
                self.assertEqual(child.issuer,parent.subject)
                parent.public_key().verify(child.signature,child.tbs_certificate_bytes,ec.ECDSA(child.signature_hash_algorithm))
            for issuer,path in ((root,'paa.crl'),(pai,'pai.crl')):
                c=x509.load_der_x509_crl((public/path).read_bytes())
                self.assertEqual(c.issuer,issuer.subject)
                self.assertEqual(0,len(c))
                issuer.public_key().verify(c.signature,c.tbs_certlist_bytes,ec.ECDSA(c.signature_hash_algorithm))
            self.assertEqual(f'{VID:04X}',dac.subject.get_attributes_for_oid(VID_OID)[0].value)
            self.assertEqual(f'{PID:04X}',dac.subject.get_attributes_for_oid(PID_OID)[0].value)
            self.assertEqual(64,len(provider['dac_private_key']))
            self.assertEqual(130,len(provider['dac_public_key']))
            self.assertNotIn(key,public.iterdir())
            self.assertEqual(0o600,key.stat().st_mode&0o777)

if __name__=='__main__':
    unittest.main()

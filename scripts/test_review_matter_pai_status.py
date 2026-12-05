import datetime as dt
import unittest
from cryptography import x509
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from matter_crl_validation import validate_direct_crl
from review_matter_pai_status import status
import test_matter_crl_validation as fixtures

class PaiReviewTest(unittest.TestCase):
    def test_actual_signed_pai_serial_and_missing_or_unrelated_crl(self):
        f=fixtures.DirectCrlTest()
        f.setUp()
        key=ec.generate_private_key(ec.SECP256R1())
        name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Synthetic PAI")])
        def child(serial):
            return (x509.CertificateBuilder().subject_name(name).issuer_name(f.name)
                    .public_key(key.public_key()).serial_number(serial)
                    .not_valid_before(fixtures.NOW-dt.timedelta(days=1))
                    .not_valid_after(fixtures.NOW+dt.timedelta(days=1))
                    .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()),False)
                    .add_extension(x509.AuthorityKeyIdentifier(f.skid.digest,None,None),False)
                    .add_extension(x509.BasicConstraints(True,0),True)
                    .sign(f.key,hashes.SHA256()))
        proof=validate_direct_crl(f.crl(),f.signer,fixtures.NOW,fixtures.URL,target_scope="PAI")
        url=fixtures.URL
        self.assertEqual(status(child(123),f.signer,{0:url},{0:proof},fixtures.NOW),"REVOKED_IN_REVIEWED_CRL")
        self.assertEqual(status(child(124),f.signer,{0:url},{0:proof},fixtures.NOW),"NOT_LISTED_IN_REVIEWED_DIRECT_CRLS")
        self.assertEqual(status(child(124),f.signer,{0:url},{},fixtures.NOW),"INCONCLUSIVE_MISSING_CRL")
        self.assertEqual(status(child(123),f.signer,{0:url},{1:proof},fixtures.NOW),"INCONCLUSIVE_MISSING_CRL")
        self.assertEqual(status(child(124),f.signer,{},{},fixtures.NOW),"INCONCLUSIVE_MISSING_CRL")

        self.assertEqual(status(child(124),f.signer,{0:url,1:url},{0:proof},fixtures.NOW),"INCONCLUSIVE_MISSING_CRL")
        self.assertEqual(status(child(124),f.signer,{0:url,1:url},{0:proof,1:proof},fixtures.NOW),"NOT_LISTED_IN_REVIEWED_DIRECT_CRLS")
        conflicting=dict(proof,sha256="different")
        self.assertEqual(status(child(124),f.signer,{0:url,1:url},{0:proof,1:conflicting},fixtures.NOW),"INCONCLUSIVE_DISTRIBUTION_SCOPE")
        self.assertEqual(status(child(123),f.signer,{0:url,1:url},{0:proof},fixtures.NOW),"REVOKED_IN_REVIEWED_CRL")

if __name__=="__main__":
    unittest.main()

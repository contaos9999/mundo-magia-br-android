import datetime as dt
import unittest

from cryptography import x509
from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from matter_crl_validation import CrlFreshnessError, require_freshness, validate_direct_crl

NOW = dt.datetime(2026, 1, 1, tzinfo=dt.timezone.utc)
URL = "https://example.invalid/crl"

class DirectCrlTest(unittest.TestCase):
    def setUp(self):
        self.key = ec.generate_private_key(ec.SECP256R1())
        self.name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Synthetic CA")])
        self.skid = x509.SubjectKeyIdentifier.from_public_key(self.key.public_key())
        self.signer = (x509.CertificateBuilder().subject_name(self.name).issuer_name(self.name)
                       .public_key(self.key.public_key()).serial_number(1)
                       .not_valid_before(NOW-dt.timedelta(days=3)).not_valid_after(NOW+dt.timedelta(days=3))
                       .add_extension(self.skid, False).add_extension(x509.BasicConstraints(True, 1), True)
                       .add_extension(x509.KeyUsage(False, False, False, False, False, True, True, None, None), True)
                       .sign(self.key, hashes.SHA256()))
    def crl(self, *, key=None, expired=False, delta=False, skid=None, idp=None):
        builder = (x509.CertificateRevocationListBuilder().issuer_name(self.name)
                   .last_update(NOW-dt.timedelta(days=2))
                   .next_update(NOW+dt.timedelta(days=-1 if expired else 1))
                   .add_extension(x509.AuthorityKeyIdentifier(skid or self.skid.digest, None, None), False)
                   .add_extension(x509.CRLNumber(7), False))
        if idp is not None:
            builder=builder.add_extension(idp,True)
        if delta:
            builder = builder.add_extension(x509.DeltaCRLIndicator(6), True)
        entry = (x509.RevokedCertificateBuilder().serial_number(123).revocation_date(NOW-dt.timedelta(days=1)).build())
        return builder.add_revoked_certificate(entry).sign(key or self.key, hashes.SHA256()).public_bytes(serialization.Encoding.DER)
    def test_signed_direct_crl_extracts_only_real_revocations(self):
        result = validate_direct_crl(self.crl(), self.signer, NOW, URL)
        self.assertEqual(result["revoked_serial_numbers"], ["7B"])
        self.assertTrue(result["direct_signature_and_time_verified"])
        self.assertFalse(result["commissioning_authorized"])
    def test_wrong_signature_wrong_authority_expired_and_delta_rejected(self):
        with self.assertRaises(InvalidSignature):
            validate_direct_crl(self.crl(key=ec.generate_private_key(ec.SECP256R1())), self.signer, NOW, URL)
        for kwargs in ({"expired":True}, {"delta":True}, {"skid":b"x"*20}):
            with self.subTest(kwargs=kwargs), self.assertRaises(ValueError):
                validate_direct_crl(self.crl(**kwargs), self.signer, NOW, URL)

    def test_certificate_type_scope_bound_to_expected_matter_authority(self):
        for ca,scope in ((True,"PAI"),(False,"DAC")):
            idp=x509.IssuingDistributionPoint([x509.UniformResourceIdentifier(URL)],None,not ca,ca,None,False,False)
            data=self.crl(idp=idp)
            result=validate_direct_crl(data,self.signer,NOW,URL,target_scope=scope)
            self.assertEqual(result["target_scope"],scope)
            self.assertFalse(result["commissioning_authorized"])
            for wrong in (None,"DAC" if ca else "PAI"):
                with self.assertRaises(ValueError):
                    validate_direct_crl(data,self.signer,NOW,URL,target_scope=wrong)
            with self.assertRaises(ValueError):
                validate_direct_crl(data,self.signer,NOW,"https://example.invalid/other",target_scope=scope)

    def test_signed_expired_crl_has_diagnostic_but_no_approval(self):
        raw=self.crl(expired=True)
        with self.assertRaisesRegex(CrlFreshnessError,"CRL nextUpdate expired") as rejected:
            validate_direct_crl(raw,self.signer,NOW,URL)
        self.assertTrue(rejected.exception.evidence["signature_verified"])
        self.assertFalse(rejected.exception.evidence["freshness_verified"])
        self.assertIsNotNone(rejected.exception.evidence["next_update"])
        # A false timestamp from an unauthenticated CRL is not a signed diagnostic.
        with self.assertRaises(InvalidSignature):
            validate_direct_crl(self.crl(expired=True,key=ec.generate_private_key(ec.SECP256R1())),self.signer,NOW,URL)

    def test_freshness_reasons_and_exclusive_end(self):
        day=dt.timedelta(days=1)
        for last,end,reason in ((NOW-day,None,"CRL nextUpdate missing"),
                                (NOW,NOW,"CRL invalid update interval"),
                                (NOW+day,NOW+2*day,"CRL thisUpdate in future"),
                                (NOW-day,NOW,"CRL nextUpdate expired")):
            with self.subTest(reason=reason),self.assertRaisesRegex(CrlFreshnessError,reason):
                require_freshness(b"fixture",last,end,NOW)
        require_freshness(b"fixture",NOW,NOW+day,NOW)

if __name__ == "__main__":
    unittest.main()

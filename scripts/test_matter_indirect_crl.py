"""Real signed synthetic X509 fixtures, not production Matter attestation."""
import datetime as dt
import unittest
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from matter_indirect_crl import review_delegated_target

NOW = dt.datetime(2026, 1, 1, tzinfo=dt.timezone.utc)
DIRECT = 'https://fixture.invalid/direct.crl'
INDIRECT = 'https://fixture.invalid/indirect.crl'


def name(s):
    return x509.Name([x509.NameAttribute(x509.NameOID.COMMON_NAME, s)])


def cert(subject, key, issuer, issuer_key, serial, ca=False, crl_sign=False, dp=None, dp_issuer=None):
    b = (x509.CertificateBuilder().subject_name(subject).issuer_name(issuer).public_key(key.public_key())
         .serial_number(serial).not_valid_before(NOW-dt.timedelta(days=1)).not_valid_after(NOW+dt.timedelta(days=1))
         .add_extension(x509.BasicConstraints(ca, 1 if ca else None), True)
         .add_extension(x509.KeyUsage(not ca, False, False, False, False, ca, crl_sign, False, False), True)
         .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()), False)
         .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(issuer_key.public_key()), False))
    if dp:
        b = b.add_extension(x509.CRLDistributionPoints([x509.DistributionPoint([x509.UniformResourceIdentifier(dp)], None, None,
             [x509.DirectoryName(dp_issuer)] if dp_issuer else None)]), False)
    return b.sign(issuer_key, hashes.SHA256())


def entry(serial, issuer=None, critical=True):
    b = x509.RevokedCertificateBuilder().serial_number(serial).revocation_date(NOW-dt.timedelta(minutes=2))
    if issuer is not None:
        b = b.add_extension(x509.CertificateIssuer([x509.DirectoryName(issuer)]), critical)
    return b.build()


def crl(signer, key, url, indirect=False, entries=(), expired=False, idp_url=None, delta=False):
    b = (x509.CertificateRevocationListBuilder().issuer_name(signer.subject)
         .last_update(NOW-dt.timedelta(hours=1)).next_update(NOW+dt.timedelta(minutes=-1 if expired else 10))
         .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(key.public_key()), False)
         .add_extension(x509.CRLNumber(7), False))
    if indirect:
        b = b.add_extension(x509.IssuingDistributionPoint([x509.UniformResourceIdentifier(idp_url or url)], None,
             False, False, None, True, False), True)
    if delta:
        b = b.add_extension(x509.DeltaCRLIndicator(6), True)
    for e in entries:
        b = b.add_revoked_certificate(e)
    return b.sign(key, hashes.SHA256()).public_bytes(serialization.Encoding.DER)


class DelegationTests(unittest.TestCase):
    def setUp(self):
        self.a, self.s, self.t = [ec.generate_private_key(ec.SECP256R1()) for _ in range(3)]
        self.authority = cert(name('Issuer'), self.a, name('Issuer'), self.a, 1, ca=True, crl_sign=True)
        self.signer = cert(name('Delegated'), self.s, self.authority.subject, self.a, 2, crl_sign=True, dp=DIRECT)
        self.target = cert(name('Target'), self.t, self.authority.subject, self.a, 3, dp=INDIRECT, dp_issuer=self.signer.subject)
        self.direct = crl(self.authority, self.a, DIRECT)

    def review(self, entries=(), **kwargs):
        raw = kwargs.pop('raw', None) or crl(self.signer, self.s, INDIRECT, True, entries)
        return review_delegated_target(raw, kwargs.pop('signer', self.signer), self.authority,
            kwargs.pop('target', self.target), kwargs.pop('direct', self.direct), DIRECT, INDIRECT, NOW)

    def test_valid_unlisted_never_authorizes_commissioning(self):
        r = self.review()
        self.assertEqual('NOT_LISTED_IN_THIS_REVIEWED_POINT', r['target_status'])
        self.assertFalse(r['complete_dcl_coverage_verified'])
        self.assertFalse(r['commissioning_authorized'])

    def test_inherited_issuer_and_serial_collision(self):
        self.assertEqual('NOT_LISTED_IN_THIS_REVIEWED_POINT', self.review([entry(3)])['target_status'])
        self.assertEqual('LISTED', self.review([entry(9, self.authority.subject), entry(3)])['target_status'])
        self.assertEqual('LISTED', self.review([entry(3), entry(3, self.authority.subject)])['target_status'])

    def test_revoked_signer_rejected(self):
        with self.assertRaises(ValueError):
            self.review(direct=crl(self.authority, self.a, DIRECT, entries=[entry(2)]))

    def test_expired_wrong_distribution_delta_and_direct_masquerade(self):
        for raw in (crl(self.signer, self.s, INDIRECT, True, expired=True),
                    crl(self.signer, self.s, INDIRECT, True, idp_url=DIRECT),
                    crl(self.signer, self.s, INDIRECT, True, delta=True),
                    crl(self.signer, self.s, INDIRECT)):
            with self.subTest(raw_len=len(raw)), self.assertRaises(ValueError):
                self.review(raw=raw)

    def test_malformed_entry_and_duplicate_rejected(self):
        for entries in ([entry(3,self.authority.subject,False)], [entry(3,name('Other'))],
                        [entry(3,self.authority.subject),entry(3)]):
            with self.subTest(entries=len(entries)), self.assertRaises(ValueError):
                self.review(entries)

    def test_wrong_signer_and_missing_crl_issuer_rejected(self):
        wrong = cert(self.signer.subject,self.s,self.authority.subject,self.a,2,dp=DIRECT)
        with self.assertRaises(ValueError):
            self.review(signer=wrong)
        target = cert(self.target.subject,self.t,self.authority.subject,self.a,3,dp=INDIRECT)
        with self.assertRaises(ValueError):
            self.review(target=target)

    def test_tampered_signature_rejected(self):
        raw = bytearray(crl(self.signer,self.s,INDIRECT,True));raw[-1] ^= 1
        with self.assertRaises(Exception):
            self.review(raw=bytes(raw))

    def test_direct_revocation_of_target_never_overridden(self):
        r = self.review(direct=crl(self.authority,self.a,DIRECT,entries=[entry(3)]))
        self.assertEqual('LISTED',r['target_status'])

if __name__ == '__main__':
    unittest.main()

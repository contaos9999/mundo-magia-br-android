import base64
import datetime as dt
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from fetch_matter_paa_snapshot import root_der, snapshot, CD_SUBJECT, CD_SKID

NOW = dt.datetime(2026, 1, 1, tzinfo=dt.timezone.utc)

def fixture():
    key = ec.generate_private_key(ec.SECP256R1())
    name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Synthetic PAA fixture")])
    skid = x509.SubjectKeyIdentifier.from_public_key(key.public_key())
    cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
            .serial_number(1).not_valid_before(NOW - dt.timedelta(days=1)).not_valid_after(NOW + dt.timedelta(days=1))
            .add_extension(skid, False).add_extension(x509.BasicConstraints(ca=True, path_length=1), True)
            .add_extension(x509.KeyUsage(False, False, False, False, False, True, True, None, None), True)
            .sign(key, hashes.SHA256()))
    row = {"subject": base64.b64encode(name.public_bytes()).decode(), "subjectKeyId": ":".join(f"{b:02X}" for b in skid.digest)}
    return row, cert.public_bytes(serialization.Encoding.PEM).decode()

class SnapshotTest(unittest.TestCase):
    def test_validates_actual_x509_and_dcl_identity(self):
        row, pem = fixture()
        self.assertTrue(root_der(row, pem, NOW))
        with self.assertRaises(ValueError):
            root_der(dict(row, subjectKeyId="00:" * 19 + "00"), pem, NOW)
        with self.assertRaises(ValueError):
            root_der(row, pem + pem, NOW)
        with self.assertRaises(ValueError):
            root_der(row, pem, NOW + dt.timedelta(days=2))

    def test_pages_and_artifact_hashes_no_commissioning_claim(self):
        row, pem = fixture()
        calls = []
        def fetch(path):
            calls.append(path)
            if path == "/dcl/pki/root-certificates":
                return {"approvedRootCertificates": {"certs": [{"subject": CD_SUBJECT, "subjectKeyId": CD_SKID}]}, "pagination": {"next_key": "next"}}
            if path.startswith("/dcl/pki/root-certificates?"):
                return {"approvedRootCertificates": {"certs": [row]}, "pagination": {"next_key": None}}
            return {"approvedCertificates": {"certs": [{"pemCert": pem}]}}
        with tempfile.TemporaryDirectory() as temp:
            out = Path(temp) / "snapshot"
            snapshot(out, fetch, NOW)
            obj = json.loads((out / "snapshot.json").read_text())
            self.assertEqual(len(calls), 3)
            self.assertEqual(len(obj["roots"]), 1)
            entry = obj["roots"][0]
            self.assertEqual(hashlib.sha256((out / entry["file"]).read_bytes()).hexdigest(), entry["sha256"])
            self.assertFalse(obj["commissioning_authorized"])
            self.assertFalse(obj["revocation_checked"])

if __name__ == "__main__":
    unittest.main()

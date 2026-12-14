import base64
import datetime as dt
import json
import tempfile
from pathlib import Path
import unittest

from cryptography import x509
from cryptography.hazmat.primitives import serialization
from fetch_matter_cd_snapshot import REFERENCE, load_root, signer_der, collect

NOW = dt.datetime(2026,1,1,tzinfo=dt.timezone.utc)

class CdTest(unittest.TestCase):
    def test_real_upstream_reference_chain_and_wrong_identity(self):
        root = load_root(NOW)
        ref = json.loads(REFERENCE.read_text())
        der = base64.b64decode(ref["example_signer_der_b64"],validate=True)
        cert = x509.load_der_x509_certificate(der)
        skid = cert.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest
        row = {"subject":base64.b64encode(cert.subject.public_bytes()).decode(),
               "subjectKeyId":":".join(f"{b:02X}" for b in skid)}
        self.assertEqual(signer_der(row,cert,root,NOW),der)
        with self.assertRaises(ValueError):
            signer_der(dict(row,subjectKeyId="00:"*19+"00"),cert,root,NOW)
        with self.assertRaises(ValueError):
            signer_der(row,root,root,NOW)
        with self.assertRaises(ValueError):
            signer_der(row,cert,root,dt.datetime(2100,1,1,tzinfo=dt.timezone.utc))
        def fetch(path):
            if path.startswith("/dcl/pki/child-certificates/"):
                return {"childCertificates":{"certIds":[row]}}
            return {"approvedCertificates":{"certs":[{"pemCert":cert.public_bytes(serialization.Encoding.PEM).decode()}]}}
        with tempfile.TemporaryDirectory() as tmp:
            out = Path(tmp)/"cd"
            collect(out,fetch,NOW)
            m=json.loads((out/"cd-review.json").read_text())
            self.assertEqual(len(m["signers"]),1)
            self.assertFalse(m["commissioning_authorized"])
            self.assertFalse(m["revocation_checked"])

if __name__=="__main__":
    unittest.main()

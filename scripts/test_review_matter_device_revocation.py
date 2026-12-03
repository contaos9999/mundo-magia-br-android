import datetime as dt
import hashlib
import json
from pathlib import Path
import tempfile
import unittest

from cryptography import x509
from cryptography.hazmat.primitives import hashes,serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from audit_matter_revocation_signers import VID,PID,skid
from review_matter_device_revocation import review_device
from test_matter_crl_validation import NOW

class DeviceReviewTest(unittest.TestCase):
    def setUp(self):
        tmp=tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.root=Path(tmp.name)
        self.paa_dir=self.root/"paa"
        self.points_dir=self.root/"points"
        self.crl_dir=self.root/"crl"
        for d in (self.paa_dir/"paa",self.points_dir,self.crl_dir):
            d.mkdir(parents=True)
        self.paa_key=ec.generate_private_key(ec.SECP256R1())
        self.pai_key=ec.generate_private_key(ec.SECP256R1())
        self.dac_key=ec.generate_private_key(ec.SECP256R1())
        self.paa=self.cert("root",self.paa_key,None,self.paa_key,1,1)
        self.pai=self.cert("issuer",self.pai_key,self.paa,self.paa_key,2,0,0x1234)
        self.dac=self.cert("device",self.dac_key,self.pai,self.pai_key,3,None,0x1234,7)
        self.rows=[self.point(self.paa,True,0,"https://example.invalid/paa"),
                   self.point(self.pai,False,0x1234,"https://example.invalid/pai"),
                   self.point(self.pai,False,0x1234,"https://example.invalid/unrelated")]
        # Third record belongs to a different issuer, so cannot establish or deny coverage for this device.
        self.rows[2]["issuerSubjectKeyID"]="AA"*20
        raw=self.paa.public_bytes(serialization.Encoding.DER)
        rootfile="paa/"+skid(self.paa).hex()+".der"
        (self.paa_dir/rootfile).write_bytes(raw)
        (self.paa_dir/"snapshot.json").write_text(json.dumps({"source":"https://on.dcl.csa-iot.org","observed_at":NOW.isoformat(),"roots":[{"file":rootfile,"skid":skid(self.paa).hex(),"sha256":hashlib.sha256(raw).hexdigest()}]}))
        points=json.dumps(self.rows).encode()
        self.digest=hashlib.sha256(points).hexdigest()
        (self.points_dir/"revocation-points.json").write_bytes(points)
        (self.points_dir/"review.json").write_text(json.dumps({"source":"https://on.dcl.csa-iot.org","observed_at":NOW.isoformat(),"sha256":self.digest,"points":3}))
    def cert(self,name,key,issuer,issuer_key,serial,pathlen,vid=None,pid=None):
        attrs=[x509.NameAttribute(NameOID.COMMON_NAME,name)]
        if vid is not None:attrs.append(x509.NameAttribute(VID,f"{vid:04X}"))
        if pid is not None:attrs.append(x509.NameAttribute(PID,f"{pid:04X}"))
        subject=x509.Name(attrs)
        ca=pathlen is not None
        return (x509.CertificateBuilder().subject_name(subject).issuer_name(issuer.subject if issuer else subject)
                .public_key(key.public_key()).serial_number(serial)
                .not_valid_before(NOW-dt.timedelta(days=3)).not_valid_after(NOW+dt.timedelta(days=3))
                .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()),False)
                .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(issuer_key.public_key()),False)
                .add_extension(x509.BasicConstraints(ca,pathlen),True)
                .add_extension(x509.KeyUsage(not ca,False,False,False,False,ca,ca,None,None),True)
                .sign(issuer_key,hashes.SHA256()))
    def point(self,issuer,is_paa,vid,url):
        return {"revocationType":1,"isPAA":is_paa,"issuerSubjectKeyID":skid(issuer).hex().upper(),"vid":vid,"pid":0,
                "crlSignerCertificate":issuer.public_bytes(serialization.Encoding.PEM).decode(),"crlSignerDelegator":"",
                "dataURL":url,"dataDigest":"","dataFileSize":"0","dataDigestType":0}
    def crl(self,issuer,key,serial,expired):
        builder=(x509.CertificateRevocationListBuilder().issuer_name(issuer.subject)
                 .last_update(NOW-dt.timedelta(days=2)).next_update(NOW+dt.timedelta(days=-1 if expired else 1))
                 .add_extension(x509.AuthorityKeyIdentifier.from_issuer_public_key(key.public_key()),False)
                 .add_extension(x509.CRLNumber(1),False))
        if serial is not None:
            builder=builder.add_revoked_certificate(x509.RevokedCertificateBuilder().serial_number(serial)
                        .revocation_date(NOW-dt.timedelta(days=1)).build())
        return builder.sign(key,hashes.SHA256()).public_bytes(serialization.Encoding.DER)
    def batch(self,pai_revoked=False,dac_revoked=False,expired=False,omit=False,alter=False):
        results=[]
        for i,issuer,key,serial in ((0,self.paa,self.paa_key,2 if pai_revoked else None),
                                    (1,self.pai,self.pai_key,3 if dac_revoked else None)):
            if omit and i==1:continue
            raw=self.crl(issuer,key,serial,expired and i==1)
            (self.crl_dir/f"{i}.crl").write_bytes(raw if not (alter and i==1) else b"corrupt")
            results.append({"index":i,"state":"DIRECT_CRL_VERIFIED_FOR_REVIEW","file":f"{i}.crl","sha256":hashlib.sha256(raw).hexdigest(),
                            "url_sha256":hashlib.sha256(self.rows[i]["dataURL"].encode()).hexdigest()})
        (self.crl_dir/"pilot.json").write_text(json.dumps({"source_points_sha256":self.digest,"observed_at":NOW.isoformat(),"points_total":3,"points":results}))
    def result(self,dac=None):
        result=review_device(dac or self.dac,self.pai,self.paa_dir,self.points_dir,self.crl_dir,NOW)
        self.assertFalse(result["device_attestation_verified"])
        self.assertFalse(result["commissioning_authorized"])
        return result
    def test_device_specific_coverage_requires_only_its_issuers(self):
        self.batch()
        result=self.result()
        self.assertTrue(result["direct_crl_coverage_for_this_chain"])
        self.assertEqual((result["paa_points_required"],result["pai_points_required"]),(1,1))
    def test_reject_revoked_dac_and_pai(self):
        for options,field in (({"pai_revoked":True},"pai_status"),({"dac_revoked":True},"dac_status")):
            self.batch(**options)
            result=self.result()
            self.assertFalse(result["direct_crl_coverage_for_this_chain"])
            self.assertEqual(result[field],"REVOKED_IN_REVIEWED_CRL")
    def test_unavailable_expired_or_modified_crl_is_inconclusive(self):
        for options in ({"expired":True},{"omit":True},{"alter":True}):
            self.batch(**options)
            result=self.result()
            self.assertFalse(result["direct_crl_coverage_for_this_chain"])
            self.assertEqual(result["dac_status"],"INCONCLUSIVE_MISSING_CRL")
    def test_device_vid_mismatch_and_wrong_signing_key(self):
        self.batch()
        wrong=self.cert("wrong",self.dac_key,self.pai,self.pai_key,4,None,0x9999,7)
        with self.assertRaisesRegex(ValueError,"VID mismatch"):
            self.result(wrong)
        wrong=self.cert("wrong",self.dac_key,self.pai,self.paa_key,4,None,0x1234,7)
        with self.assertRaises(ValueError):
            self.result(wrong)

if __name__=="__main__":
    unittest.main()

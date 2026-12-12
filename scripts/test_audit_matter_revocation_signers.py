import datetime as dt
import base64
import unittest
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from audit_matter_revocation_signers import verify_root, verify, decode_certificate
NOW=dt.datetime(2026,1,1,tzinfo=dt.timezone.utc)
class RootTest(unittest.TestCase):
    def cert(self, name, key, issuer, sign, serial, authority=None):
        b=(x509.CertificateBuilder().subject_name(name).issuer_name(issuer).public_key(key.public_key())
           .serial_number(serial).not_valid_before(NOW-dt.timedelta(days=1)).not_valid_after(NOW+dt.timedelta(days=1))
           .add_extension(x509.SubjectKeyIdentifier.from_public_key(key.public_key()),False)
           .add_extension(x509.BasicConstraints(True,1),True)
           .add_extension(x509.KeyUsage(False,False,False,False,False,True,True,None,None),True))
        if authority is not None:
            b=b.add_extension(x509.AuthorityKeyIdentifier(authority,None,None),False)
        return b.sign(sign,hashes.SHA256())
    def test_self_signed_root_without_akid_and_child_requires_akid(self):
        key=ec.generate_private_key(ec.SECP256R1())
        name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Synthetic root")])
        root=self.cert(name,key,name,key,1)
        verify_root(root,NOW)
        wrong=self.cert(name,key,name,key,2,b"x"*20)
        with self.assertRaises(ValueError):
            verify_root(wrong,NOW)
        child_key=ec.generate_private_key(ec.SECP256R1())
        child_name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Synthetic child")])
        child=self.cert(child_name,child_key,name,key,3)
        with self.assertRaises(x509.ExtensionNotFound):
            verify(child,root,NOW)
        skid=root.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest
        verify(self.cert(child_name,child_key,name,key,4,skid),root,NOW)
    def test_strict_envelope_normalizes_whitespace_not_der(self):
        key=ec.generate_private_key(ec.SECP256R1())
        name=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,"Synthetic root")])
        cert=self.cert(name,key,name,key,1)
        der=cert.public_bytes(serialization.Encoding.DER)
        body=base64.b64encode(der).decode("ascii")
        pem="-----BEGIN CERTIFICATE-----\n\n"+"\n\n ".join(body[i:i+61] for i in range(0,len(body),61))+"\n-----END CERTIFICATE-----"
        self.assertEqual(decode_certificate(pem).public_bytes(serialization.Encoding.DER),der)
        verify_root(decode_certificate(pem),NOW)
        for bad in (pem+pem,pem.replace(body[:61],body[:61]+"!"),"junk"+pem):
            with self.assertRaises(ValueError):
                decode_certificate(bad)
        with self.assertRaises(ValueError):
            decode_certificate("-----BEGIN CERTIFICATE-----\n"+base64.b64encode(der+b"junk").decode("ascii")+"\n-----END CERTIFICATE-----")
if __name__=="__main__":
    unittest.main()

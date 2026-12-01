import datetime as dt
import unittest
from cryptography import x509
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import NameOID
from audit_matter_revocation_signers import verify_root, verify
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
if __name__=="__main__":
    unittest.main()

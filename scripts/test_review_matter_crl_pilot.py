import ssl
import unittest
from matter_crl_tls import crl_tls_context
from review_matter_crl_pilot import destination,select,all_points,reason,select_issuers
class PilotTest(unittest.TestCase):
    def test_explicit_minimum_version_and_peer_verification(self):
        context = crl_tls_context()
        self.assertEqual(context.minimum_version, ssl.TLSVersion.TLSv1_2)
        self.assertEqual(context.verify_mode, ssl.CERT_REQUIRED)
        self.assertTrue(context.check_hostname)
        self.assertEqual(context.maximum_version, ssl.TLSVersion.MAXIMUM_SUPPORTED)

    def test_only_reviewed_public_endpoint_syntax(self):
        self.assertEqual(destination("http://crl.matter.webpki.net/a.crl").hostname,"crl.matter.webpki.net")
        for url in ("file:///etc/passwd","http://127.0.0.1/a","http://crl.matter.webpki.net:22/a",
                    "https://crl.matter.webpki.net@localhost/a","https://crl.matter.webpki.net//evil","https://crl.matter.webpki.net/a#x"):
            with self.subTest(url=url),self.assertRaises(ValueError):
                destination(url)
    def test_paa_and_one_direct_pai_per_host(self):
        rows=[{"isPAA":True,"dataURL":"http://crl.matter.webpki.net/root"},
              {"isPAA":False,"dataURL":"http://crl.matter.webpki.net/a"},
              {"isPAA":False,"dataURL":"http://crl.matter.webpki.net/b"},
              {"isPAA":False,"dataURL":"http://crl.dscmatter.com/c"}]
        audit=[{"state":"SIGNER_CHAIN_VERIFIED","delegated":False} for _ in rows]
        audit[3]["delegated"]=True
        self.assertEqual(select(rows,audit),[0,1])
    def test_all_points_once_and_host_interleaving(self):
        rows=[{"isPAA":False,"dataURL":"http://crl.matter.webpki.net/a"},
              {"isPAA":False,"dataURL":"http://crl.matter.webpki.net/b"},
              {"isPAA":True,"dataURL":"http://crl.dscmatter.com/root"},
              {"isPAA":False,"dataURL":"http://crl.dscmatter.com/c"},
              {"isPAA":False,"dataURL":"http://unknown.invalid/d"}]
        self.assertEqual(all_points(rows),[2,0,3,4,1])
        self.assertEqual(reason(ValueError("HTTP status 404")),"HTTP status 404")
        self.assertEqual(reason(ValueError("private details")),"ValueError")
    def test_targeted_issuer_selection_preserves_distinct_records_and_skips_other_issuers(self):
        a="AA"*20
        b="BB"*20
        rows=[{"isPAA":True,"dataURL":"http://crl.matter.webpki.net/root","issuerSubjectKeyID":a},
              {"isPAA":False,"dataURL":"http://crl.matter.webpki.net/shared","issuerSubjectKeyID":b},
              {"isPAA":False,"dataURL":"http://crl.matter.webpki.net/shared","issuerSubjectKeyID":":".join(["BB"]*20)},
              {"isPAA":False,"dataURL":"http://crl.dscmatter.com/other","issuerSubjectKeyID":"CC"*20}]
        self.assertEqual(select_issuers(rows,[a.lower(),b]),[0,1,2])
        self.assertEqual(select_issuers(rows,[b]),[1,2])
        self.assertEqual(select_issuers(rows,["DD"*20]),[])
        for invalid in ([],["invalid"],[a,b,"CC"*20],[":".join(["AA"]*20)]):
            with self.assertRaises(ValueError):
                select_issuers(rows,invalid)
if __name__=="__main__":
    unittest.main()

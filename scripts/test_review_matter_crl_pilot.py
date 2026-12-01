import unittest
from review_matter_crl_pilot import destination,select,all_points,reason
class PilotTest(unittest.TestCase):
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
if __name__=="__main__":
    unittest.main()

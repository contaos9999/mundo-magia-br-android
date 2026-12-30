import unittest
from audit_pin_openssl import review
from security_osv import scan, query_batch
from verify_pin_kdf import UPSTREAM_COMMIT
class OsvTest(unittest.TestCase):
    def test_pagination_and_findings(self):
        calls=[]
        def fake(queries):
            calls.append(queries)
            if len(calls)==1:
                return {"results":[{"vulns":[{"id":"TEST-1"}],"next_page_token":"next"},{}]}
            self.assertEqual("next",queries[0]["page_token"])
            return {"results":[{"vulns":[{"id":"TEST-2"}]}]}
        rows=[{"name":"test:one","version":"1.0","configurations":["runtime"]},{"name":"test:two","version":"2.0","configurations":["runtime"]}]
        report=scan({"schema":1,"packages":rows},fake)
        self.assertEqual(2,report["scannedPackages"])
        self.assertEqual(["TEST-1","TEST-2"],report["findings"][0]["vulnerabilityIds"])
        self.assertEqual(1,len(report["findings"]))
    def test_incomplete_result_is_error(self):
        with self.assertRaises(ValueError):
            query_batch([{"version":"1"}],lambda q:{"results":[]})
    def test_repeating_page_is_error(self):
        with self.assertRaises(ValueError):
            query_batch([{"version":"1"}],lambda q:{"results":[{"next_page_token":"same"}]})
    def test_accepted_openssl_finding_is_exact_and_expires(self):
        cve="CVE-2026-72896"
        blocking,accepted=review([cve],UPSTREAM_COMMIT,lambda tag:False)
        self.assertEqual(([],[cve]),(blocking,[a["id"] for a in accepted]))
        self.assertEqual([cve],review([cve],UPSTREAM_COMMIT,lambda tag:tag=="openssl-3.5.11")[0])
        self.assertEqual([cve],review([cve],"0"*40,lambda tag:False)[0])
        self.assertEqual(["CVE-2026-99999"],review(["CVE-2026-99999",cve],UPSTREAM_COMMIT,lambda tag:False)[0])
        def offline(tag): raise OSError("offline")
        with self.assertRaises(OSError): review([cve],UPSTREAM_COMMIT,offline)
if __name__=="__main__": unittest.main()

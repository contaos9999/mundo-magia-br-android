import unittest
from security_osv import scan, query_batch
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
if __name__=="__main__": unittest.main()

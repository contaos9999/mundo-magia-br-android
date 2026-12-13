#!/usr/bin/env python3
import copy
import unittest
from probe_p02_app_auth import authenticate, APP_ID, INSTALLATION_ID, PERMISSIONS, REPO

class AppAuthProbeTest(unittest.TestCase):
    def test_exact_installation_read_only_probe(self):
        seen=[]
        def request(path, token, payload=None):
            seen.append(path)
            return copy.deepcopy(rows[path])
        rows = fixtures()
        result=authenticate("synthetic-app-jwt", request)
        self.assertTrue(result["authenticated"])
        self.assertEqual(len(seen),5)
        self.assertFalse(any("check-runs" in path for path in seen))
        self.assertNotIn("token",result)
    def test_wrong_installation_refuses_token(self):
        rows=fixtures()
        rows[f"/repos/{REPO}/installation"]["id"]+=1
        with self.assertRaises(ValueError):
            authenticate("synthetic",lambda p,t,payload=None:rows[p])
    def test_excess_permission_and_repository_are_rejected(self):
        for target,field,value in (
            (f"/repos/{REPO}/installation","permissions",{**PERMISSIONS,"administration":"write"}),
            ("/installation/repositories?per_page=2","total_count",2)):
            rows=fixtures()
            rows[target][field]=value
            with self.assertRaises(ValueError):
                authenticate("synthetic",lambda p,t,payload=None:rows[p])

def fixtures():
    return {
      "/app":{"id":APP_ID,"slug":"mmbr-receipt-verification","public":False,"owner":{"login":"contaos9999"}},
      f"/repos/{REPO}/installation":{"id":INSTALLATION_ID,"app_id":APP_ID,"repository_selection":"selected","permissions":dict(PERMISSIONS)},
      f"/app/installations/{INSTALLATION_ID}/access_tokens":{"token":"synthetic-installation-token","permissions":dict(PERMISSIONS)},
      "/installation/repositories?per_page=2":{"total_count":1,"repositories":[{"full_name":REPO}]},
      f"/repos/{REPO}":{"full_name":REPO,"private":False},
    }

if __name__=="__main__":
    unittest.main()

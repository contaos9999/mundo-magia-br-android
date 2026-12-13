#!/usr/bin/env python3
"""Synthetic contract tests; no network and no secrets."""
import copy
from pathlib import Path
import sys
import unittest
sys.path.insert(0,str(Path(__file__).resolve().parent))
from probe_p02_app_auth import authenticate, APP_ID, INSTALLATION_ID, PERMISSIONS, SLUG, REPO

def fixture():
    return {"/app":{"id":APP_ID,"slug":SLUG,"owner":{"login":REPO.split("/")[0]},"public":False},
      f"/repos/{REPO}/installation":{"id":INSTALLATION_ID,"app_id":APP_ID,"repository_selection":"selected","suspended_at":None,"permissions":dict(PERMISSIONS)},
      f"/app/installations/{INSTALLATION_ID}/access_tokens":{"token":"synthetic","permissions":dict(PERMISSIONS)},
      "/installation/repositories?per_page=2":{"total_count":1,"repositories":[{"full_name":REPO}]},
      f"/repos/{REPO}":{"full_name":REPO,"private":False}}
def probe(rows):
    def request(path,token,payload=None):
        if path.endswith("/access_tokens"):
            assert payload == {"permissions":PERMISSIONS}
        return copy.deepcopy(rows[path])
    return authenticate("synthetic",request)

class Contract(unittest.TestCase):
    def test_private_reported(self):
        self.assertEqual(probe(fixture())["app_visibility"],"private_confirmed")
    def test_visibility_absent_not_inferred(self):
        rows=fixture(); del rows["/app"]["public"]
        self.assertEqual(probe(rows)["app_visibility"],"not_reported")
    def test_public_rejected(self):
        rows=fixture(); rows["/app"]["public"]=True
        with self.assertRaises(ValueError): probe(rows)
    def test_null_visibility_rejected(self):
        rows=fixture(); rows["/app"]["public"]=None
        with self.assertRaises(ValueError): probe(rows)
    def test_wrong_app_rejected(self):
        rows=fixture(); rows["/app"]["id"]+=1
        with self.assertRaises(ValueError): probe(rows)
    def test_installation_permissions_rejected(self):
        rows=fixture(); rows[f"/repos/{REPO}/installation"]["permissions"]["contents"]="write"
        with self.assertRaises(ValueError): probe(rows)
    def test_extra_repo_rejected(self):
        rows=fixture(); rows["/installation/repositories?per_page=2"]["total_count"]=2
        with self.assertRaises(ValueError): probe(rows)
    def test_token_permissions_rejected(self):
        rows=fixture(); rows[f"/app/installations/{INSTALLATION_ID}/access_tokens"]["permissions"]["contents"]="write"
        with self.assertRaises(ValueError): probe(rows)
    def test_missing_required_identity_rejected(self):
        rows=fixture(); del rows["/app"]["slug"]
        with self.assertRaises(KeyError): probe(rows)

if __name__=="__main__": unittest.main()

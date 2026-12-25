"""Fixtures plus the read-only audit of the original, not a material test."""
import copy
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import urllib.request
import private_media_receipt as media
import ci_private_media_equivalence as eq
from ci_specialized_reference import reference
from ci_selective_evidence import api_recipe, native_recipe, API_WORKFLOW, NATIVE_WORKFLOW
from ci_incremental import context
from fetch_case_evidence import client

class Tests(unittest.TestCase):
    def test_only_regular_exact_control_paths(self):
        old="100644 blob "+"1"*40
        new="100644 blob "+"2"*40
        p="scripts/ci_incremental.py"
        self.assertEqual(eq.project_delta({p:old},{p:new}),[{"path":p,"before":old,"after":new}])
        for a,b in [({"app/src/main/X.kt":old},{"app/src/main/X.kt":new}),
                    ({p:old},{p:"120000 blob "+"2"*40}),({p:old},{})]:
            with self.assertRaises(ValueError):
                eq.project_delta(a,b)
    def test_tampered_and_wrong_target_rejected(self):
        raw=media.canonical({"historical":{},"authorization":{}})+b"\n"
        with self.assertRaises(ValueError): media.verify(raw,b"", "a"*40,"b"*40,"c"*40,"a"*40)
        with patch.object(eq,"source_verified",return_value={"schema":2}), \
             patch.object(media,"verify_envelope",return_value={"head":"d"*40}), \
             patch.object(eq,"authorization",return_value={"head":"a"*40}):
            with self.assertRaises(ValueError):
                eq.verify_historical(raw,b"","a"*40,"b"*40,"c"*40,"a"*40,{"head":"a"*40})
    def test_signed_equivalence_requires_second_signature_and_exact_review(self):
        head,base,tree="a"*40,"b"*40,"c"*40
        with tempfile.TemporaryDirectory() as tmp:
            key=Path(tmp)/"key.pem"
            subprocess.run(["openssl","genpkey","-algorithm","ED25519","-out",str(key)],check=True,capture_output=True)
            pem=media.pub_from_private(key)
            approved={"producer":media.fingerprint(pem),"head":head,"review":eq.review_identity(head,base,tree,123)}
            original={"schema":2,"head":eq.SOURCE_HEAD}
            outer={"historical":{},"authorization":json.loads(media.sign(approved,key))}
            raw=media.canonical(outer)+b"\n"
            with patch.object(eq,"source_verified",return_value=original), \
                 patch.object(eq,"authorization",return_value=approved):
                self.assertEqual(media.verify(raw,pem,head,base,tree,head,{"head":head}),original)
                broken=copy.deepcopy(outer)
                broken["authorization"]["receipt"]["head"]="d"*40
                with self.assertRaises(ValueError):
                    media.verify(media.canonical(broken)+b"\n",pem,head,base,tree,head,{"head":head})
                with self.assertRaises(ValueError):
                    media.verify(raw,pem,head,base,tree,"d"*40,{"head":head})
    def test_review_requires_the_reviewer_application_and_exact_scope(self):
        import datetime, verify_ai_review as ai, verdict_ledger as ledger
        head,base,tree="a"*40,"b"*40,"c"*40
        now=datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")
        body=ai.header(eq.review_binding(head,base,tree))+"\n\nchecks:\n- delta\nfindings:\n- minor: none\n"
        valid={"id":123,"user":{"id":ai.OWNER_ID},"performed_via_github_app":{"id":ai.REVIEWER_APP_ID},
               "issue_url":f"https://api.github.com/repos/{eq.REPO}/issues/2",
               "created_at":now,"updated_at":now,"body":body}
        for item,good in ((valid,True),(dict(valid,body="APROVADO"),False),
                          (dict(valid,performed_via_github_app={"id":ai.IMPLEMENTER_APP_ID}),False),
                          (dict(valid,performed_via_github_app=None,user={"id":180300690}),False),
                          (dict(valid,body=body.replace(head,"d"*40)),False)):
            history=ledger.append([],[ledger.record(item,"created")])
            with patch("ci_private_media_equivalence.subprocess.check_output",
                       return_value=json.dumps([item]).encode()), \
                 patch.object(ledger,"load",return_value=(history,"sha")):
                if good:
                    self.assertEqual(eq.check_review(head,base,tree,123)["appId"],ai.REVIEWER_APP_ID)
                else:
                    with self.assertRaises(ValueError):
                        eq.check_review(head,base,tree,123)
    def test_main_push_exact_merge_only(self):
        head,base,pr="a"*40,"b"*40,"c"*40
        event={"repository":{"id":1476775999,"full_name":eq.REPO},"ref":"refs/heads/main",
               "after":head,"before":base,"forced":False,"deleted":False}
        def git_stub(*args):
            if args==("rev-parse","HEAD"): return head.encode()
            if args==("rev-list","--parents","-n","1","HEAD"): return f"{head} {base} {pr}".encode()
            return b"same-tree"
        with tempfile.TemporaryDirectory() as tmp:
            p=Path(tmp)/"event.json"
            env={"GITHUB_REPOSITORY":eq.REPO,"GITHUB_REPOSITORY_ID":"1476775999","GITHUB_EVENT_NAME":"push",
                 "GITHUB_EVENT_PATH":str(p),"GITHUB_REF":"refs/heads/main","GITHUB_SHA":head}
            with patch.dict(os.environ,env),patch("ci_incremental.git",side_effect=git_stub), \
                 patch("ci_incremental.is_ancestor",return_value=True):
                p.write_text(json.dumps(event))
                self.assertEqual(context(routine=True),(0,"main","main",head,base))
                self.assertIsNone(context())
                for change in ({"forced":True},{"before":"d"*40},{"after":"d"*40}):
                    p.write_text(json.dumps(dict(event,**change)))
                    self.assertIsNone(context(routine=True))
    @unittest.skipUnless(os.getenv("MMB_CI_EQUIVALENCE_LIVE")=="true","read-only staging audit")
    def test_real_candidate_and_original_specialized(self):
        head=subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip()
        base=os.environ["MMB_SELECTIVE_PARENT"]
        tree=eq.oid(head)
        self.assertTrue(eq.validate_delta(head,base,tree))
        for path,recipe in ((API_WORKFLOW,api_recipe),(NATIVE_WORKFLOW,native_recipe)):
            old=subprocess.check_output(["git","show",base+":"+path],text=True)
            self.assertEqual(recipe(old),recipe(Path(path).read_text()))
        old=json.loads(os.environ["MMB_OPENCASTER_RECEIPT_POLICY"])
        pem=os.environ["MMB_PRIVATE_MEDIA_PRODUCER_PEM"].encode("ascii")
        policy={**old,"head":head,"base":base,"tree":tree}
        url=f"https://raw.githubusercontent.com/{eq.REPO}/refs/heads/staging/mmbr-media-receipts/{eq.SOURCE_HEAD}-{eq.SOURCE_BASE}.json"
        with urllib.request.urlopen(url,timeout=20) as source:
            raw=source.read(media.MAX_BYTES+1)
        result=eq.source_verified(raw,pem,policy)
        self.assertEqual(result["head"],eq.SOURCE_HEAD)
        auth=eq.authorization(head,base,tree,policy)
        self.assertFalse(auth["new_material_pass"])
        print("ORIGINAL_PRIVATE_SIGNATURE_AUTHENTICATED; TARGET_UNSIGNED_EQUIVALENCE_VALIDATED")
        if os.getenv("MMB_CI_EQUIVALENCE_ONLY")=="true":
            return
        get=client(eq.REPO,os.environ["GH_TOKEN"])
        ctx=(0,"staging/ci-impact-material-root-cause-20261214","main",head,base)
        for lab in ("offline-narration","historical-upgrade","matter-android-sdk"):
            with self.subTest(lab=lab):
                proof=reference(get,lab,ctx)
                self.assertFalse(proof["material_pass"])
                print("AUTHENTICATED_SPECIALIZED_REFERENCE",lab,proof["source_run"])
if __name__=="__main__":
    unittest.main()

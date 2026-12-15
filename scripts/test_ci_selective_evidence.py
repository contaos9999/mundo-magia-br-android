"""Offline checks for material recipe projection and original-source identity."""
import os
from pathlib import Path
import subprocess
import unittest
from unittest.mock import patch
from ci_selective_evidence import (api_recipe, native_recipe, equivalent, verified_repo,
                                   passed_step, strip_route_condition, API_WORKFLOW,
                                   NATIVE_WORKFLOW, REPO, REPO_ID, API_STEP)

class Tests(unittest.TestCase):
    def test_current_recipes_and_material_changes(self):
        android = Path(API_WORKFLOW).read_text()
        linux = Path(NATIVE_WORKFLOW).read_text()
        self.assertTrue(api_recipe(android))
        self.assertTrue(native_recipe(linux))
        self.assertNotEqual(api_recipe(android), api_recipe(android.replace(
            "bash scripts/run_android_instrumented.sh", "echo skipped")))
        self.assertNotEqual(native_recipe(linux), native_recipe(linux.replace(
            "sleep 12", "sleep 1")))
    def test_projection_of_parent(self):
        ref = os.getenv("MMB_SELECTIVE_PARENT")
        if not ref:
            self.skipTest("staging parent only")
        for workflow, recipe in ((API_WORKFLOW, api_recipe), (NATIVE_WORKFLOW, native_recipe)):
            old = subprocess.check_output(["git", "show", ref+":"+workflow], text=True)
            self.assertEqual(recipe(old), recipe(Path(workflow).read_text()))
    def test_repo_identity(self):
        repo = {"id": REPO_ID, "full_name": REPO}
        run = {"path": API_WORKFLOW, "event": "pull_request", "repository": repo,
               "head_repository": repo, "head_sha": "a"*40}
        self.assertTrue(verified_repo(run, API_WORKFLOW))
        for key, value in (("head_repository", {"id": 1, "full_name": REPO}),
                           ("event", "push"), ("path", NATIVE_WORKFLOW)):
            self.assertFalse(verified_repo(dict(run, **{key: value}), API_WORKFLOW))
    def test_no_reuse_chain(self):
        for conclusion in ("skipped", "failure", None):
            self.assertFalse(passed_step({"steps":[{"name":API_STEP,"conclusion":conclusion}]}, API_STEP))
        self.assertTrue(passed_step({"steps":[{"name":API_STEP,"conclusion":"success"}]}, API_STEP))
    def test_exact_control_paths(self):
        with patch("ci_selective_evidence.is_ancestor",return_value=True), \
             patch("ci_selective_evidence.git",return_value=Path(API_WORKFLOW).read_bytes()), \
             patch("ci_selective_evidence.changes",return_value={"app/src/main/Unknown.kt"}):
            self.assertFalse(equivalent("a"*40,"b"*40,API_WORKFLOW))

    @unittest.skipUnless(os.getenv("MMB_SELECTIVE_LIVE")=="true", "read-only staging audit")
    def test_live_merged_pr27_original_producers(self):
        import tempfile
        from fetch_case_evidence import client
        from ci_selective_evidence import original, latest_job
        head = subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip()
        ctx = (27, "staging/ci-impact-material-root-cause-20261214", "main",
               head, os.environ["MMB_SELECTIVE_PARENT"])
        get = client(REPO, os.environ["GH_TOKEN"])
        for rid, workflow, keys in (
                (49413881149, API_WORKFLOW, ("build",31,33,34,35)),
                (49413880969, NATIVE_WORKFLOW, ("v1.4.2.0","v1.6.1.0"))):
            if os.getenv("MMB_SELECTIVE_NATIVE_ONLY")=="true" and workflow!=NATIVE_WORKFLOW:
                continue
            run=get(f"actions/runs/{rid}")
            self.assertTrue(verified_repo(run, workflow))
            self.assertTrue(equivalent(run["head_sha"],head,workflow))
            for key in keys:
                with self.subTest(key=key), tempfile.TemporaryDirectory() as tmp:
                    if workflow == API_WORKFLOW:
                        name="build" if key=="build" else f"android-instrumented ({key})"
                    else:
                        from ci_selective_evidence import SDK
                        name=SDK[key][0]
                    job=latest_job(get,run,name)
                    self.assertIsNotNone(job)
                    proof=original(get,run,job,ctx,workflow,key,Path(tmp))
                    self.assertFalse(proof["new_material_pass"])
                    self.assertEqual(proof["run"],rid)
                    print("AUTHENTICATED ORIGINAL", key, proof["job"], proof["artifacts"])

if __name__ == "__main__":
    unittest.main()

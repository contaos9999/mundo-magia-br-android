import os
from pathlib import Path
import unittest
import json
import tempfile
from unittest.mock import patch
from ci_material_inputs import recipe, material_signature, native_signature, ALL_LABS, scoped_entry, F04_CONTRACT_EQUIVALENCE, F05_TOUCH_TARGET_EQUIVALENCE, F05_ESSENTIAL_EQUIVALENCE
from ci_incremental import nonimpact, lab_jobs, material_jobs, workflow_sources

PLAIN = """name: example
on:
  workflow_call:
permissions:
  contents: read
jobs:
  run:
    if: \u0024{{ github.event_name != 'push' }}
    runs-on: ubuntu-24.04
    steps:
      - run: echo test
"""
WRAPPED = PLAIN.replace("  run:\n", "  impact-scope:\n    runs-on: ubuntu-24.04\n  run:\n    needs: impact-scope\n").replace(
    "    if: \u0024{{ github.event_name != 'push' }}",
    "    if: \u0024{{ (github.event_name != 'push') && needs.impact-scope.result == 'success' && needs.impact-scope.outputs.run_lab == 'true' }}")
class Tests(unittest.TestCase):
    def test_projection_preserves_material_recipe(self):
        self.assertEqual(recipe(PLAIN,"offline-narration"),recipe(WRAPPED,"offline-narration"))
        for source in (PLAIN.replace("echo test","echo other"),
                       PLAIN.replace("ubuntu-24.04","ubuntu-22.04"),
                       PLAIN.replace("github.event_name != 'push'","false")):
            self.assertNotEqual(recipe(PLAIN,"offline-narration"),recipe(source,"offline-narration"))
    def test_real_transition_recipe_fingerprints(self):
        ref=os.getenv("MMB_MATERIAL_REFERENCE")
        if not ref:
            self.skipTest("only staging integration with actual parent")
        for lab in ALL_LABS:
            allow=lambda path:nonimpact(lab,[path])
            with self.subTest(lab=lab):
                self.assertEqual(material_signature(ref,lab,allow),
                                 material_signature("HEAD",lab,allow))
        from ci_incremental import NATIVE_INPUTS
        self.assertEqual(native_signature(ref,NATIVE_INPUTS),native_signature("HEAD",NATIVE_INPUTS))
    def test_combined_workflow_provenance_isolated(self):
        jobs=[{"name":"matter-android-sdk / package-and-load","conclusion":"failure"},
              {"name":"offline-narration / generate-and-verify","conclusion":"success"}]
        run={"path":".github/workflows/ci-specialized.yml"}
        self.assertTrue(material_jobs("offline-narration",lab_jobs(run,"offline-narration",jobs)))
        self.assertFalse(material_jobs("matter-android-sdk",lab_jobs(run,"matter-android-sdk",jobs)))
        self.assertIn(run["path"],workflow_sources("offline-narration"))
        self.assertNotIn(run["path"],workflow_sources("android"))
    def test_real_producer_route_on_staging(self):
        ref=os.getenv("MMB_AUDIT_REFERENCE")
        if not ref:
            self.skipTest("official read-only staging audit only")
        from ci_incremental import api, route, git, REPO
        runs=api("/actions/runs?head_sha="+ref+"&event=pull_request&per_page=100")["workflow_runs"]
        source=next(r for r in runs if r["path"]==".github/workflows/android.yml"
                    and r["head_sha"]==ref and r["conclusion"]=="success"
                    and r["head_repository"]["full_name"]==REPO)
        pr=next(p for p in source["pull_requests"] if p["head"]["ref"]==source["head_branch"])
        head=git("rev-parse","HEAD").decode().strip()
        ctx=(pr["number"],pr["head"]["ref"],pr["base"]["ref"],head,pr["base"]["sha"])
        # Actual GitHub API, jobs, digests and Git ancestry; explicit context
        # only for this staging audit, not a fabricated production PR event.
        with tempfile.TemporaryDirectory() as tmp, patch("ci_incremental.context",return_value=ctx), patch.dict(
                os.environ,{"GITHUB_OUTPUT":tmp+"/out","GITHUB_STEP_SUMMARY":tmp+"/summary"}):
            for lab in ALL_LABS:
                route(lab)
                d=json.loads(Path("ci-impact-decision.json").read_text())
                if lab=="offline-narration":
                    self.assertIn(d["mode"],{"NOT_EXECUTED_NO_IMPACT","DEFERRED_EXISTING"},d)
                else:
                    self.assertEqual(d["mode"],"NOT_EXECUTED_NO_IMPACT",d)
                self.assertFalse(d["material_pass"])
                if d["mode"]=="NOT_EXECUTED_NO_IMPACT":
                    self.assertEqual(len(d["material_sha256"]),64)
                    self.assertEqual(len(d["producer_checkout"]),40)
                else:
                    self.assertTrue(d["equivalent_active_runs"])
                Path("ci-impact-"+lab+".json").write_text(json.dumps(d,indent=2)+"\n")
    def test_exact_contract_transition_does_not_exempt_future_changes(self):
        for name,(old,new) in F04_CONTRACT_EQUIVALENCE.items():
            path=name.encode()
            old_meta=("100644 blob "+old).encode()
            new_meta=("100644 blob "+new).encode()
            for lab in ALL_LABS:
                self.assertEqual(scoped_entry(lab,name,new_meta,path)==scoped_entry(lab,name,old_meta,path),
                                 lab in {"security","historical-upgrade"})
                future=b"100644 blob "+b"0"*40
                self.assertEqual(scoped_entry(lab,name,future,path),future+b"\t"+path)
                changed_mode=("100755 blob "+new).encode()
                self.assertEqual(scoped_entry(lab,name,changed_mode,path),changed_mode+b"\t"+path)
    def test_exact_f05_touch_targets_preserve_only_unaffected_labs(self):
        for name,(old,new) in F05_TOUCH_TARGET_EQUIVALENCE.items():
            path=name.encode()
            old_meta=("100644 blob "+old).encode()
            new_meta=("100644 blob "+new).encode()
            for lab in ALL_LABS:
                self.assertEqual(scoped_entry(lab,name,new_meta,path)==scoped_entry(lab,name,old_meta,path),
                                 lab in {"security","historical-upgrade","matter-android-sdk"})
                for future in (b"100644 blob "+b"0"*40,("100755 blob "+new).encode()):
                    self.assertEqual(scoped_entry(lab,name,future,path),future+b"\t"+path)
    def test_exact_f05_essential_projection_is_limited_to_historical_and_dependencies(self):
        for name,(old,new) in F05_ESSENTIAL_EQUIVALENCE.items():
            path=name.encode()
            new_meta=("100644 blob "+new).encode()
            for lab in ALL_LABS:
                expected=(scoped_entry(lab,name,("100644 blob "+old).encode(),path)
                          if old is not None else None)
                actual=scoped_entry(lab,name,new_meta,path)
                if lab in {"security","historical-upgrade"}:
                    self.assertEqual(actual,expected)
                else:
                    self.assertEqual(actual,new_meta+b"\t"+path)
                for future in (b"100644 blob "+b"0"*40,("100755 blob "+new).encode()):
                    self.assertEqual(scoped_entry(lab,name,future,path),future+b"\t"+path)
    def test_actual_contract_transition_impact(self):
        ref=os.getenv("MMB_CONTRACT_REFERENCE")
        if not ref:
            self.skipTest("real contract impact staging audit only")
        for lab in ALL_LABS:
            allow=lambda path:nonimpact(lab,[path])
            with self.subTest(lab=lab):
                self.assertEqual(material_signature(ref,lab,allow)==material_signature("HEAD",lab,allow),
                                 lab in {"security","historical-upgrade"})
        from ci_incremental import NATIVE_INPUTS
        self.assertEqual(native_signature(ref,NATIVE_INPUTS),native_signature("HEAD",NATIVE_INPUTS))
    def test_workflow_topology(self):
        root=Path(__file__).resolve().parents[1]/".github/workflows"
        router=(root/"ci-specialized.yml").read_text()
        for lab in ("matter-android-sdk","historical-upgrade","offline-narration"):
            content=(root/(lab+".yml")).read_text()
            self.assertNotIn("\n  pull_request:",content.split("\nconcurrency:",1)[0])
            self.assertIn("\n  workflow_call:",content)
            self.assertIn("'ci/full/**'",content)
            self.assertIn("workflow_dispatch:",content)
            self.assertIn("uses: ./.github/workflows/"+lab+".yml",router)
            self.assertIn("needs.scope.outputs."+lab+" == 'true'",router)
            self.assertNotIn("needs.impact-scope",content)
        android=(root/"android.yml").read_text()
        self.assertIn("base.ref != 'main'",android)
        self.assertIn("needs.build.result == 'success'",android)
        self.assertIn("scripts/ci_incremental.py route android",android)
if __name__=="__main__":
    unittest.main()

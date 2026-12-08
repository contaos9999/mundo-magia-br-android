import unittest
from unittest.mock import patch
from ci_incremental import (LABS, REPO, nonimpact, prior_identity,
                            material_jobs, artifacts_valid, build_step_passed,
                            same_native_inputs, DOMAIN_TEST)
class ImpactTests(unittest.TestCase):
    def test_allowlist_exact_and_fail_closed(self):
        for lab in LABS:
            self.assertTrue(nonimpact(lab, ["README.md", DOMAIN_TEST+"Phase04ImuTest.kt"]))
            for paths in ([], ["README.md","app/src/main/X.kt"], ["gradle/libs.versions.toml"],
                          ["scripts/ci_incremental.py"], ["docs/ci/CI_ECO.md"],
                          [DOMAIN_TEST+"UnknownTest.kt"], ["core/domain/src/main/X.kt"]):
                self.assertFalse(nonimpact(lab, paths))
        p = "scripts/test_matter_crl_validation.py"
        self.assertFalse(nonimpact("matter-android-sdk",[p]))
        self.assertTrue(nonimpact("offline-narration",[p]))
    def test_identity(self):
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"event":"pull_request","status":"completed","conclusion":"success",
             "path":".github/workflows/offline-narration.yml","head_repository":{"full_name":REPO},
             "head_branch":"phase","head_sha":"a"*40,
             "pull_requests":[{"number":24,"head":{"ref":"phase","sha":"a"*40},
                               "base":{"ref":"base","sha":"c"*40}}]}
        self.assertTrue(prior_identity(run,ctx,"offline-narration"))
        for key, bad in (("conclusion","cancelled"),("head_repository",{"full_name":"other/repo"}),
                         ("head_sha","b"*40),("pull_requests",[])):
            self.assertFalse(prior_identity(dict(run,**{key:bad}),ctx,"offline-narration"))
        self.assertFalse(prior_identity(run,(24,"phase","base","b"*40,"d"*40),"offline-narration"))
    def test_material_and_expired_artifacts(self):
        jobs=[{"name":"generate-and-verify","conclusion":"success"}]
        self.assertTrue(material_jobs("offline-narration",jobs))
        self.assertFalse(material_jobs("offline-narration",[dict(jobs[0],conclusion="skipped")]))
        a={"name":"offline-narration-evidence","expired":False,"digest":"sha256:"+"0"*64}
        self.assertTrue(artifacts_valid("offline-narration",[a],jobs))
        self.assertFalse(artifacts_valid("offline-narration",[dict(a,expired=True)],jobs))
        self.assertFalse(artifacts_valid("offline-narration",[dict(a,digest="")],jobs))
        self.assertFalse(material_jobs("historical-upgrade",[{"name":"build-versions","conclusion":"success"}]))
    def test_native_no_reuse_chain_or_input_change(self):
        j={"name":"virtual-sdk-x64","steps":[{"name":"Build distinct emulator-only x64 SDK","conclusion":"success"}]}
        self.assertTrue(build_step_passed([j],"virtual"))
        j["steps"][0]["conclusion"]="skipped"
        self.assertFalse(build_step_passed([j],"virtual"))
        with patch("ci_incremental.git",return_value=b"same"):
            self.assertTrue(same_native_inputs("a","b"))
        with patch("ci_incremental.git",side_effect=[b"a",b"b"]):
            self.assertFalse(same_native_inputs("a","b"))
if __name__ == "__main__":
    unittest.main()

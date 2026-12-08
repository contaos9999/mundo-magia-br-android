import unittest
from datetime import datetime, timezone, timedelta
from unittest.mock import patch
from ci_incremental import (LABS, REPO, nonimpact, prior_identity,
                            material_jobs, artifacts_valid, build_step_passed,
                            same_native_inputs, DOMAIN_TEST, DOMAIN_MAIN, dependency_fresh, producers, is_material_job, explicit_omission)
class ImpactTests(unittest.TestCase):
    def test_allowlist_exact_and_fail_closed(self):
        for lab in LABS:
            self.assertTrue(nonimpact(lab, ["README.md"]))
            self.assertEqual(nonimpact(lab, [DOMAIN_TEST+"Phase04ImuTest.kt"]), lab != "android")
            for paths in ([], ["README.md","app/src/main/X.kt"], ["gradle/libs.versions.toml"],
                          ["scripts/ci_incremental.py"], ["docs/ci/CI_ECO.md"],
                          [DOMAIN_TEST+"UnknownTest.kt"], ["core/domain/src/main/X.kt"]):
                self.assertFalse(nonimpact(lab, paths))
        p = "scripts/test_matter_crl_validation.py"
        self.assertFalse(nonimpact("matter-android-sdk",[p]))
        self.assertTrue(nonimpact("offline-narration",[p]))
    def test_security_dependency_route_and_freshness(self):
        path = DOMAIN_MAIN+"MotionTraining.kt"
        self.assertTrue(nonimpact("security",[path]))
        self.assertFalse(nonimpact("offline-narration",[path]))
        for path in ("app/build.gradle.kts","scripts/security_osv.py","gradle.properties",
                     "settings.gradle.kts","gradle/libs.versions.toml"):
            self.assertFalse(nonimpact("security",[path]))
        now = datetime(2026,12,8,12,tzinfo=timezone.utc)
        job={"name":"dependency-scan","conclusion":"success","completed_at":(now-timedelta(hours=23)).isoformat()}
        self.assertTrue(dependency_fresh([job],now))
        for dt in (now-timedelta(hours=25),now+timedelta(seconds=1)):
            self.assertFalse(dependency_fresh([dict(job,completed_at=dt.isoformat())],now))
        self.assertFalse(dependency_fresh([dict(job,conclusion="skipped")],now))
    def test_failed_newer_producer_blocks_lab_omission(self):
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"id":100,"event":"pull_request","status":"completed","conclusion":"cancelled",
             "path":".github/workflows/offline-narration.yml","head_repository":{"full_name":REPO},
             "head_branch":"phase","head_sha":"a"*40,
             "pull_requests":[{"number":24,"head":{"ref":"phase","sha":"a"*40},
                               "base":{"ref":"base","sha":"c"*40}}]}
        with patch("ci_incremental.api", return_value={"workflow_runs":[run]}), patch("ci_incremental.is_ancestor",return_value=True):
            self.assertEqual(list(producers("offline-narration",ctx,block_failures=True)),[])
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
    def test_omitted_gate_is_not_a_producer_or_a_failure(self):
        self.assertFalse(is_material_job("android","ci-scope"))
        self.assertTrue(is_material_job("android","android-instrumented (35)"))
        self.assertFalse(is_material_job("security","codeql (python, none)"))
        self.assertTrue(is_material_job("security","dependency-scan"))
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"id":100,"conclusion":"success","path":".github/workflows/security.yml","head_sha":"a"*40}
        with patch("ci_incremental.api",return_value={"total_count":0,"artifacts":[]}):
            self.assertFalse(explicit_omission("security",run,ctx,[{"name":"dependency-scan","conclusion":"skipped"}]))
        with patch("ci_incremental.api") as call:
            self.assertFalse(explicit_omission("security",run,ctx,[{"name":"dependency-scan","conclusion":"success"}]))
            call.assert_not_called()
    def test_native_no_reuse_chain_or_input_change(self):
        j={"name":"virtual-sdk-x64","steps":[{"name":"Build distinct emulator-only x64 SDK","conclusion":"success"}]}
        self.assertTrue(build_step_passed([j],"virtual"))
        j["steps"][0]["conclusion"]="skipped"
        self.assertFalse(build_step_passed([j],"virtual"))
        with patch("ci_incremental.native_signature",return_value="same"):
            self.assertTrue(same_native_inputs("a","b"))
        with patch("ci_incremental.native_signature",side_effect=["a","b"]):
            self.assertFalse(same_native_inputs("a","b"))
if __name__ == "__main__":
    unittest.main()

import unittest
from datetime import datetime, timezone, timedelta
from unittest.mock import patch
import os
import json
import copy
import tempfile
from pathlib import Path
from ci_material_inputs import git_command
from ci_incremental import (LABS, REPO, nonimpact, prior_identity,
                            material_jobs, artifacts_valid, build_step_passed,
                            same_native_inputs, DOMAIN_TEST, DOMAIN_MAIN, dependency_fresh, producers, is_material_job, explicit_omission, checkout_from_log, checkout_proof, retry_material_failure)
class ImpactTests(unittest.TestCase):
    def test_phase06_historical_reuse_scope_is_narrow(self):
        from ci_incremental import historical_selective_scope
        self.assertTrue(historical_selective_scope((26,"feat/mmbr-phase06-home","feat/mmbr-phase03-transport","a"*40,"b"*40)))
        self.assertTrue(historical_selective_scope((25,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport","a"*40,"b"*40)))
        self.assertFalse(historical_selective_scope((26,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport","a"*40,"b"*40)))
        self.assertFalse(historical_selective_scope((26,"feat/mmbr-phase06-home","main","a"*40,"b"*40)))
        self.assertFalse(historical_selective_scope((26,"feat/mmbr-phase07-unknown","feat/mmbr-phase03-transport","a"*40,"b"*40)))

    def test_phase06_cache_scope_and_exact_producer_identity(self):
        from wait_android_dependency_cache import candidate, matching
        event = {"pull_request": {"number": 26, "labels": [],
            "head": {"ref": "feat/mmbr-phase06-home", "sha": "a"*40, "repo": {"full_name": REPO}},
            "base": {"ref": "feat/mmbr-phase03-transport", "sha": "b"*40, "repo": {"full_name": REPO}}}}
        num, head, base = candidate(event)
        self.assertEqual((num, head, base), (26, "a"*40, "b"*40))
        run = {"head_sha": head, "event": "pull_request", "path": ".github/workflows/android.yml",
               "head_repository": {"full_name": REPO}, "repository": {"full_name": REPO},
               "pull_requests": [{"number": num, "head": {"sha": head}, "base": {"sha": base}}]}
        self.assertTrue(matching(run, num, head, base))
        for field, value in (("head_sha", "c"*40), ("event", "push"), ("path", ".github/workflows/security.yml"),
                             ("head_repository", {"full_name": "other/repo"}), ("repository", {"full_name": "other/repo"})):
            self.assertFalse(matching(dict(run, **{field: value}), num, head, base))
        self.assertFalse(matching(run, num+1, head, base))
        self.assertFalse(matching(run, num, head, "c"*40))
        for side, field, value in (("head", "ref", "feat/mmbr-phase07-unknown"),
                                   ("head", "repo", {"full_name": "foreign/repo"}),
                                   ("base", "repo", {"full_name": "foreign/repo"}),
                                   ("base", "ref", "main"), ("head", "sha", "not-a-sha")):
            rejected = copy.deepcopy(event)
            rejected["pull_request"][side][field] = value
            with self.assertRaises(ValueError):
                candidate(rejected)
        full = copy.deepcopy(event)
        full["pull_request"]["labels"] = [{"name": "ci:full"}]
        with self.assertRaises(ValueError):
            candidate(full)

    def test_initial_phase06_native_recovery_is_exact_and_fail_closed(self):
        from ci_incremental import context
        event = {"action": "opened", "pull_request": {
            "number": 26, "labels": [],
            "head": {"ref": "feat/mmbr-phase06-home", "sha": "a"*40, "repo": {"full_name": REPO}},
            "base": {"ref": "feat/mmbr-phase03-transport", "sha": "b"*40, "repo": {"full_name": REPO}},
        }}
        with tempfile.TemporaryDirectory() as directory:
            path = Path(directory) / "event.json"
            env = {"GITHUB_REPOSITORY": REPO, "GITHUB_EVENT_NAME": "pull_request",
                   "GITHUB_EVENT_PATH": str(path)}
            with patch.dict(os.environ, env), patch("ci_incremental.is_ancestor", return_value=True) as ancestor, patch("ci_incremental.git", return_value="tree") as git:
                def check(candidate, native=True):
                    path.write_text(json.dumps(candidate))
                    return context(native=native)
                self.assertEqual(check(event), (26, "feat/mmbr-phase06-home",
                    "feat/mmbr-phase03-transport", "a"*40, "b"*40))
                self.assertIsNone(check(event, native=False))
                old = copy.deepcopy(event)
                old["pull_request"]["head"]["ref"] = "feat/mmbr-phase05-essential"
                self.assertIsNotNone(check(old))
                for side, field, value in (
                    ("head", "ref", "feat/mmbr-phase07-unknown"),
                    ("base", "ref", "main"),
                    ("head", "repo", {"full_name": "foreign/repo"}),
                    ("base", "repo", {"full_name": "foreign/repo"}),
                    ("head", "sha", "invalid"),
                ):
                    invalid = copy.deepcopy(event)
                    invalid["pull_request"][side][field] = value
                    self.assertIsNone(check(invalid))
                full = copy.deepcopy(event)
                full["pull_request"]["labels"] = [{"name": "ci:full"}]
                self.assertIsNone(check(full))
                ancestor.return_value = False
                self.assertIsNone(check(event))
                ancestor.return_value = True
                git.side_effect = ["checkout-tree", "different-tree"]
                self.assertIsNone(check(event))
    def test_main_requires_exact_event_and_merge_identity(self):
        from ci_incremental import context
        repo={"full_name":REPO,"id":1476775999}
        head,base,merge="a"*40,"b"*40,"c"*40
        event={"action":"synchronize","repository":repo,"pull_request":{
            "number":27,"labels":[],"head":{"ref":"staging/candidate","sha":head,"repo":repo},
            "base":{"ref":"main","sha":base,"repo":repo}}}
        def git_stub(*args):
            if args == ("rev-parse","HEAD"): return (merge+"\n").encode()
            if args == ("rev-list","--parents","-n","1","HEAD"):
                return (" ".join((merge,base,head))+"\n").encode()
            return b"tree\n"
        with tempfile.TemporaryDirectory() as directory:
            path=Path(directory)/"event.json"
            env={"GITHUB_REPOSITORY":REPO,"GITHUB_REPOSITORY_ID":"1476775999",
                 "GITHUB_EVENT_NAME":"pull_request","GITHUB_EVENT_PATH":str(path),"GITHUB_SHA":merge}
            with patch.dict(os.environ,env), patch("ci_incremental.is_ancestor",return_value=True) as ancestor, patch("ci_incremental.git",side_effect=git_stub):
                def check(candidate):
                    path.write_text(json.dumps(candidate))
                    return context()
                self.assertEqual(check(event),(27,"staging/candidate","main",head,base))
                for change in ("fork","repo_id","full","base","opened"):
                    bad=copy.deepcopy(event)
                    if change=="fork": bad["pull_request"]["head"]["repo"]={"full_name":"other/repo","id":7}
                    elif change=="repo_id": bad["repository"]={"full_name":REPO,"id":7}
                    elif change=="full": bad["pull_request"]["labels"]=[{"name":"ci:full"}]
                    elif change=="base": bad["pull_request"]["base"]["sha"]="d"*40
                    else: bad["action"]="opened"
                    self.assertIsNone(check(bad),change)
                ancestor.return_value=False
                self.assertIsNone(check(event))
                ancestor.return_value=True
                with patch.dict(os.environ,{"GITHUB_SHA":"d"*40}):
                    self.assertIsNone(check(event))
                with patch.dict(os.environ,{"GITHUB_REPOSITORY_ID":"7"}):
                    self.assertIsNone(check(event))
    def test_main_android_never_omits_required_gates(self):
        from ci_incremental import route
        ctx=(27,"staging/candidate","main","a"*40,"b"*40)
        with patch("ci_incremental.context",return_value=ctx), patch("ci_incremental.producers") as producers, patch("ci_incremental.retry_material_failure") as retry, patch("ci_incremental.Path.write_text") as write, patch("ci_incremental.output") as output, patch("ci_incremental.summary"):
            route("android")
            decision=json.loads(write.call_args.args[0])
            self.assertEqual(decision["mode"],"EXECUTE")
            self.assertFalse(decision["material_pass"])
            self.assertEqual(decision["reason"],"MAIN_REQUIRED_BUILD_AND_API_PROVENANCE")
            output.assert_any_call("run_lab","true")
            producers.assert_not_called()
            retry.assert_not_called()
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
        def response(path):
            if "/jobs?" in path:
                return {"total_count":1,"jobs":[{"name":"generate-and-verify","conclusion":"cancelled"}]}
            return {"workflow_runs":[run]}
        with patch("ci_incremental.api", side_effect=response), patch("ci_incremental.is_ancestor",return_value=True), patch("ci_incremental.same_material",return_value=True):
            self.assertEqual(list(producers("offline-narration",ctx,block_failures=True)),[])
    def test_identity(self):
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"event":"pull_request","status":"completed","conclusion":"success",
             "path":".github/workflows/offline-narration.yml","head_repository":{"full_name":REPO},
             "head_branch":"phase","head_sha":"a"*40,
             "pull_requests":[{"number":24,"head":{"ref":"phase","sha":"a"*40},
                               "base":{"ref":"base","sha":"c"*40}}]}
        self.assertTrue(prior_identity(run,ctx,"offline-narration"))
        # GitHub refreshes the associated PR head after a push. Historical
        # identity must still use the immutable run head, not that live value.
        run["pull_requests"][0]["head"]["sha"]="b"*40
        self.assertTrue(prior_identity(run,ctx,"offline-narration"))
        for key, bad in (("conclusion","cancelled"),("head_repository",{"full_name":"other/repo"}),
                         ("head_sha","b"*40),("pull_requests",[])):
            self.assertFalse(prior_identity(dict(run,**{key:bad}),ctx,"offline-narration"))
        self.assertFalse(prior_identity(run,(24,"phase","base","b"*40,"d"*40),"offline-narration"))
    def test_checkout_proof_immutable_parents_and_tree(self):
        old,base,merge,tree="a"*40,"c"*40,"d"*40,"e"*40
        raw=("2026-12-08T19:00:00Z [command]/usr/bin/git checkout --progress --force refs/remotes/pull/24/merge\n"
             "2026-12-08T19:00:01Z [command]/usr/bin/git log -1 --format=%H\n"
             "2026-12-08T19:00:01Z "+merge+"\n").encode()
        self.assertEqual(checkout_from_log(raw,24),merge)
        self.assertIsNone(checkout_from_log(raw,25))
        run={"head_sha":old}
        jobs=[{"name":"generate-and-verify","id":10,"conclusion":"success"}]
        commit={"sha":merge,"parents":[{"sha":base},{"sha":old}],"tree":{"sha":tree}}
        def response(path,output=None):
            if output is not None:
                output.write_bytes(raw)
                return None
            return commit
        with patch("ci_incremental.api",side_effect=response),patch("ci_incremental.is_ancestor",return_value=True),patch("ci_incremental.git",return_value=tree.encode()+b"\n"):
            self.assertEqual(checkout_proof(run,jobs,"offline-narration",24,base)["checkout"],merge)
            self.assertIsNone(checkout_proof(run,jobs,"offline-narration",24,"f"*40))
            commit["parents"][1]["sha"]="b"*40
            self.assertIsNone(checkout_proof(run,jobs,"offline-narration",24,base))
    def test_equivalent_active_run_deferred_without_producer(self):
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"id":101,"event":"pull_request","status":"in_progress","conclusion":None,
             "path":".github/workflows/offline-narration.yml","head_repository":{"full_name":REPO},
             "head_branch":"phase","head_sha":"a"*40,
             "pull_requests":[{"number":24,"head":{"ref":"phase","sha":"b"*40},
                               "base":{"ref":"base","sha":"c"*40}}]}
        def response(path):
            if "/jobs?" in path:
                return {"total_count":1,"jobs":[{"name":"generate-and-verify","conclusion":None}]}
            return {"workflow_runs":[run]}
        d={"reason":"NO_EQUIVALENT_PRODUCER"}
        with patch("ci_incremental.api",side_effect=response),patch("ci_incremental.is_ancestor",return_value=True),patch("ci_incremental.same_material",return_value=True):
            self.assertEqual(list(producers("offline-narration",ctx,block_failures=True,diagnostics=d)),[])
        self.assertEqual(d["reason"],"EQUIVALENT_EXECUTION_ACTIVE")
        self.assertEqual(d["equivalent_active_runs"],[101])
    def test_producer_yields_artifact_rows_not_response_object(self):
        ctx=(24,"phase","base","b"*40,"c"*40)
        run={"id":100,"event":"pull_request","status":"completed","conclusion":"success",
             "path":".github/workflows/offline-narration.yml","head_repository":{"full_name":REPO},
             "head_branch":"phase","head_sha":"a"*40,
             "pull_requests":[{"number":24,"head":{"ref":"phase","sha":"b"*40},
                               "base":{"ref":"base","sha":"c"*40}}]}
        job={"name":"generate-and-verify","id":11,"conclusion":"success"}
        artifact={"id":12,"name":"offline-narration-evidence","expired":False,"digest":"sha256:"+"0"*64}
        def response(path):
            if "/jobs?" in path:return {"total_count":1,"jobs":[job]}
            if "/artifacts?" in path:return {"total_count":1,"artifacts":[artifact]}
            return {"workflow_runs":[run]}
        with patch("ci_incremental.api",side_effect=response),patch("ci_incremental.is_ancestor",return_value=True),patch("ci_incremental.same_material",return_value=True),patch("ci_incremental.checkout_proof",return_value={"checkout":"d"*40,"job":11}):
            self.assertEqual(list(producers("offline-narration",ctx,block_failures=True)),[(run,[job],[artifact])])
    def test_android_retry_requires_actual_successful_audit_and_exact_provenance(self):
        from ci_incremental import android_retry_artifacts
        with self.assertRaises(ValueError):
            android_retry_artifacts({"run_attempt":1},[],[],{})
        with patch("ci_incremental.api",return_value={"total_count":2,"jobs":[]}),self.assertRaises(ValueError):
            android_retry_artifacts({"run_attempt":2,"id":1,"head_sha":"a"*40},[],[],{})
    def test_material_retry_is_not_omitted(self):
        with patch.dict("os.environ",{"GITHUB_RUN_ATTEMPT":"2","GITHUB_RUN_ID":"100"}):
            for result,expected in (("failure",True),("skipped",False)):
                with patch("ci_incremental.api",side_effect=[{"path":".github/workflows/offline-narration.yml"},{"total_count":1,"jobs":[{"name":"generate-and-verify","conclusion":result}]}]):
                    self.assertEqual(retry_material_failure("offline-narration"),expected)
    def test_material_and_expired_artifacts(self):
        jobs=[{"name":"generate-and-verify","conclusion":"success"}]
        self.assertTrue(material_jobs("offline-narration",jobs))
        self.assertFalse(material_jobs("offline-narration",[dict(jobs[0],conclusion="skipped")]))
        a={"name":"offline-narration-evidence","expired":False,"digest":"sha256:"+"0"*64}
        self.assertTrue(artifacts_valid("offline-narration",[a],jobs))
        self.assertFalse(artifacts_valid("offline-narration",[dict(a,expired=True)],jobs))
        self.assertFalse(artifacts_valid("offline-narration",[dict(a,digest="")],jobs))
        self.assertFalse(material_jobs("historical-upgrade",[{"name":"build-versions","conclusion":"success"}]))
    def test_selective_historical_rejects_wrong_scope_or_incomplete_jobs(self):
        from ci_incremental import historical_selective_proof
        ctx=(25,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport","b"*40,"c"*40)
        run={"id":100,"status":"completed","run_attempt":1,"path":".github/workflows/ci-specialized.yml"}
        proof={"job":10,"checkout":"d"*40}
        with patch("ci_incremental.api") as call:
            self.assertFalse(historical_selective_proof(run,[],[],proof,(26,*ctx[1:])))
            self.assertFalse(historical_selective_proof(dict(run,run_attempt=2),[],[],proof,ctx))
            self.assertFalse(historical_selective_proof(run,[{"id":10,"name":"build-versions","conclusion":"success"}],[],proof,ctx))
            call.assert_not_called()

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
    def test_f05_failed_narration_does_not_erase_verified_omission(self):
        ctx=(25,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport","b"*40,"c"*40)
        run={"id":100,"status":"completed","conclusion":"failure","path":".github/workflows/ci-specialized.yml","head_sha":"a"*40}
        raw=[{"name":"scope","conclusion":"success"},{"name":"matter-android-sdk","conclusion":"skipped"},
             {"name":"offline-narration / generate-and-verify","conclusion":"failure"}]
        with patch("ci_incremental.api",return_value={"total_count":0,"artifacts":[]}) as call:
            self.assertFalse(explicit_omission("matter-android-sdk",run,ctx,[],raw))
            call.assert_called_once()
        for bad in (raw[:2],[dict(raw[0],conclusion="failure"),*raw[1:]],
                    [raw[0],dict(raw[1],conclusion="failure"),raw[2]]):
            with patch("ci_incremental.api") as call:
                self.assertFalse(explicit_omission("matter-android-sdk",run,ctx,[],bad))
                call.assert_not_called()
        with patch("ci_incremental.api") as call:
            self.assertFalse(explicit_omission("matter-android-sdk",run,(26,*ctx[1:]),[],raw))
            self.assertFalse(explicit_omission("offline-narration",run,ctx,[],raw))
            call.assert_not_called()

    def test_exact_workspace_safe_directory_and_git_failure(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp).resolve()
            (root/".git").mkdir()
            with patch.dict(os.environ,{"GITHUB_ACTIONS":"true","GITHUB_WORKSPACE":str(root)}),patch("ci_material_inputs.Path.cwd",return_value=root):
                self.assertEqual(git_command("rev-parse","HEAD"),["git","-c","safe.directory="+str(root),"rev-parse","HEAD"])
                with patch("ci_material_inputs.Path.cwd",return_value=root/"other"):
                    with self.assertRaises(ValueError): git_command("rev-parse","HEAD")
            from ci_incremental import is_ancestor
            with patch("ci_incremental.git_command",return_value=["git"]),patch("ci_incremental.subprocess.run") as run:
                run.return_value.returncode=128
                with self.assertRaises(ValueError): is_ancestor("a","b")
                run.return_value.returncode=1
                self.assertFalse(is_ancestor("a","b"))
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

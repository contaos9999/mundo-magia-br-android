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
                before=material_signature(ref,lab,allow)
                after=material_signature("HEAD",lab,allow)
                if os.getenv("MMB_EXPECT_MATERIAL_CHANGE")=="true":
                    self.assertNotEqual(before,after)
                elif os.getenv("MMB_PR23_CACHE_SCOPE")=="true":
                    # Cache producer, consumer and dependency wait are material
                    # recipe changes, never an excuse to reuse old application PASS.
                    if lab in {"android", "offline-narration", "security"}:
                        self.assertNotEqual(before,after)
                else:
                    self.assertEqual(before,after)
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
    def test_reviewed_dependency_projection_is_fail_closed(self):
        from ci_material_inputs import (SECURITY_REVIEWED_INPUTS,OTHER_REVIEWED_GRADLE,
            reviewed_dependency_recipe,dependency_entry,security_source_path,F06_SECURITY_AUX)
        anchors={n:("100644 blob "+sha).encode() for n,sha in
                 {**SECURITY_REVIEWED_INPUTS,**OTHER_REVIEWED_GRADLE}.items()}
        self.assertTrue(reviewed_dependency_recipe(anchors))
        for path in anchors:
            altered=dict(anchors); altered[path]=b"100644 blob "+b"0"*40
            self.assertFalse(reviewed_dependency_recipe(altered),path)
        for path in ("buildSrc/src/main/kotlin/Plugin.kt","gradle/libs.versions.toml",
                     "app/build-logic/plugin.kt","other.gradle.kts",".gradle/init.d/a.gradle"):
            self.assertFalse(reviewed_dependency_recipe({**anchors,path:b"100644 blob "+b"0"*40}))
        code=b"100644 blob "+b"a"*40
        for path in ("app/src/main/java/br/com/mundomagia/app/NewScreen.kt",
                     "app/src/androidTest/java/br/com/mundomagia/app/NewTest.kt",
                     "core/domain/src/main/kotlin/br/com/mundomagia/domain/NewPolicy.kt"):
            self.assertTrue(security_source_path(path))
            self.assertIsNone(dependency_entry(path,code,path.encode()))
            for mode in (b"120000 blob ",b"100755 blob ",b"160000 commit "):
                meta=mode+b"a"*40
                self.assertEqual(dependency_entry(path,meta,path.encode()),meta+b"\t"+path.encode())
        for path in ("app/build.gradle.kts","app/src/main/assets/New.kt",
                     "app/src/main/java/br/com/mundomagia/app/X.kts","app/src/main/java/other/X.kt"):
            self.assertFalse(security_source_path(path))
            self.assertEqual(dependency_entry(path,code,path.encode()),code+b"\t"+path.encode())
        for path,(exact,old) in F06_SECURITY_AUX.items():
            expected=None if old is None else old+b"\t"+path.encode()
            self.assertEqual(dependency_entry(path,exact,path.encode()),expected)
            self.assertEqual(dependency_entry(path,code,path.encode()),code+b"\t"+path.encode())

    def test_f19a_dependency_profile_exact_and_fail_closed(self):
        from ci_material_inputs import F19A_DEPENDENCY_REVIEWED_INPUTS, reviewed_dependency_recipe
        anchors={n:("100644 blob "+sha).encode() for n,sha in F19A_DEPENDENCY_REVIEWED_INPUTS.items()}
        self.assertTrue(reviewed_dependency_recipe(anchors))
        for name in anchors:
            for meta in (b"100644 blob "+b"0"*40,b"120000 blob "+b"0"*40):
                self.assertFalse(reviewed_dependency_recipe({**anchors,name:meta}),name)
        self.assertFalse(reviewed_dependency_recipe({**anchors,"gradle/new.gradle":b"100644 blob "+b"0"*40}))
    def test_new_projection_does_not_remove_other_labs(self):
        from ci_material_inputs import SECURITY_REVIEWED_INPUTS,OTHER_REVIEWED_GRADLE
        from ci_incremental import same_material
        anchors={n:("100644 blob "+sha).encode() for n,sha in
                 {**SECURITY_REVIEWED_INPUTS,**OTHER_REVIEWED_GRADLE}.items()}
        for lab in ALL_LABS:
            anchors.setdefault(".github/workflows/"+lab+".yml",b"100644 blob "+b"1"*40)
        path="app/src/main/java/br/com/mundomagia/app/NewScreen.kt"
        old={**anchors,path:b"100644 blob "+b"a"*40}
        new={**anchors,path:b"100644 blob "+b"b"*40}
        def read(*args):
            if args[0]=="show":
                return (PLAIN.replace("  run:\n","  dependency-scan:\n")
                        if args[-1].endswith("security.yml") else PLAIN).encode()
            tree=old if args[-1]=="old" else new
            return b"".join(meta+b"\t"+name.encode()+b"\0" for name,meta in sorted(tree.items()))
        with patch("ci_material_inputs.git",side_effect=read):
            for lab in ALL_LABS:
                self.assertEqual(same_material("old","new",lab),lab=="security")
            new["app/build.gradle.kts"]=b"100644 blob "+b"c"*40
            self.assertFalse(same_material("old","new","security"))

    def test_rejection_diagnostics_bounded(self):
        from ci_incremental import record_rejection,MAX_RUNS
        d={}
        for n in range(MAX_RUNS+3):
            record_rejection(d,"MATERIAL_INPUTS_CHANGED",{"id":n,"head":"a"*40})
        self.assertEqual(d["rejections"]["MATERIAL_INPUTS_CHANGED"],MAX_RUNS+3)
        self.assertEqual(len(d["rejection_examples"]),MAX_RUNS)

    def test_dependency_report_bytes_identity_and_coverage(self):
        import hashlib,io,zipfile
        from ci_incremental import verify_dependency_report
        from verify_pin_kdf import UPSTREAM_COMMIT,SOURCE_SHA
        cfg=[":app:debugRuntimeClasspath",":app:debugAndroidTestRuntimeClasspath",
             ":core:domain:runtimeClasspath",":core:domain:testRuntimeClasspath"]
        inventory={"schema":1,"configurations":cfg,"packages":[
            {"name":"test:module","version":"1","configurations":cfg}]}
        osv={"schema":1,"source":"OSV /v1/querybatch","scannedPackages":1,"findings":[]}
        pin={"commit":UPSTREAM_COMMIT,"source_sha256":SOURCE_SHA,
             "source":"OSV commit query","vulnerabilityIds":[]}
        run={"id":1,"head_sha":"a"*40,"repository":{"id":2}}
        job={"id":3,"name":"dependency-scan","status":"completed","conclusion":"success",
             "head_sha":"a"*40,"run_id":1,"started_at":"2026-12-10T01:00:00Z",
             "completed_at":"2026-12-10T01:01:00Z","steps":[{
                 "name":"Run actions/upload-artifact@v4","status":"completed","conclusion":"success",
                 "started_at":"2026-12-10T01:00:40Z","completed_at":"2026-12-10T01:00:55Z"}]}
        def run_check(inv=inventory,report=osv,native=pin,wrong_head=False,wrong_upload=False,
                      tamper=False,wrong_repo=False,expired=False):
            buf=io.BytesIO()
            with zipfile.ZipFile(buf,"w") as z:
                for name,obj in (("security-inventory.json",inv),("security-osv.json",report),
                                 ("pin-openssl-osv.json",native)):
                    z.writestr(name,json.dumps(obj))
            raw=buf.getvalue()
            a={"id":4,"name":"security-dependency-report","expired":expired,"size_in_bytes":len(raw),
               "digest":"sha256:"+hashlib.sha256(raw).hexdigest(),"created_at":"2026-12-10T01:00:50Z",
               "workflow_run":{"id":1,"head_sha":"b"*40 if wrong_head else "a"*40,
                               "repository_id":9 if wrong_repo else 2}}
            def api(path,output=None):
                if path.endswith("/logs"):
                    output.write_text("2026-12-10T01:00:50Z Artifact security-dependency-report has been successfully uploaded! Final size is "
                                      +str(len(raw))+" bytes. Artifact ID is "+("5" if wrong_upload else "4")+"\n")
                elif path.endswith("/zip"):
                    output.write_bytes(bytes([raw[0]^1])+raw[1:] if tamper else raw)
                else:
                    return a
            with patch("ci_incremental.api",side_effect=api):
                return verify_dependency_report(run,[job],[a])
        self.assertTrue(run_check())
        for kwargs in ({"wrong_head":True},{"wrong_repo":True},{"wrong_upload":True},{"expired":True},
                       {"report":dict(osv,scannedPackages=2)},{"report":dict(osv,findings=["x"])},
                       {"inv":dict(inventory,configurations=cfg[:1])},{"native":dict(pin,commit="b"*40)}):
            self.assertFalse(run_check(**kwargs),kwargs)
        with self.assertRaises(ValueError):
            run_check(tamper=True)

    def test_actual_f06_dependency_counterfactual(self):
        if not os.getenv("MMB_POST_F06_AUDIT"):
            self.skipTest("post-F06 staging audit only")
        from ci_incremental import same_material
        previous="1b8c5a2faed92df0ce5a0dd196bb5ebd973efb04"
        certified="72aa454f9d12ba1d262dded476c07213583d2c26"
        report={}
        for lab in ALL_LABS:
            report[lab]=same_material(previous,certified,lab)
        self.assertEqual(report, {lab:lab=="security" for lab in ALL_LABS})
        from ci_incremental import api,checkout_proof,verify_dependency_report,dependency_fresh,artifacts_valid
        evidence=[]
        for rid,head,artifact_id in ((48413676468,previous,16342780145),
                                     (48434240267,certified,16360383963)):
            run=api("/actions/runs/"+str(rid))
            self.assertEqual(run["head_sha"],head)
            self.assertEqual(run["conclusion"],"success")
            jobs_result=api(f"/actions/runs/{rid}/jobs?filter=latest&per_page=100")
            self.assertEqual(jobs_result["total_count"],len(jobs_result["jobs"]))
            jobs=jobs_result["jobs"]
            rows_result=api(f"/actions/runs/{rid}/artifacts?per_page=100")
            self.assertEqual(rows_result["total_count"],len(rows_result["artifacts"]))
            rows=rows_result["artifacts"]
            self.assertTrue(artifacts_valid("security",rows,jobs))
            artifact=next(a for a in rows if a["name"]=="security-dependency-report")
            self.assertEqual(artifact["id"],artifact_id)
            checkout=checkout_proof(run,jobs,"security",26,"3a4399a040206a43a2cf736222f529f4a33855cb")
            self.assertIsNotNone(checkout)
            self.assertTrue(verify_dependency_report(run,jobs,rows))
            job=next(j for j in jobs if j["name"]=="dependency-scan")
            from datetime import datetime
            stamp=lambda s:datetime.fromisoformat(s.replace("Z","+00:00"))
            evidence.append({"run":rid,"head":head,"job":job["id"],"checkout":checkout["checkout"],
                             "artifact":artifact_id,"sha256":artifact["digest"],
                             "fresh_at_audit":dependency_fresh(jobs),
                             "elapsed_seconds":(stamp(job["completed_at"])-stamp(job["started_at"])).total_seconds()})
        Path("post-f06-impact-audit.json").write_text(json.dumps({
            "old":previous,"new":certified,"equivalent_inputs":report,
            "verified_reports":evidence,"material_pass":False,
            "scope":"counterfactual input equivalence and two authentic reports; no omitted job is counted as new PASS"
        },indent=2)+"\n")

    def test_selective_retry_job_identity(self):
        from ci_incremental import select_retry_jobs
        run={"id":1,"head_sha":"a"*40,"path":".github/workflows/ci-specialized.yml"}
        def job(name,attempt,identifier,start,end,conclusion="success"):
            return {"name":"matter-android-sdk / "+name,"run_id":1,"head_sha":"a"*40,
                    "run_attempt":attempt,"id":identifier,"status":"completed","conclusion":conclusion,
                    "started_at":start,"completed_at":end,"steps":[]}
        a=job("java-deps",1,10,"2026-12-10T01:00:00Z","2026-12-10T01:01:00Z")
        b=job("package-and-load",1,11,"2026-12-10T01:02:00Z","2026-12-10T01:03:00Z","failure")
        carried=dict(a,id=12,run_attempt=2)
        recovered=job("package-and-load",2,13,"2026-12-10T02:00:00Z","2026-12-10T02:01:00Z")
        def select(second):
            return select_retry_jobs([[a,b],second],run,"matter-android-sdk",
                                     {"java-deps","package-and-load"},
                                     lab_jobs(run,"matter-android-sdk",second))
        self.assertEqual({n:j["id"] for n,j in select([carried,recovered]).items()},
                         {"java-deps":10,"package-and-load":13})
        for second in ([dict(carried,steps=[{"name":"mutated"}]),recovered],
                       [carried,dict(recovered,head_sha="b"*40)],
                       [carried,dict(recovered,conclusion="failure")],
                       [carried,dict(recovered,started_at=b["started_at"])],
                       [carried,recovered,recovered]):
            with self.assertRaises(ValueError):
                select(second)

    def test_retry_xml_fails_closed(self):
        import io,zipfile
        from ci_incremental import verify_retry_xml
        name="app/build/outputs/androidTest-results/connected/debug/test.xml"
        good='<testsuite tests="1" failures="0" errors="0" skipped="0"><testcase classname="br.com.mundomagia.app.PackagedNarrationTest" name="everyCanonicalClipIsPackagedAndPlaybackIsRevocable"/></testsuite>'
        for payload,ok in ((good,True),(good.replace('failures="0"','failures="1"'),False),
                           (good.replace("everyCanonicalClipIsPackagedAndPlaybackIsRevocable","unrelated"),False),
                           (good.replace('tests="1"','tests="2"'),False)):
            buf=io.BytesIO()
            with zipfile.ZipFile(buf,"w") as z:z.writestr(name,payload)
            with zipfile.ZipFile(buf) as z:
                if ok:self.assertEqual(verify_retry_xml(z,"offline-narration"),1)
                else:
                    with self.assertRaises(ValueError):verify_retry_xml(z,"offline-narration")

    def test_actual_f06_specialized_retry_provenance(self):
        if not os.getenv("MMB_POST_F06_RETRY_AUDIT"):
            self.skipTest("post-F06 retry staging audit only")
        from ci_incremental import (api,recover_retry_material,checkout_proof,artifacts_valid,
                                    historical_selective_proof,verify_dependency_report)
        head="72aa454f9d12ba1d262dded476c07213583d2c26"
        base="3a4399a040206a43a2cf736222f529f4a33855cb"
        ctx=(26,"feat/mmbr-phase06-home","feat/mmbr-phase03-transport",head,base)
        output={}
        for lab,rid,selective in (("matter-android-sdk",48434240132,False),
                                  ("offline-narration",48434240132,False),
                                  ("historical-upgrade",48434240132,True),
                                  ("security",48434240267,False)):
            run=api("/actions/runs/"+str(rid))
            self.assertEqual(run["head_sha"],head)
            self.assertEqual(run["run_attempt"],2)
            result=api(f"/actions/runs/{rid}/jobs?filter=latest&per_page=100")
            self.assertEqual(result["total_count"],len(result["jobs"]))
            latest=lab_jobs(run,lab,result["jobs"])
            inventory=api(f"/actions/runs/{rid}/artifacts?per_page=100")
            self.assertEqual(inventory["total_count"],len(inventory["artifacts"]))
            jobs,rows=recover_retry_material(run,lab,latest,inventory["artifacts"],ctx,selective)
            proof=checkout_proof(run,jobs,lab,26,base)
            self.assertIsNotNone(proof)
            self.assertEqual(proof["checkout"],"dd33ad92f831f2124686f8bd87feb0a3387a6cb3")
            if selective:
                self.assertTrue(historical_selective_proof(run,jobs,rows,proof,ctx,retry_verified=True))
                self.assertEqual(next(a["id"] for a in rows if a["name"]=="historical-reused-cv-provenance"),16360781313)
            else:
                self.assertTrue(artifacts_valid(lab,rows,jobs))
            if lab=="matter-android-sdk":
                self.assertEqual(next(a["id"] for a in rows if a["name"]=="embedded-sdk-evidence"),16362535050)
                self.assertEqual(next(j["id"] for j in jobs if j["name"]=="java-deps"),148768812079)
            if lab=="security":self.assertTrue(verify_dependency_report(run,jobs,rows))
            output[lab]={"run":rid,"checkout":proof["checkout"],
                         "jobs":[{"id":j["id"],"name":j["name"],"attempt":j["run_attempt"]} for j in jobs],
                         "artifacts":[{"id":a["id"],"name":a["name"],"digest":a["digest"]} for a in rows],
                         "material_pass":False}
        Path("post-f06-retry-audit.json").write_text(json.dumps(output,indent=2)+"\n")

    def test_pr23_promotion_live(self):
        if not os.getenv("MMB_PR23_PROMOTION_AUDIT"):
            self.skipTest("PR23 promotion staging audit only")
        from ci_incremental import git, route, nonimpact
        from ci_material_inputs import pr23_scope, material_signature, PR23_CI_EQUIVALENCE
        head=git("rev-parse","HEAD").decode().strip()
        old="2fb865c9d56d688b34db1e8bbbb3aaf05f4e2f25"
        ctx=(23,"feat/mmbr-phase03-transport","feat/mmbr-gesture-first",head,"468bc84edfe58e5afc7982a8a919fe921599886a")
        self.assertTrue(pr23_scope(ctx))
        self.assertFalse(pr23_scope((24,)+ctx[1:]))
        self.assertFalse(pr23_scope(ctx[:4]+("b"*40,)))
        for lab in ("matter-android-sdk","historical-upgrade","android","offline-narration","security"):
            allowed=lambda path:nonimpact(lab,[path])
            before=material_signature(old,lab,allowed,ctx)
            after=material_signature(head,lab,allowed,ctx)
            if lab in {"matter-android-sdk","historical-upgrade"}:
                self.assertEqual(before,after,lab)
                self.assertNotEqual(material_signature(old,lab,allowed),material_signature(head,lab,allowed),lab)
            else:
                self.assertNotEqual(before,after,lab)
        output={}
        with tempfile.TemporaryDirectory() as tmp, patch("ci_incremental.context",return_value=ctx), patch.dict(
                os.environ,{"GITHUB_OUTPUT":tmp+"/out","GITHUB_STEP_SUMMARY":tmp+"/summary"}):
            for lab in ("matter-android-sdk","historical-upgrade"):
                route(lab)
                d=json.loads(Path("ci-impact-decision.json").read_text())
                self.assertEqual(d["mode"],"NOT_EXECUTED_NO_IMPACT",d)
                self.assertEqual(d["source_run"],48462401350,d)
                self.assertEqual(d["source_head"],old,d)
                self.assertFalse(d["material_pass"])
                self.assertTrue(d["retry_provenance_verified"],d)
                if lab=="historical-upgrade":
                    self.assertEqual(d["historical_full_receipts_verified"],23,d)
                    self.assertEqual(len(d["source_artifacts"]),24,d)
                output[lab]=d
        Path("pr23-promotion-audit.json").write_text(json.dumps(output,indent=2)+"\n")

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

"""Fail-closed incremental lab routing and verified native build reuse.

No skipped lab becomes material PASS. A fresh cumulative campaign is mandatory
under the canonical governance. Main PRs require an exact merge-checkout proof;
mandatory Android gates on main always execute.
"""
from datetime import datetime, timezone, timedelta
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from urllib.parse import urlencode

from reuse_verified_matter_artifact import api, checked_zip, safe_entries, verify_virtual
from ci_material_inputs import material_signature, native_signature, SPECIALIZED, git_command, pr23_scope

REPO = "contaos9999/mundo-magia-br-android"
SHA = re.compile(r"^[0-9a-f]{40}$")
DIGEST = re.compile(r"^sha256:[0-9a-f]{64}$")
MAX_RUNS = 15
LABS = {
    "android": (("build", "android-instrumented (31)", "android-instrumented (33)",
                 "android-instrumented (34)", "android-instrumented (35)", "case-audit"),
                ("consolidated-case-evidence", "case-evidence-jvm",
                 "android-test-results-31", "android-test-results-33",
                 "android-test-results-34", "android-test-results-35")),
    "security": (("dependency-scan",), ("security-dependency-report",)),
    "matter-android-sdk": (
        ("attestation-evidence", "java-deps", "upstream (arm64, arm64-v8a)",
         "upstream (x64, x86_64)", "virtual-sdk-x64", "package-and-load"),
        ("embedded-sdk-evidence", "matter-production-paa-review",
         "matter-sdk-arm64-v8a", "matter-sdk-x86_64",
         "matter-virtual-native-emulator-only")),
    "offline-narration": (("generate-and-verify",), ("offline-narration-evidence",)),
    "historical-upgrade": (("build-versions",), ("historical-test-apks-not-for-distribution",)),
}
# Exact, reviewed paths; no general exclusion of runtime code, unknown paths,
# manifests, security policy, CI files, dependency locks, matrices or schemas.
SAFE_DOCS = frozenset({"README.md", "docs/auditoria/AUDITORIA_FASE_01.md"})
DOMAIN_TEST = "core/domain/src/test/kotlin/br/com/mundomagia/domain/"
ANDROID_TEST = "app/src/androidTest/java/br/com/mundomagia/app/"
GESTURE_TESTS = frozenset(
    DOMAIN_TEST + name for name in (
        "Phase04ImuTest.kt", "CataloguePracticeTest.kt", "PhysicalGestureHandoffTest.kt"))
GESTURE_TESTS |= frozenset(
    ANDROID_TEST + name for name in ("CatalogueLumosJourneyTest.kt", "GestureGameJourneyTest.kt"))
# These are separate Matter review scripts, not consumed by the default
# Android/narration build or historical upgrade harness.
MATTER_REVIEW = frozenset("scripts/" + name for name in (
    "test_matter_crl_validation.py", "test_review_matter_crl_pilot.py",
    "test_audit_matter_revocation_signers.py", "test_review_matter_pai_status.py",
    "test_review_matter_device_revocation.py"))
# Reviewed Kotlin changes do not alter the static Maven coordinates declared
# in the Gradle configuration. CodeQL and secret scanning still execute.
DOMAIN_MAIN = "core/domain/src/main/kotlin/br/com/mundomagia/domain/"
APP_MAIN = "app/src/main/java/br/com/mundomagia/app/"
DEPENDENCY_NEUTRAL = frozenset(DOMAIN_MAIN + n for n in (
    "MotionTraining.kt", "CataloguePractice.kt", "GestureSpellSession.kt", "PhysicalLearning.kt"
)) | frozenset(APP_MAIN + n for n in (
    "CasterLab.kt", "CataloguePracticePanel.kt", "IndependentV1Panel.kt", "ProfileScope.kt"
))
NATIVE_INPUTS = (
    "scripts/prepare_matter_android_java_deps.py",
    "scripts/matter-android-java-deps.sha256",
    "scripts/build_matter_virtual_android_sdk.sh",
    "scripts/assemble_matter_android_sdk.py",
    "integrations/matter/android/commissioning-ipk.patch",
    "scripts/reuse_verified_matter_artifact.py",
)
def git(*args):
    return subprocess.check_output(git_command(*args), stderr=subprocess.PIPE)
def is_ancestor(a, b):
    result=subprocess.run(git_command("merge-base", "--is-ancestor", a, b),
                          stdout=subprocess.DEVNULL, stderr=subprocess.PIPE)
    if result.returncode not in (0,1):
        raise ValueError("git ancestry check failed")
    return result.returncode == 0
def changes(a, b):
    raw = git("diff", "--no-renames", "--name-only", "-z", a, b, "--")
    return {x.decode("utf-8", "strict") for x in raw.split(b"\0") if x}
def nonimpact(lab, paths):
    allowed = SAFE_DOCS | GESTURE_TESTS
    if lab == "android":
        allowed = SAFE_DOCS
    if lab == "security":
        allowed |= DEPENDENCY_NEUTRAL
    if lab in ("offline-narration", "historical-upgrade"):
        allowed |= MATTER_REVIEW
    return lab in LABS and bool(paths) and set(paths) <= allowed
def repo_name(value):
    return value.get("full_name") if isinstance(value, dict) else value
def context(diagnostics=None, native=False, routine=False):
    def refused(reason):
        if diagnostics is not None: diagnostics["reason"]=reason
        return None
    if os.getenv("GITHUB_REPOSITORY") != REPO:
        return refused("EVENT_NOT_INTERNAL_PR")
    if routine and os.getenv("GITHUB_EVENT_NAME")=="push" and os.getenv("GITHUB_REF")=="refs/heads/main":
        event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        hs,bs=event.get("after",""),event.get("before","")
        repo=event.get("repository",{})
        if (os.getenv("GITHUB_REPOSITORY_ID")!="1476775999" or repo.get("id")!=1476775999
                or repo.get("full_name")!=REPO or event.get("ref")!="refs/heads/main"
                or event.get("forced") is not False or event.get("deleted") is not False
                or not SHA.fullmatch(hs) or not SHA.fullmatch(bs) or hs!=os.getenv("GITHUB_SHA")
                or git("rev-parse","HEAD").decode().strip()!=hs):
            return refused("MAIN_PUSH_IDENTITY_MISMATCH")
        parents=git("rev-list","--parents","-n","1","HEAD").decode().split()
        if len(parents)!=3 or parents[:2]!=[hs,bs] or not is_ancestor(bs,parents[2]) or git("rev-parse",hs+"^{tree}")!=git("rev-parse",parents[2]+"^{tree}"):
            return refused("MAIN_PUSH_MERGE_TREE_MISMATCH")
        return (0,"main","main",hs,bs)
    if os.getenv("GITHUB_EVENT_NAME") != "pull_request":
        return refused("EVENT_NOT_INTERNAL_PR")
    event = json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    pr = event.get("pull_request", {})
    head, base = pr.get("head", {}), pr.get("base", {})
    # Initial phase PRs may recover verified native binaries, never application PASS.
    initial_native = (native and event.get("action") == "opened"
                      and (head.get("ref"), base.get("ref")) in {
                          ("feat/mmbr-phase05-essential", "feat/mmbr-phase03-transport"),
                          ("feat/mmbr-phase06-home", "feat/mmbr-phase03-transport"),
                      })
    initial_routine = ((routine or native) and base.get("ref") == "main"
                       and event.get("action") in {"opened", "reopened"})
    if event.get("action") != "synchronize" and not initial_native and not initial_routine:
        return refused("ACTION_NOT_SYNCHRONIZE")
    if repo_name(head.get("repo")) != REPO or repo_name(base.get("repo")) != REPO:
        return refused("REPOSITORY_MISMATCH")
    base_ref = base.get("ref", "")
    if (not (base_ref == "main" or base_ref == "feat/advanced-independent"
             or re.fullmatch(r"feat/mmbr-[a-z0-9][a-z0-9-]*", base_ref))
            or "ci:full" in {x["name"] for x in pr.get("labels", [])}):
        return refused("BASE_OR_FULL_CAMPAIGN")
    hs, bs = head.get("sha", ""), base.get("sha", "")
    if not SHA.fullmatch(hs) or not SHA.fullmatch(bs):
        return refused("INVALID_EVENT_SHA")
    if not is_ancestor(bs, hs):
        return refused("BASE_NOT_ANCESTOR")
    if git("rev-parse", "HEAD^{tree}") != git("rev-parse", hs+"^{tree}"):
        return refused("CHECKOUT_TREE_MISMATCH")
    if base_ref == "main":
        # A protected destination is not an intermediate-branch exemption.
        # Bind the event to the immutable repository ID and actual two-parent
        # merge checkout, not just a branch name or a caller-supplied SHA.
        repo_id = 1476775999
        repos = (event.get("repository"), head.get("repo"), base.get("repo"))
        if (os.getenv("GITHUB_REPOSITORY_ID") != str(repo_id)
            or any(not isinstance(r, dict) or r.get("id") != repo_id
                   or r.get("full_name") != REPO for r in repos)
            or type(pr.get("number")) is not int or pr["number"] <= 0
            or pr.get("head", {}).get("ref") in (None, "", "main")):
            return refused("MAIN_EVENT_IDENTITY_MISMATCH")
        checkout = os.getenv("GITHUB_SHA", "")
        actual = git("rev-parse", "HEAD").decode("ascii").strip()
        parents = git("rev-list", "--parents", "-n", "1", "HEAD").decode("ascii").split()
        if not SHA.fullmatch(checkout) or actual != checkout or parents != [checkout, bs, hs]:
            return refused("MAIN_MERGE_CHECKOUT_MISMATCH")
    if diagnostics is not None: diagnostics["reason"]="CONTEXT_VERIFIED"
    return (pr["number"], head["ref"], base["ref"], hs, bs)
def workflow_sources(lab):
    direct = ".github/workflows/"+lab+".yml"
    return (direct, ".github/workflows/ci-specialized.yml") if lab in SPECIALIZED else (direct,)
def lab_jobs(run, lab, jobs):
    if run.get("path") != ".github/workflows/ci-specialized.yml":
        return jobs
    prefix = lab+" / "
    return [dict(j, name=j["name"][len(prefix):]) for j in jobs if j["name"].startswith(prefix)]
def prior_identity(run, ctx, lab, require_success=True):
    number, branch, base_ref, head, base = ctx
    old = run.get("head_sha", "")
    if (run.get("event") != "pull_request" or (require_success and (
        run.get("status") != "completed" or run.get("conclusion") != "success"))
        or run.get("path") not in workflow_sources(lab)
        or repo_name(run.get("head_repository")) != REPO
        or run.get("head_branch") != branch or not SHA.fullmatch(old) or old == head):
        return False
    return any(
        p.get("number") == number and p.get("head", {}).get("ref") == branch
        and p.get("base", {}).get("ref") == base_ref
        and p.get("base", {}).get("sha") == base
        for p in run.get("pull_requests", []))
def checkout_from_log(raw, number):
    """Require the first actions/checkout of the PR merge ref and full SHA."""
    if len(raw)>64*1024*1024:
        raise ValueError("checkout log too large")
    lines=raw.decode("utf-8","replace").splitlines()
    # GitHub runner logs timestamp each line. Never parse arbitrary test output
    # as the checkout: find the first checkout command and its git log result.
    command="git checkout --progress --force refs/remotes/pull/"+str(number)+"/merge"
    i=next((i for i,line in enumerate(lines) if "[command]" in line and "git checkout " in line),None)
    if i is None or command not in lines[i]:
        return None
    for k in range(i+1,min(i+80,len(lines)-1)):
        if "[command]" in lines[k] and "git log -1 --format=%H" in lines[k]:
            result=lines[k+1].split()[-1] if lines[k+1].split() else ""
            return result if SHA.fullmatch(result) else None
    return None
def checkout_proof(run, jobs, lab, number, base=None):
    # PR association fields are mutable. The run head_sha and actual checkout
    # commit are historical. Validate parents and tree against immutable Git data.
    preferred={"android":"build","security":"dependency-scan",
               "matter-android-sdk":"package-and-load",
               "historical-upgrade":"build-versions","offline-narration":"generate-and-verify"}[lab]
    job=next((j for j in jobs if j["name"]==preferred and j.get("conclusion")=="success"),None)
    if job is None or not isinstance(job.get("id"),int):
        return None
    with tempfile.TemporaryDirectory() as tmp:
        path=Path(tmp)/"checkout.log"
        api("/actions/jobs/"+str(job["id"])+"/logs",path)
        sha=checkout_from_log(path.read_bytes(),number)
    if not sha:
        return None
    commit=api("/git/commits/"+sha)
    old=run["head_sha"]
    parents=[p["sha"] for p in commit["parents"]]
    if (commit.get("sha")!=sha or len(parents)!=2 or parents[1]!=old
        or (base is not None and parents[0]!=base) or not is_ancestor(parents[0],old)):
        return None
    if commit["tree"]["sha"]!=git("rev-parse",old+"^{tree}").decode().strip():
        return None
    return {"checkout":sha,"base":parents[0],"job":job["id"]}
def material_jobs(lab, jobs):
    required, _ = LABS[lab]
    by_name = {j["name"]: j for j in jobs}
    if len(by_name) != len(jobs) or not all(
        name in by_name and by_name[name].get("conclusion") == "success" for name in required):
        return False
    if lab == "android":
        # A lightweight API verification is not an original material producer.
        for j in jobs:
            if j["name"]=="build" and any(s.get("name")=="Resolve authenticated build evidence" for s in j.get("steps",[])):
                if not any(s.get("name") in {"Build public Android binaries without private catalogue media","Build and verify the app with canonical offline narration"} and s.get("conclusion")=="success" for s in j["steps"]):
                    return False
            if j["name"].startswith("android-instrumented (") and any(
                s.get("name")=="Resolve authenticated API evidence" for s in j.get("steps",[])):
                if not any(s.get("name")=="Run reactivecircus/android-emulator-runner@v2"
                           and s.get("conclusion")=="success" for s in j["steps"]):
                    return False
    if lab == "historical-upgrade":
        pairs=json.loads(Path("docs/auditoria/historical_versions.json").read_text())["pairs"]
        expected={"upgrade ("+", ".join((p["id"],p["from"],p["to"],str(p["schema"])))+")" for p in pairs}
        upgrades = {j["name"] for j in jobs if j["name"].startswith("upgrade (") and j.get("conclusion") == "success"}
        return bool(expected) and upgrades == expected
    return True
def dependency_fresh(jobs, now=None):
    now = now or datetime.now(timezone.utc)
    try:
        job = next(j for j in jobs if j["name"] == "dependency-scan")
        completed = datetime.fromisoformat(job["completed_at"].replace("Z", "+00:00"))
        return job["conclusion"] == "success" and timedelta(0) <= now-completed <= timedelta(hours=24)
    except (StopIteration, KeyError, TypeError, ValueError):
        return False
def artifacts_valid(lab, artifacts, jobs):
    _, names = LABS[lab]
    valid = [a for a in artifacts if not a.get("expired", True) and DIGEST.fullmatch(a.get("digest") or "")]
    found = {a["name"]: a for a in valid}
    required = set(names)
    if lab == "historical-upgrade":
        required |= {"historical-upgrade-"+p["id"] for p in json.loads(Path("docs/auditoria/historical_versions.json").read_text())["pairs"]}
    if not required <= found.keys() or any(sum(a["name"] == n for a in valid) != 1 for n in required):
        return False
    if lab == "historical-upgrade":
        return sum(n.startswith("historical-upgrade-") for n in found) == sum(
            j["name"].startswith("upgrade (") for j in jobs)
    return True
def android_retry_artifacts(run,jobs,inventory,proof):
    """Recover only the artifacts selected by the successful cumulative auditor.
    Duplicate names after a selective retry are legitimate, never pick newest ID.
    The authoritative audit already checked raw archive bytes; bind its manifest
    to actual producer history, uploads, checkout, attempt and archive digest.
    """
    from fetch_case_evidence import select_producers, artifact_ids, time, PRODUCERS
    attempt=run.get("run_attempt",0)
    if not isinstance(attempt,int) or not 2<=attempt<=20:
        raise ValueError("invalid Android retry attempt")
    rid=run["id"]
    head=run["head_sha"]
    def log(job):
        with tempfile.TemporaryDirectory() as tmp:
            dest=Path(tmp)/"job.log"
            api("/actions/jobs/"+str(job["id"])+"/logs",dest)
            return dest.read_text(errors="replace")
    history=[]
    for n in range(1,attempt+1):
        page=api(f"/actions/runs/{rid}/attempts/{n}/jobs?per_page=100")
        if page["total_count"]!=len(page["jobs"]):
            raise ValueError("incomplete retry history")
        history.append(page["jobs"])
    selected=select_producers(history,str(rid),head)
    audit=[j for j in jobs if j["name"]=="case-audit" and j.get("conclusion")=="success"]
    if len(audit)!=1:
        raise ValueError("missing unique successful case audit")
    audit=audit[0]
    # Exact upload from the successful case-audit, not a name-based guess.
    pattern=re.compile(r"(\S+) Artifact consolidated-case-evidence has been successfully uploaded! Final size is (\d+) bytes\. Artifact ID is (\d+)")
    hits=[match for line in log(audit).splitlines() if (match:=pattern.fullmatch(line))]
    if len(hits)!=1:
        raise ValueError("missing unique audit upload")
    stamp,size,identifier=hits[0].groups()
    size,identifier=int(size),int(identifier)
    if not any(step.get("name") in ("Run actions/upload-artifact@v4", "Run actions/upload-artifact@v6") and step.get("conclusion")=="success"
               and time(step["started_at"])<=time(stamp)<time(step["completed_at"])+timedelta(seconds=1)
               for step in audit["steps"]):
        raise ValueError("audit upload outside successful step")
    by_id={a["id"]:a for a in inventory}
    if len(by_id)!=len(inventory):
        raise ValueError("duplicate artifact IDs")
    a=by_id[identifier]
    def check(a,name,job,size):
        origin=a.get("workflow_run",{})
        if (a.get("name")!=name or a.get("expired",True) or not DIGEST.fullmatch(a.get("digest") or "")
            or a.get("size_in_bytes")!=size or not 0<size<=64*1024*1024
            or origin.get("id")!=rid or origin.get("head_sha")!=head
            or origin.get("repository_id")!=run["repository"]["id"]
            or not time(job["started_at"])<=time(a["created_at"])<=time(job["completed_at"])+timedelta(seconds=1)):
            raise ValueError("artifact identity or time mismatch")
    check(a,"consolidated-case-evidence",audit,size)
    meta=api("/actions/artifacts/"+str(identifier))
    if any(meta.get(key)!=a.get(key) for key in ("id","name","digest","size_in_bytes","expired","workflow_run")):
        raise ValueError("audit metadata mismatch")
    with tempfile.TemporaryDirectory() as tmp:
        archive=Path(tmp)/"audit.zip"
        api("/actions/artifacts/"+str(identifier)+"/zip",archive)
        if archive.stat().st_size!=size:
            raise ValueError("audit size mismatch")
        with checked_zip(archive,a["digest"][7:]) as z:
            if "evidence/producer-provenance.json" not in safe_entries(z):
                raise ValueError("audit provenance absent")
            manifest=json.loads(z.read("evidence/producer-provenance.json"))
            adjudication=json.loads(z.read("material-adjudication.json"))
    expected={"head":head,"base":proof["base"],"testedCheckout":proof["checkout"],
              "eventSha":proof["checkout"],"run":str(rid),"attempt":str(attempt)}
    if any(manifest.get(k)!=v for k,v in expected.items()) or adjudication.get("producerProvenance")!=manifest:
        raise ValueError("audit provenance identity mismatch")
    records=manifest["artifacts"]
    if set(records)!={n for names in PRODUCERS.values() for n in names}:
        raise ValueError("audit provenance incomplete")
    recovered=[a]
    used={identifier}
    for job in selected.values():
        for name,(aid,nbytes) in artifact_ids(job,log(job)).items():
            if aid in used:
                raise ValueError("duplicate producer artifact")
            row=by_id[aid]
            check(row,name,job,nbytes)
            expected_record={"job":job["name"],"jobId":job["id"],"attempt":str(job["run_attempt"]),
                             "artifactId":aid,"digest":row["digest"]}
            if records[name]!=expected_record:
                raise ValueError("audit and producer upload disagree")
            used.add(aid)
            recovered.append(row)
    if not artifacts_valid("android",recovered,jobs):
        raise ValueError("recovered Android inventory invalid")
    return recovered

def select_retry_jobs(history,run,lab,wanted,latest):
    """GitHub may repeat a successful job with a new ID but unchanged times.
    Resolve actual execution, not latest ID or the latest same-named ZIP."""
    from fetch_case_evidence import time,signature
    selected={}
    for attempt,raw_jobs in enumerate(history,1):
        seen=set()
        for job in lab_jobs(run,lab,raw_jobs):
            name=job["name"]
            if name not in wanted:
                continue
            if (name in seen or job["run_id"]!=run["id"] or job["head_sha"]!=run["head_sha"]
                or job["run_attempt"]!=attempt or job["status"]!="completed"
                or not job["started_at"] or not job["completed_at"]
                or time(job["started_at"])>time(job["completed_at"])):
                raise ValueError("invalid retry job identity")
            seen.add(name)
            previous=selected.get(name)
            if previous and job["started_at"]==previous["started_at"]:
                if signature(job)!=signature(previous):
                    raise ValueError("inconsistent carried retry job")
                continue
            if previous and time(job["started_at"])<=time(previous["completed_at"]):
                raise ValueError("overlapping retry jobs")
            selected[name]=job
    if set(selected)!=set(wanted) or any(j["conclusion"]!="success" for j in selected.values()):
        raise ValueError("missing or failed latest actual producer")
    current=[j for j in latest if j["name"] in wanted]
    if (len(current)!=len(wanted) or {j["name"] for j in current}!=set(wanted)
        or any(signature(j)!=signature(selected[j["name"]]) for j in current)):
        raise ValueError("retry history disagrees with latest job inventory")
    return selected

def retry_artifact_mapping(lab,ctx,selective_historical=False):
    if lab=="security":
        return {"dependency-scan":("security-dependency-report",)}
    if lab=="offline-narration":
        return {"generate-and-verify":("offline-narration-evidence",)}
    if lab=="matter-android-sdk":
        return {
            "java-deps":("matter-java-dependencies",),
            "upstream (arm64, arm64-v8a)":("matter-sdk-arm64-v8a",),
            "upstream (x64, x86_64)":("matter-sdk-x86_64",),
            "virtual-sdk-x64":("matter-virtual-native-emulator-only",),
            "attestation-evidence":("matter-production-paa-review",),
            "package-and-load":("embedded-sdk-evidence",),
        }
    if lab=="historical-upgrade":
        # Only the already supported 15+8 union. A different migration
        # topology must be reviewed separately, never inferred from names.
        if not selective_historical and pr23_scope(ctx):
            # PR23 ran the complete 23-pair matrix before unrelated narration
            # recovery. Authenticate every effective producer and receipt.
            pairs=json.loads(Path("docs/auditoria/historical_versions.json").read_text())["pairs"]
            expected={"CV-%02d"%i for i in range(1,16)}|{"HEAD-"+str(i) for i in range(6)}|{"HEAD-ADVANCED","HEAD-PHASE04"}
            if len(pairs)!=23 or {p["id"] for p in pairs}!=expected:
                raise ValueError("full historical retry inventory changed")
            result={"build-versions":("historical-test-apks-not-for-distribution",)}
            result.update({"upgrade ("+", ".join((p["id"],p["from"],p["to"],str(p["schema"])))+")":
                           ("historical-upgrade-"+p["id"],) for p in pairs})
            return result
        if not selective_historical or not historical_selective_scope(ctx):
            raise ValueError("unreviewed historical retry scope")
        pairs=json.loads(Path("docs/auditoria/historical_versions.json").read_text())["pairs"]
        current=[p for p in pairs if p["to"]=="current"]
        expected={"HEAD-"+str(i) for i in range(6)}|{"HEAD-ADVANCED","HEAD-PHASE04"}
        if len(pairs)!=23 or len(current)!=8 or {p["id"] for p in current}!=expected:
            raise ValueError("historical retry inventory changed")
        result={"build-versions":("historical-test-apks-not-for-distribution","historical-reused-cv-provenance")}
        result.update({"upgrade ("+", ".join((p["id"],p["from"],p["to"],str(p["schema"])))+")":
                       ("historical-upgrade-"+p["id"],) for p in current})
        return result
    raise ValueError("unsupported retry lab")

def verified_retry_uploads(run,job,names,inventory):
    from fetch_case_evidence import time
    with tempfile.TemporaryDirectory() as tmp:
        path=Path(tmp)/"job.log"
        api("/actions/jobs/"+str(job["id"])+"/logs",path)
        log=path.read_text(errors="replace").splitlines()
    windows=[(time(s["started_at"]),time(s["completed_at"])+timedelta(seconds=1))
             for s in job["steps"] if s["name"] in ("Run actions/upload-artifact@v4", "Run actions/upload-artifact@v6")
             and s["status"]=="completed" and s["conclusion"]=="success"]
    result=[]
    for name in names:
        pattern=re.compile(r"(\S+) Artifact "+re.escape(name)+r" has been successfully uploaded! Final size is (\d+) bytes\. Artifact ID is (\d+)")
        hits=[m for line in log if (m:=pattern.fullmatch(line))]
        if len(hits)!=1:
            raise ValueError("missing or duplicate retry upload")
        stamp,size,aid=hits[0].groups()
        size,aid=int(size),int(aid)
        if not any(start<=time(stamp)<end for start,end in windows):
            raise ValueError("retry upload outside successful step")
        row=inventory[aid]
        meta=api("/actions/artifacts/"+str(aid))
        keys=("id","name","size_in_bytes","expired","digest","workflow_run","created_at")
        if any(meta.get(k)!=row.get(k) for k in keys):
            raise ValueError("retry artifact metadata mismatch")
        origin=meta["workflow_run"]
        if (meta["name"]!=name or meta["expired"] or not DIGEST.fullmatch(meta.get("digest") or "")
            or meta["size_in_bytes"]!=size or not 0<size<=256*1024*1024
            or origin["id"]!=run["id"] or origin["head_sha"]!=run["head_sha"]
            or origin["repository_id"]!=run["repository"]["id"]
            or not time(job["started_at"])<=time(meta["created_at"])<=time(job["completed_at"])+timedelta(seconds=1)):
            raise ValueError("retry artifact identity mismatch")
        result.append(row)
    return result

def verify_retry_xml(z,lab):
    import xml.etree.ElementTree as ET
    names=safe_entries(z)
    reports=[n for n in names if n.endswith(".xml") and "/androidTest-results/connected/" in n]
    seen={}
    for name in reports:
        if z.getinfo(name).file_size>8*1024*1024:
            raise ValueError("retry XML too large")
        suite=ET.fromstring(z.read(name))
        if suite.tag!="testsuite" or int(suite.get("tests","0"))<=0:
            raise ValueError("missing retry instrumented tests")
        if any(suite.get(k)!="0" for k in ("failures","errors","skipped")):
            raise ValueError("retry suite did not fully pass")
        cases=suite.findall("testcase")
        if len(cases)!=int(suite.get("tests")) or any(list(suite.iter(k)) for k in ("failure","error","skipped")):
            raise ValueError("retry XML counts do not match")
        for case in cases:
            key=(case.get("classname"),case.get("name"))
            if not all(key) or key in seen:
                raise ValueError("duplicate or unidentified retry case")
            seen[key]=True
    if lab=="offline-narration":
        if not any(c.endswith(".PackagedNarrationTest") and m=="everyCanonicalClipIsPackagedAndPlaybackIsRevocable" for c,m in seen):
            raise ValueError("missing packaged narration proof")
    elif lab=="matter-android-sdk":
        if not any(c.endswith(".EmbeddedMatterSdkTest") for c,m in seen):
            raise ValueError("missing embedded Matter proof")
        if not any(c.endswith(".NativeMatterVirtualInteropTest") and m=="commissionReadControlAndRemoveActualSoftwareLight" for c,m in seen):
            raise ValueError("missing real software-light proof")
    else:
        raise ValueError("unknown retry XML scope")
    return len(seen)

def recover_retry_material(run,lab,latest,rows,ctx,selective_historical=False):
    attempt=run.get("run_attempt")
    if (not isinstance(attempt,int) or not 2<=attempt<=20 or run.get("status")!="completed"
        or run.get("head_repository",{}).get("full_name")!=REPO
        or run.get("repository",{}).get("full_name")!=REPO
        or run.get("path") not in workflow_sources(lab)
        or not SHA.fullmatch(run.get("head_sha",""))):
        raise ValueError("unsupported retry identity")
    mapping=retry_artifact_mapping(lab,ctx,selective_historical)
    if any(is_material_job(lab,j["name"]) and j["name"] not in mapping for j in latest):
        raise ValueError("unknown material retry job")
    history=[]
    for n in range(1,attempt+1):
        page=api(f"/actions/runs/{run['id']}/attempts/{n}/jobs?per_page=100")
        if page["total_count"]!=len(page["jobs"]):
            raise ValueError("incomplete retry history")
        history.append(page["jobs"])
    jobs=select_retry_jobs(history,run,lab,mapping,latest)
    by_id={a["id"]:a for a in rows}
    if len(by_id)!=len(rows):
        raise ValueError("duplicate retry artifact IDs")
    selected=[]
    for name,job in jobs.items():
        selected.extend(verified_retry_uploads(run,job,mapping[name],by_id))
    if len({a["id"] for a in selected})!=len(selected):
        raise ValueError("retry artifact used by multiple producers")
    # Historical receipt ZIPs are checked by historical_selective_proof,
    # and the dependency ZIP by verify_dependency_report. The historical
    # APK payload is not executed/restored: authenticate its exact upload.
    # For the other two labs check raw archive bytes, including test XML.
    if lab in {"matter-android-sdk","offline-narration"}:
        with tempfile.TemporaryDirectory() as tmp:
            archive=Path(tmp)/"retry.zip"
            for a in selected:
                api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
                if archive.stat().st_size!=a["size_in_bytes"]:
                    raise ValueError("retry archive size mismatch")
                with checked_zip(archive,a["digest"][7:]) as z:
                    safe_entries(z)
                    if a["name"] in {"embedded-sdk-evidence","offline-narration-evidence"}:
                        verify_retry_xml(z,lab)
    return list(jobs.values()),selected

def historical_selective_scope(ctx):
    return (ctx[:3] == (25,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport")
            or (isinstance(ctx[0],int) and ctx[0]>0 and
                ctx[1:3] == ("feat/mmbr-phase06-home","feat/mmbr-phase03-transport")))

def historical_selective_proof(run, jobs, artifacts, proof, ctx, retry_verified=False):
    """F05/F06 union of 15 verified original CVs and eight new APK paths.
    Never accept a partial campaign solely because its matrix was smaller.
    The generic full-lab requirement stays unchanged for all other scopes.
    """
    merged_pr27 = (ctx[0]==27 and ctx[2]=="main" and run.get("id")==49413881120
                   and run.get("head_sha")=="e4b59c3667fa5ea60e3dad81bdc25b1ccf26f4fe"
                   and ctx[3]==run["head_sha"] and ctx[4]=="baef8ec2d4d8225eece362680fb2458e3512d307")
    if (not (historical_selective_scope(ctx) or merged_pr27)
        or run.get("path") != ".github/workflows/ci-specialized.yml"
        or run.get("status") != "completed"
        or (run.get("run_attempt") != 1 and not (retry_verified and isinstance(run.get("run_attempt"),int)
                                                and 2<=run["run_attempt"]<=20))):
        return False
    from verify_historical_cv_reuse import ARTIFACTS, RUN, SOURCE, read_receipt
    manifest=json.loads(Path("docs/auditoria/historical_versions.json").read_text())
    pairs=manifest["pairs"]
    originals=[p for p in pairs if p["id"] in ARTIFACTS]
    current=[p for p in pairs if p["to"]=="current"]
    if (len(originals)!=15 or {p["id"] for p in originals}!=set(ARTIFACTS)
        or len(current)!=8 or {p["id"] for p in current}!={"HEAD-"+str(i) for i in range(6)}|{"HEAD-ADVANCED","HEAD-PHASE04"}
        or len(pairs)!=23):
        return False
    by_name={j["name"]:j for j in jobs}
    expected={"upgrade ("+", ".join((p["id"],p["from"],p["to"],str(p["schema"])))+")" for p in current}
    build=by_name.get("build-versions",{})
    if (len(by_name)!=len(jobs) or build.get("id")!=proof["job"] or build.get("conclusion")!="success"
        or not any(s.get("name")=="Verify unchanged original CV-01 through CV-15 material receipts"
                   and s.get("conclusion")=="success" for s in build.get("steps",[]))
        or {n for n in by_name if n.startswith("upgrade (")}!=expected
        or any(by_name[n].get("conclusion")!="success" for n in expected)):
        return False
    rid=run["id"]
    required={"historical-test-apks-not-for-distribution","historical-reused-cv-provenance"}|{"historical-upgrade-"+p["id"] for p in current}
    valid=[a for a in artifacts if not a.get("expired",True) and DIGEST.fullmatch(a.get("digest") or "")]
    if ({a["name"] for a in valid if a["name"].startswith("historical-")}!=required
        or any(sum(a["name"]==n for a in valid)!=1 for n in required)):
        return False
    found={a["name"]:a for a in valid}
    versions={v["key"]:dict(v) for v in manifest["versions"]}
    if versions["current"]["commit"]!="CHECKOUT":
        return False
    versions["current"]["commit"]=proof["checkout"]
    def load_meta(aid,name,source_run,source_head,digest):
        meta=api("/actions/artifacts/"+str(aid))
        if (meta["id"]!=aid or meta["name"]!=name or meta["expired"] or meta["digest"]!=digest
            or meta["workflow_run"]["id"]!=source_run or meta["workflow_run"]["head_sha"]!=source_head):
            raise ValueError("historical artifact identity mismatch")
        return meta
    old_run=api("/actions/runs/"+str(RUN))
    if (old_run["head_sha"]!=SOURCE or old_run["head_repository"]["full_name"]!=REPO
        or old_run["path"]!=".github/workflows/ci-specialized.yml" or old_run["run_attempt"]!=1
        or old_run["status"]!="completed" or old_run["conclusion"]!="success"):
        return False
    with tempfile.TemporaryDirectory() as tmp:
        archive=Path(tmp)/"evidence.zip"
        def current_artifact(name):
            a=found[name]
            return load_meta(a["id"],name,rid,run["head_sha"],a["digest"])
        current_artifact("historical-test-apks-not-for-distribution")
        a=current_artifact("historical-reused-cv-provenance")
        api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
        with checked_zip(archive,a["digest"][7:]) as z:
            if safe_entries(z)!={"historical-reused-cv.json"}:
                return False
            receipt=json.loads(z.read("historical-reused-cv.json"))
        expected_receipts=[]
        for p in originals:
            ident=p["id"];aid,jid,digest=ARTIFACTS[ident]
            expected_receipts.append({"id":ident,"source_run":RUN,"source_job":jid,"source_artifact":aid,"sha256":digest,
                "source_head":SOURCE,"origin":versions[p["from"]]["commit"],"destination":versions[p["to"]]["commit"],
                "disposition":"NOT_EXECUTED_NO_IMPACT","material_pass":False})
        if (receipt.get("candidate_head")!=run["head_sha"] or receipt.get("candidate_checkout")!=proof["checkout"]
            or receipt.get("new_pass_count")!=0 or receipt.get("equivalent_historical_pairs")!=expected_receipts):
            return False
        for p in originals:
            ident=p["id"];aid,jid,digest=ARTIFACTS[ident]
            job=api("/actions/jobs/"+str(jid))
            name="historical-upgrade / upgrade ("+", ".join((ident,p["from"],p["to"],str(p["schema"])))+")"
            if (job["run_id"]!=RUN or job["name"]!=name or job["status"]!="completed" or job["conclusion"]!="success"):
                return False
            load_meta(aid,"historical-upgrade-"+ident,RUN,SOURCE,"sha256:"+digest)
            api("/actions/artifacts/"+str(aid)+"/zip",archive)
            with checked_zip(archive,digest) as z:
                read_receipt(z,p,versions)
        for p in current:
            a=current_artifact("historical-upgrade-"+p["id"])
            api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
            with checked_zip(archive,a["digest"][7:]) as z:
                read_receipt(z,p,versions)
    return True

def is_material_job(lab, name):
    return name in LABS[lab][0] or (lab=="historical-upgrade" and name.startswith("upgrade ("))
def explicit_omission(lab, run, ctx, jobs, raw_jobs=None):
    if run.get("conclusion") != "success":
        # Only the observed F05 combined route: an unrelated failed narration
        # must not erase an authenticated omission of Matter or migration.
        # The omission is not a producer; older material proof is still required.
        if (ctx[:3] != (25,"feat/mmbr-phase05-essential","feat/mmbr-phase03-transport")
            or lab not in {"historical-upgrade","matter-android-sdk"}
            or run.get("path") != ".github/workflows/ci-specialized.yml"
            or run.get("status") != "completed" or run.get("conclusion") != "failure"
            or not isinstance(raw_jobs,list) or jobs):
            return False
        by_name={j["name"]:j for j in raw_jobs}
        if (len(by_name)!=len(raw_jobs)
            or by_name.get("scope",{}).get("conclusion")!="success"
            or by_name.get(lab,{}).get("conclusion")!="skipped"
            or by_name.get("offline-narration / generate-and-verify",{}).get("conclusion")!="failure"):
            return False
    material = [j for j in jobs if is_material_job(lab,j["name"])]
    if any(j.get("conclusion") != "skipped" for j in material):
        return False
    combined=run.get("path")==".github/workflows/ci-specialized.yml"
    # A successful lightweight gate alone is not material evidence.
    # Confirm its original decision artifact before traversing to an older
    # executed producer, never use the omitted run itself as a producer.
    name="ci-specialized-decisions" if combined else ("ci-impact-android" if lab=="android" else "ci-impact-decision")
    filename=lab+".json" if combined else "ci-impact-decision.json"
    rid=run["id"]
    result=api(f"/actions/runs/{rid}/artifacts?per_page=100")
    if result["total_count"] != len(result["artifacts"]):
        return False
    matches=[a for a in result["artifacts"] if a["name"]==name and not a.get("expired",True)
             and DIGEST.fullmatch(a.get("digest") or "")]
    if len(matches)!=1:
        return False
    a=matches[0]
    meta=api("/actions/artifacts/"+str(a["id"]))
    if (meta["id"]!=a["id"] or meta["name"]!=name or meta["expired"]
        or meta["digest"]!=a["digest"] or meta["workflow_run"]["id"]!=rid):
        return False
    with tempfile.TemporaryDirectory() as tmp:
        archive=Path(tmp)/"decision.zip"
        api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
        with checked_zip(archive,a["digest"][7:]) as z:
            names=safe_entries(z)
            if filename not in names or z.getinfo(filename).file_size>65536:
                return False
            decision=json.loads(z.read(filename))
    return (decision.get("mode")=="NOT_EXECUTED_NO_IMPACT" and decision.get("lab")==lab
            and decision.get("material_pass") is False and decision.get("head")==run["head_sha"]
            and decision.get("base")==ctx[4] and SHA.fullmatch(decision.get("source_head",""))
            and isinstance(decision.get("source_run"),int)
            and decision.get("material_sha256")==material_signature(run["head_sha"],lab,lambda path:nonimpact(lab,[path]),ctx))
def same_material(old,head,lab,ctx=None):
    allowed=lambda path:nonimpact(lab,[path])
    return material_signature(old,lab,allowed,ctx)==material_signature(head,lab,allowed,ctx)
def verify_dependency_report(run,jobs,rows):
    """Bind the fresh dependency report to the actual successful producer,
    official artifact metadata, raw ZIP digest and complete inventory/results."""
    job=next(j for j in jobs if j["name"]=="dependency-scan")
    if (job.get("status")!="completed" or job.get("conclusion")!="success"
        or job.get("head_sha")!=run["head_sha"] or job.get("run_id")!=run["id"]):
        return False
    matches=[a for a in rows if a["name"]=="security-dependency-report"]
    if len(matches)!=1:
        return False
    a=matches[0]
    meta=api("/actions/artifacts/"+str(a["id"]))
    if any(meta.get(k)!=a.get(k) for k in ("id","name","digest","size_in_bytes","expired")):
        return False
    origin=meta.get("workflow_run",{})
    if (meta.get("expired",True) or origin.get("id")!=run["id"]
        or origin.get("head_sha")!=run["head_sha"]
        or origin.get("repository_id")!=run.get("repository",{}).get("id")
        or not isinstance(origin.get("repository_id"),int)
        or not DIGEST.fullmatch(meta.get("digest") or "")
        or not 0<meta["size_in_bytes"]<=4*1024*1024):
        return False
    def stamp(s):
        return datetime.fromisoformat(s.replace("Z","+00:00"))
    with tempfile.TemporaryDirectory() as tmp:
        log=Path(tmp)/"job.log"
        api("/actions/jobs/"+str(job["id"])+"/logs",log)
        pattern=re.compile(r"(\S+) Artifact security-dependency-report has been successfully uploaded! Final size is (\d+) bytes\. Artifact ID is (\d+)")
        hits=[m for l in log.read_text(errors="replace").splitlines() if (m:=pattern.fullmatch(l))]
        if len(hits)!=1:
            return False
        created,size,identifier=hits[0].groups()
        windows=[(stamp(s["started_at"]),stamp(s["completed_at"])+timedelta(seconds=1))
                 for s in job["steps"] if s["name"] in ("Run actions/upload-artifact@v4", "Run actions/upload-artifact@v6")
                 and s["status"]=="completed" and s["conclusion"]=="success"]
        if (int(identifier)!=a["id"] or int(size)!=meta["size_in_bytes"]
            or not stamp(job["started_at"])<=stamp(created)<=stamp(job["completed_at"])+timedelta(seconds=1)
            or not any(start<=stamp(created)<end for start,end in windows)
            or not stamp(job["started_at"])<=stamp(meta["created_at"])<=stamp(job["completed_at"])+timedelta(seconds=1)):
            return False
        archive=Path(tmp)/"dependency.zip"
        api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
        if archive.stat().st_size!=meta["size_in_bytes"]:
            return False
        with checked_zip(archive,meta["digest"][7:]) as z:
            if safe_entries(z)!={"security-inventory.json","security-osv.json","pin-openssl-osv.json"}:
                return False
            if any(z.getinfo(n).file_size>4*1024*1024 for n in safe_entries(z)):
                return False
            inventory=json.loads(z.read("security-inventory.json"))
            osv=json.loads(z.read("security-osv.json"))
            pin=json.loads(z.read("pin-openssl-osv.json"))
    from verify_pin_kdf import UPSTREAM_COMMIT,SOURCE_SHA
    configurations={":app:debugRuntimeClasspath",":app:debugAndroidTestRuntimeClasspath",
                    ":core:domain:runtimeClasspath",":core:domain:testRuntimeClasspath"}
    packages=inventory["packages"]
    if (inventory.get("schema")!=1 or set(inventory["configurations"])!=configurations
        or len(inventory["configurations"])!=len(configurations)
        or not isinstance(packages,list) or not packages
        or any(not isinstance(p,dict) or set(p)!={"name","version","configurations"}
               or not isinstance(p["name"],str) or not p["name"]
               or not isinstance(p["version"],str) or not p["version"]
               or not p["configurations"] or not set(p["configurations"])<=configurations
               for p in packages)):
        return False
    return (len({(p["name"],p["version"]) for p in packages})==len(packages)
            and {c for p in packages for c in p["configurations"]}==configurations
            and osv.get("schema")==1 and osv.get("source")=="OSV /v1/querybatch"
            and osv.get("scannedPackages")==len(packages) and osv.get("findings")==[]
            and pin.get("commit")==UPSTREAM_COMMIT and pin.get("source_sha256")==SOURCE_SHA
            and pin.get("source")=="OSV commit query" and pin.get("vulnerabilityIds")==[])

def record_rejection(diagnostics,reason,run=None):
    if diagnostics is None:
        return
    counts=diagnostics.setdefault("rejections",{})
    counts[reason]=counts.get(reason,0)+1
    examples=diagnostics.setdefault("rejection_examples",[])
    if run is not None and len(examples)<MAX_RUNS:
        examples.append({"run":run.get("id"),"head":run.get("head_sha"),"reason":reason})

def producers(lab, ctx, block_failures=False, diagnostics=None):
    query = urlencode({"event":"pull_request", "branch":ctx[1], "per_page":MAX_RUNS})
    runs = {}
    for path in workflow_sources(lab):
        rows = api("/actions/workflows/"+path.rsplit("/",1)[-1]+"/runs?"+query)["workflow_runs"]
        for row in rows:
            runs[row["id"]] = row
    pending=[]
    selected=sorted(runs.values(), key=lambda x:x["id"], reverse=True)[:MAX_RUNS]
    if diagnostics is not None:
        diagnostics["history_examined"]=len(selected)
    for run in selected:
        if not prior_identity(run,ctx,lab,require_success=False):
            record_rejection(diagnostics,"PRODUCER_IDENTITY_MISMATCH",run)
            continue
        old=run["head_sha"]
        if not is_ancestor(ctx[4],old) or not is_ancestor(old,ctx[3]):
            record_rejection(diagnostics,"ANCESTRY_MISMATCH",run)
            continue
        if not same_material(old,ctx[3],lab,ctx):
            record_rejection(diagnostics,"MATERIAL_INPUTS_CHANGED",run)
            continue
        rid=run["id"]
        result=api(f"/actions/runs/{rid}/jobs?filter=latest&per_page=100")
        if result["total_count"]!=len(result["jobs"]):
            if block_failures:
                if diagnostics is not None: diagnostics["reason"]="INCOMPLETE_JOB_HISTORY"
                break
            continue
        jobs=lab_jobs(run,lab,result["jobs"])
        material=[j for j in jobs if is_material_job(lab,j["name"])]
        bad={"failure","cancelled","timed_out","action_required","startup_failure","stale"}
        if any(j.get("conclusion") in bad for j in material):
            if block_failures:
                if diagnostics is not None: diagnostics.update(reason="MATERIAL_FAILURE",blocking_run=rid)
                break
            continue
        if run.get("status")!="completed":
            # A duplicate already running on equivalent inputs is not a reason
            # to discard an older approved execution. If no approved producer
            # exists, defer rather than launching another duplicate.
            pending.append(rid)
            continue
        selective_historical = (lab=="historical-upgrade" and historical_selective_scope(ctx)
                                and not material_jobs(lab,jobs)
                                and any(j["name"]=="build-versions" and j.get("conclusion")=="success" for j in jobs))
        if not selective_historical and not material_jobs(lab,jobs):
            if block_failures and not explicit_omission(lab,run,ctx,jobs,result["jobs"]):
                if diagnostics is not None: diagnostics.update(reason="UNPROVEN_COMPLETION",blocking_run=rid)
                break
            continue
        if lab=="security" and not dependency_fresh(jobs):
            record_rejection(diagnostics,"DEPENDENCY_EVIDENCE_EXPIRED",run)
            if diagnostics is not None: diagnostics["reason"]="DEPENDENCY_EVIDENCE_EXPIRED"
            continue
        artifacts=api(f"/actions/runs/{rid}/artifacts?per_page=100")
        rows=artifacts["artifacts"]
        retry_verified=False
        if (run.get("run_attempt",1)>1 and lab in {"security","offline-narration","matter-android-sdk","historical-upgrade"}):
            if artifacts["total_count"]!=len(rows):
                raise ValueError("incomplete retry artifact inventory")
            try:
                jobs,rows=recover_retry_material(run,lab,jobs,rows,ctx,selective_historical)
                retry_verified=True
                if diagnostics is not None:
                    diagnostics["retry_provenance_verified"]=True
            except (ValueError,KeyError,TypeError,RuntimeError,subprocess.SubprocessError) as exc:
                record_rejection(diagnostics,"RETRY_PROVENANCE_UNVERIFIED",run)
                if block_failures:
                    if diagnostics is not None: diagnostics.update(reason="RETRY_PROVENANCE_UNVERIFIED",blocking_run=rid,error_type=type(exc).__name__)
                    break
                continue
        proof=checkout_proof(run,jobs,lab,ctx[0],ctx[4])
        if not proof:
            if block_failures:
                if diagnostics is not None: diagnostics.update(reason="CHECKOUT_UNVERIFIED",blocking_run=rid)
                break
            continue
        if artifacts["total_count"]==len(rows) and lab=="android" and not artifacts_valid(lab,rows,jobs):
            # A successful audit on a retry can prove the exact historical
            # artifact IDs. Any ambiguity or verification failure stays closed.
            try:
                rows=android_retry_artifacts(run,jobs,rows,proof)
                if diagnostics is not None:
                    diagnostics["android_retry_provenance_verified"]=True
            except (ValueError,KeyError,TypeError,RuntimeError,subprocess.SubprocessError) as exc:
                if diagnostics is not None:
                    diagnostics["retry_provenance_error"]=type(exc).__name__
        if selective_historical:
            valid = artifacts["total_count"]==len(artifacts["artifacts"]) and historical_selective_proof(run,jobs,rows,proof,ctx,retry_verified=retry_verified)
            if valid and diagnostics is not None:
                diagnostics["historical_union_verified"]={"reused_original":15,"executed_current":8}
        else:
            valid = artifacts_valid(lab,rows,jobs)
            if valid and lab=="historical-upgrade" and retry_verified and pr23_scope(ctx):
                # Never infer a material PASS from a carried job name.
                from verify_historical_cv_reuse import read_receipt
                manifest=json.loads(Path("docs/auditoria/historical_versions.json").read_text())
                versions={v["key"]:dict(v) for v in manifest["versions"]}
                if versions["current"]["commit"]!="CHECKOUT":
                    raise ValueError("unexpected current version identity")
                versions["current"]["commit"]=proof["checkout"]
                found={a["name"]:a for a in rows}
                with tempfile.TemporaryDirectory() as tmp:
                    archive=Path(tmp)/"pair.zip"
                    for pair in manifest["pairs"]:
                        a=found["historical-upgrade-"+pair["id"]]
                        api("/actions/artifacts/"+str(a["id"])+"/zip",archive)
                        if archive.stat().st_size!=a["size_in_bytes"]:
                            raise ValueError("historical receipt size mismatch")
                        with checked_zip(archive,a["digest"][7:]) as z:
                            read_receipt(z,pair,versions)
                if diagnostics is not None:
                    diagnostics["historical_full_receipts_verified"]=23
        if valid and lab=="security":
            valid=verify_dependency_report(run,jobs,rows)
            if not valid:
                record_rejection(diagnostics,"DEPENDENCY_REPORT_UNVERIFIED",run)
        if artifacts["total_count"]!=len(artifacts["artifacts"]) or not valid:
            if block_failures:
                if diagnostics is not None: diagnostics.update(reason="ARTIFACTS_INVALID",blocking_run=rid)
                break
            continue
        if diagnostics is not None:
            diagnostics.update(reason="VERIFIED_MATERIAL_PRODUCER",producer_checkout=proof["checkout"],
                               producer_checkout_job=proof["job"],equivalent_active_runs=pending)
        yield run,jobs,rows
    if diagnostics is not None and diagnostics.get("reason")=="NO_EQUIVALENT_PRODUCER":
        if pending:
            diagnostics.update(reason="EQUIVALENT_EXECUTION_ACTIVE",equivalent_active_runs=pending)
        elif diagnostics.get("rejections",{}).get("MATERIAL_INPUTS_CHANGED"):
            diagnostics["reason"]="MATERIAL_INPUTS_CHANGED"
        elif diagnostics.get("rejections"):
            diagnostics["reason"]="NO_ELIGIBLE_PRODUCER_IDENTITY"
def native_producers(ctx, diagnostics=None):
    # Binary inputs are independent of PR number. Require a real completed
    # producer from this repository and an ancestor of the current head.
    # Full application evidence still uses the stricter same-PR/base rules.
    lab="matter-android-sdk"
    runs={}
    for path in workflow_sources(lab):
        for filters in ({"status":"success","branch":ctx[1],"per_page":MAX_RUNS},
                        {"status":"success","per_page":MAX_RUNS}):
            rows=api("/actions/workflows/"+path.rsplit("/",1)[-1]+"/runs?"+
                     urlencode(filters))["workflow_runs"]
            for run in rows:
                runs[run["id"]]=run
    if diagnostics is not None: diagnostics["history_runs"]=len(runs)
    for run in sorted(runs.values(),key=lambda x:(x.get("head_branch")==ctx[1],x["id"]),reverse=True):
        old=run.get("head_sha","")
        if (run.get("path") not in workflow_sources(lab) or run.get("status")!="completed"
            or run.get("conclusion")!="success" or repo_name(run.get("head_repository"))!=REPO
            or not SHA.fullmatch(old) or old==ctx[3] or not is_ancestor(old,ctx[3])):
            continue
        # For main, historical binaries must come from an authenticated original
        # internal PR checkout, even after GitHub removes the PR association.
        if ctx[2] == "main":
            from ci_selective_evidence import verified_repo
            if not verified_repo(run,run["path"]):
                continue
        if run.get("event")=="pull_request":
            prs=[p for p in run.get("pull_requests",[]) if isinstance(p.get("number"),int)
                 and p.get("head",{}).get("ref")==run.get("head_branch")]
            if len(prs)!=1 and ctx[2] != "main":
                continue
        elif not (run.get("event")=="push" and run.get("head_branch","").startswith("ci/full/")):
            continue
        rid=run["id"]
        result=api(f"/actions/runs/{rid}/jobs?filter=latest&per_page=100")
        if result["total_count"]!=len(result["jobs"]):
            continue
        jobs=lab_jobs(run,lab,result["jobs"])
        if not material_jobs(lab,jobs):
            continue
        if ctx[2] == "main":
            from ci_selective_evidence import original_checkout
            from fetch_case_evidence import client
            try:
                get=client(REPO,os.environ["GH_TOKEN"])
                job=next(j for j in jobs if j["name"]=="package-and-load")
                log=get(f"actions/jobs/{job['id']}/logs",binary=True).decode("utf-8","replace")
                original_checkout(get,run,job,log)
            except Exception:
                continue
        elif run.get("event")=="pull_request" and not checkout_proof(
                run,jobs,lab,prs[0]["number"],None):
            continue
        artifacts=api(f"/actions/runs/{rid}/artifacts?per_page=100")
        if artifacts["total_count"]!=len(artifacts["artifacts"]) or not artifacts_valid(lab,artifacts["artifacts"],jobs):
            continue
        if diagnostics is not None: diagnostics.setdefault("approved_producers",[]).append(rid)
        yield run,jobs,artifacts["artifacts"]
def output(key, value):
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as f:
        f.write(f"{key}={value}\n")
def summary(message):
    print(message)
    with Path(os.environ["GITHUB_STEP_SUMMARY"]).open("a") as f:
        f.write(message+"\n")
def retry_material_failure(lab):
    # On a rerun, do not convert a failed material test on this exact head
    # into an omission. A rerun of only a deferred gate may re-evaluate.
    if int(os.getenv("GITHUB_RUN_ATTEMPT","1"))<=1:
        return False
    run=api("/actions/runs/"+os.environ["GITHUB_RUN_ID"])
    result=api("/actions/runs/"+os.environ["GITHUB_RUN_ID"]+"/jobs?filter=latest&per_page=100")
    if result["total_count"]!=len(result["jobs"]):
        return True
    jobs=lab_jobs(run,lab,result["jobs"])
    return any(is_material_job(lab,j["name"]) and j.get("conclusion") in
               {"failure","cancelled","timed_out","action_required","startup_failure","stale"} for j in jobs)
def route(lab):
    # Default full on every unknown, error, expired reference or missing history.
    decision = {"lab":lab, "mode":"EXECUTE", "material_pass":False,"reason":"CONTEXT_INELIGIBLE"}
    try:
        ctx = context(routine=True) if lab in SPECIALIZED else context()
        if ctx and ctx[2]=="main" and lab in SPECIALIZED:
            from ci_specialized_reference import eligible, reference
            if eligible(ctx):
                from fetch_case_evidence import client
                # Fail closed without starting a redundant campaign if an
                # exact administrative candidate cannot prove its references.
                try:
                    if retry_material_failure(lab):
                        raise ValueError("Previous material failure")
                    proof=reference(client(REPO,os.environ["GH_TOKEN"]),lab,ctx)
                    decision.update(proof,mode="NOT_EXECUTED_NO_IMPACT",reason="VERIFIED_CI_ONLY_HISTORICAL_REFERENCE",head=ctx[3],base=ctx[4])
                except Exception as exc:
                    decision.update(mode="DEFERRED_EXISTING",reason="CI_ONLY_EVIDENCE_UNAVAILABLE",error_type=type(exc).__name__,head=ctx[3],base=ctx[4])
                ctx=None
        if ctx and ctx[2] == "main" and lab == "android":
            # The build check and current signed-media audit remain mandatory.
            # Each API now independently verifies original material evidence.
            decision.update(reason="MAIN_REQUIRED_BUILD_AND_API_PROVENANCE",head=ctx[3],base=ctx[4])
        elif ctx and retry_material_failure(lab):
            decision.update(reason="MATERIAL_RETRY_REQUIRED",head=ctx[3],base=ctx[4])
        elif ctx:
            decision.update(reason="NO_EQUIVALENT_PRODUCER",head=ctx[3],base=ctx[4])
            for run, _, artifacts in producers(lab, ctx, block_failures=True,diagnostics=decision):
                paths = changes(run["head_sha"], ctx[3])
                old_sig = material_signature(run["head_sha"], lab, lambda path:nonimpact(lab,[path]),ctx)
                new_sig = material_signature(ctx[3], lab, lambda path:nonimpact(lab,[path]),ctx)
                if old_sig == new_sig:
                    decision.update(mode="NOT_EXECUTED_NO_IMPACT", source_run=run["id"],
                                    material_sha256=new_sig,
                                    source_head=run["head_sha"], head=ctx[3], base=ctx[4],
                                    changed_paths=sorted(paths),
                                    source_artifacts=[{"id":a["id"],"digest":a["digest"]}
                                        for a in artifacts if not a.get("expired", True)
                                        and DIGEST.fullmatch(a.get("digest") or "")])
                    break
            if decision["mode"]=="EXECUTE" and decision["reason"]=="EQUIVALENT_EXECUTION_ACTIVE":
                decision["mode"]="DEFERRED_EXISTING"
    except Exception as exc:
        decision.update(mode="EXECUTE",material_pass=False,reason="HISTORY_OR_PROOF_ERROR",error_type=type(exc).__name__)
        print("Incremental selection unavailable; executing lab:", type(exc).__name__)
    Path("ci-impact-decision.json").write_text(json.dumps(decision, indent=2)+"\n")
    output("run_lab", "true" if decision["mode"] == "EXECUTE" else "false")
    output("deferred", "true" if decision["mode"] == "DEFERRED_EXISTING" else "false")
    summary("CI impact: "+json.dumps(decision, sort_keys=True))
def same_native_inputs(old, new):
    # Compare blob identity, not timestamps or a user-provided assertion.
    return native_signature(old, NATIVE_INPUTS) == native_signature(new, NATIVE_INPUTS)
def build_step_passed(jobs, mode):
    name, step = {
        "arm64-v8a":("upstream (arm64, arm64-v8a)", "Build native SDK from the same pinned upstream revision"),
        "x86_64":("upstream (x64, x86_64)", "Build native SDK from the same pinned upstream revision"),
        "virtual":("virtual-sdk-x64", "Build distinct emulator-only x64 SDK"),
    }[mode]
    return any(j["name"] == name and any(s.get("name") == step and s.get("conclusion") == "success"
               for s in j.get("steps", [])) for j in jobs)
def sdk_files(z, names, mode):
    # Only the exact upstream output, with pinned revision and patch plus
    # a complete per-file SHA256 manifest. No unexpected or executable paths.
    payload = {"jars/"+x+".jar" for x in ("CHIPController", "CHIPInteractionModel",
        "OnboardingPayload", "AndroidPlatform", "libMatterJson", "libMatterTlv",
        "CHIPClusters", "CHIPClusterID")}
    payload |= {"jni/"+mode+"/"+x for x in ("libCHIPController.so", "libc++_shared.so")}
    expected = payload | {"LICENSE", "SHA256SUMS", "patch.sha256", "revision.txt"}
    if {n for n in names if not n.endswith("/")} != expected:
        raise ValueError("SDK file set")
    if z.read("revision.txt").decode().strip() != os.environ["CHIP_REV"]:
        raise ValueError("SDK revision")
    patch = Path("integrations/matter/android/commissioning-ipk.patch").read_bytes()
    if z.read("patch.sha256").decode().strip() != hashlib.sha256(patch).hexdigest():
        raise ValueError("SDK patch")
    rows = z.read("SHA256SUMS").decode("ascii").splitlines()
    if len(rows) != len(payload) or not all(re.fullmatch(r"[0-9a-f]{64}  [A-Za-z0-9_./+-]+", x) for x in rows):
        raise ValueError("SDK manifest")
    sums = {x[66:]:x[:64] for x in rows}
    if set(sums) != payload or not all(hashlib.sha256(z.read(p)).hexdigest() == d for p,d in sums.items()):
        raise ValueError("SDK file hash")
    if not all(z.read(p).startswith(b"\x7fELF" if p.endswith(".so") else b"PK") for p in payload):
        raise ValueError("SDK payload format")
    return {p:z.read(p) for p in expected}
def restore_native(mode, out):
    if mode not in {"arm64-v8a","x86_64","virtual"} or out.exists():
        raise ValueError("invalid native destination")
    result = None
    diagnostic={"mode":mode,"reason":"NO_COMPATIBLE_PRODUCER","candidate_application_pass":False}
    try:
        ctx = context(diagnostic, native=True)
        if ctx:
            diagnostic["reason"]="NO_COMPATIBLE_PRODUCER"
            for run, jobs, artifacts in native_producers(ctx,diagnostic):
                if not same_native_inputs(run["head_sha"], ctx[3]):
                    diagnostic.setdefault("incompatible_recipe",[]).append(run["id"])
                    continue
                if not build_step_passed(jobs, mode):
                    diagnostic.setdefault("not_original_build",[]).append(run["id"])
                    continue
                diagnostic.update(reason="VERIFYING_ARTIFACT",source_run=run["id"])
                name = "matter-virtual-native-emulator-only" if mode == "virtual" else "matter-sdk-"+mode
                artifact = next(a for a in artifacts if a["name"] == name and not a["expired"])
                # Verify producer identity and digest from official metadata and bytes.
                meta = api("/actions/artifacts/"+str(artifact["id"]))
                if (meta["id"] != artifact["id"] or meta["name"] != name or meta["expired"]
                    or meta["digest"] != artifact["digest"] or meta["workflow_run"]["id"] != run["id"]
                    or not DIGEST.fullmatch(meta["digest"])):
                    raise ValueError("artifact provenance mismatch")
                with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
                    archive = Path(tmp)/"input.zip"
                    api("/actions/artifacts/"+str(meta["id"])+"/zip", archive)
                    with checked_zip(archive, meta["digest"][7:]) as z:
                        names = safe_entries(z)
                        data = verify_virtual(z, names) if mode == "virtual" else sdk_files(z, names, mode)
                    target = Path(tmp)/"verified"
                    target.mkdir()
                    for p, raw in data.items():
                        dest = target/p
                        dest.parent.mkdir(parents=True, exist_ok=True)
                        dest.write_bytes(raw)
                    target.rename(out)
                result = {"mode":mode,"source_run":run["id"],"source_head":run["head_sha"],
                          "source_artifact":meta["id"],"sha256":meta["digest"],
                          "candidate_head":ctx[3],"candidate_application_pass":False}
                break
    except Exception as exc:
        # Never use partially restored or unverified bytes.
        if out.exists():
            shutil.rmtree(out)
        diagnostic.update(reason="VERIFICATION_ERROR",error_type=type(exc).__name__)
        print("Native reuse unavailable; building:", type(exc).__name__)
    if result:
        diagnostic.update(reason="VERIFIED_NATIVE_BYTES",source_run=result["source_run"],
                          source_artifact=result["source_artifact"],sha256=result["sha256"])
        Path("ci-native-reuse.json").write_text(json.dumps(result, indent=2)+"\n")
        summary("Verified native build reuse only: "+json.dumps(result))
    Path("ci-native-decision.json").write_text(json.dumps(diagnostic,indent=2)+"\n")
    summary("Native reuse decision: "+json.dumps(diagnostic,sort_keys=True))
    output("restored", "true" if result else "false")
if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "route" and sys.argv[2] in LABS:
        route(sys.argv[2])
    elif len(sys.argv) == 4 and sys.argv[1] == "restore-native":
        restore_native(sys.argv[2], Path(sys.argv[3]))
    else:
        raise SystemExit("invalid CI incremental command")

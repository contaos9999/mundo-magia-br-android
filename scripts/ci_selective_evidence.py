"""Read-only original material producer verification for selective routine CI.

No reuse chains, no borrowed signed private-media receipts, no new material PASS.
Explicit full campaigns, foreign repositories, invalid checkout or missing proof
execute normally. Original artifacts are verified again by the cumulative audit.
"""
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import sys
import tempfile
from datetime import timedelta
from urllib.parse import urlencode

from ci_incremental import context, git, is_ancestor, changes, checkout_from_log, REPO, SHA
from ci_material_inputs import split_recipe, ROUTING
from ci_private_media_equivalence import CONTROL_PATHS
from fetch_case_evidence import (client, require, time, signature, artifact_ids,
                                 verify_archive, extract)

REPO_ID = 1476775999
API_WORKFLOW = ".github/workflows/android.yml"
NATIVE_WORKFLOW = ".github/workflows/matter-native.yml"
APIS = (31, 33, 34, 35)
SDK = {
    "v1.4.2.0": ("native-matter", "06523c22640ceb8b89f9a11ff2325a4481a178a3"),
    "v1.6.1.0": ("native-matter-candidate", "3bcdd56ba54fb88b2afb4bfef575014671df7aa7"),
}
API_STEP = "Run reactivecircus/android-emulator-runner@v2"
API_GATE = "Resolve authenticated API evidence"
BUILD_GATE = "Resolve authenticated build evidence"
BUILD_STEP = "Build public Android binaries without private catalogue media"
NATIVE_GATE = "Resolve authenticated Linux Matter evidence"
MATERIAL_NATIVE = (
    "Test strict parser and replay ledger",
    "Install official Linux build prerequisites",
    "Build pinned CHIP tool and Linux software light",
    "Commission isolated software light and prove native control",
)
# Exact routing/evidence paths only; actual app, tests, dependencies, recipes,
# manifests, bindings and unrecognized paths remain material.
API_CONTROL = ROUTING | CONTROL_PATHS | frozenset({
    API_WORKFLOW, NATIVE_WORKFLOW, "README.md", "docs/auditoria/AUDITORIA_FASE_01.md",
    "scripts/ci_selective_evidence.py", "scripts/test_ci_selective_evidence.py",
    "scripts/fetch_case_evidence.py", "scripts/collect_case_evidence.py",
    "scripts/consolidate_case_evidence.py",
})
EXPR = "$" + "{{ "
def step_blocks(lines):
    start = lines.index("    steps:")
    header, blocks = lines[:start], []
    for line in lines[start + 1:]:
        if line.startswith("      - "):
            blocks.append([line])
        elif blocks:
            blocks[-1].append(line)
        elif line.strip():
            raise ValueError("Unknown step layout")
    return header, blocks

def strip_route_condition(block, identifier):
    prefix = "        if: " + EXPR + "steps." + identifier + ".outputs.execute == 'true'"
    out = []
    for line in block:
        if line == prefix + " }}":
            continue
        if line.startswith(prefix + " && (") and line.endswith(") }}"):
            line = "        if: " + EXPR + line[len(prefix + " && ("):-4] + " }}"
        out.append(line)
    return out

def api_recipe(raw):
    header, jobs = split_recipe(raw)
    job, blocks = step_blocks(jobs["android-instrumented"])
    result = []
    for block in blocks:
        if block[0] == "      - name: " + API_GATE:
            continue
        result.extend(strip_route_condition(block, "api-reuse"))
    # Normalize only the exact routing wrappers, not actual build/test commands.
    build_header, build_blocks = step_blocks(jobs["build"])
    build_header = [line.replace("!cancelled() && needs.ci-scope.result == 'success' && !(", "!cancelled() && !(") if line.startswith("    if: ") else line for line in build_header]
    build_header = [line for line in build_header if line not in (
        "    outputs:",
        "      material: " + EXPR + "steps.build-reuse.outputs.execute }}",
        "      api_plan: " + EXPR + "steps.build-reuse.outputs.api_plan }}")]
    build_result = []
    for block in build_blocks:
        if block[0] in ("      - name: " + BUILD_GATE,
                        "      - name: Publish historical build reference"):
            continue
        build_result.extend(strip_route_condition(block, "build-reuse"))
    result = [line for line in result if line not in (
        "          MMB_BUILD_EXECUTED: " + EXPR + "needs.build.outputs.material }}",
        "          MMB_API_PLAN: " + EXPR + "needs.build.outputs.api_plan }}")]
    # These full-history checkouts already contain the candidate commit.
    # An explicit shallow fetch would truncate ancestry for the verifier.
    # Normalize only this exact read-only identity probe, not build commands.
    lines=header + build_header + ["    steps:"] + build_result + job + result
    lines=[('          git fetch --no-tags --depth=1 origin "$MMB_PR_HEAD"'
            if line == '          git cat-file -e "$MMB_PR_HEAD^{commit}"' else line)
           for line in lines]
    return "\n".join(lines)

def native_recipe(raw):
    header, jobs = split_recipe(raw)
    # Only the exact historical routing env can be removed.
    header = [x for x in header if x not in ("env:",) and not
              x.startswith("  REUSE_MATTER_EVIDENCE: ")]
    require(set(jobs) == {"native-matter"}, "Unknown Linux job topology")
    job, blocks = step_blocks(jobs["native-matter"])
    job = [x for x in job if not x.startswith("    if: ")]
    result, seen = [], []
    for block in blocks:
        title = block[0].removeprefix("      - name: ")
        if title in MATERIAL_NATIVE:
            seen.append(title)
            result.extend(strip_route_condition(
                [x for x in block if x != "        if: env.REUSE_MATTER_EVIDENCE != 'true'"],
                "native-reuse"))
        elif title in (NATIVE_GATE, "Verify and reuse unchanged Linux native laboratory evidence",
                       "Publish sanitized native Matter observations"):
            continue
        elif block[0] in ("      - uses: actions/checkout@v4", "      - uses: actions/checkout@v5"):
            continue
        else:
            raise ValueError("Unknown Linux material step")
    require(tuple(seen) == MATERIAL_NATIVE, "Linux recipe incomplete")
    return "\n".join(header + job + result)

def regular_control(ref, path):
    raw = git("ls-tree", ref, "--", path)
    return not raw or raw.startswith(b"100644 blob ") or raw.startswith(b"100755 blob ")

def equivalent(old, head, workflow):
    if not SHA.fullmatch(old) or not SHA.fullmatch(head) or not is_ancestor(old, head):
        return False
    first = git("show", old + ":" + workflow).decode("utf-8")
    second = git("show", head + ":" + workflow).decode("utf-8")
    if workflow == API_WORKFLOW:
        paths = changes(old, head)
        return (paths <= API_CONTROL and all(regular_control(old, p) and regular_control(head, p)
                for p in paths) and api_recipe(first) == api_recipe(second))
    return (git("rev-parse", old + ":integrations/matter") ==
            git("rev-parse", head + ":integrations/matter") and
            native_recipe(first) == native_recipe(second))

def verified_repo(run, workflow):
    return (run.get("path") == workflow and run.get("event") == "pull_request"
            and run.get("repository", {}).get("id") == REPO_ID
            and run.get("head_repository", {}).get("id") == REPO_ID
            and run.get("repository", {}).get("full_name") == REPO
            and run.get("head_repository", {}).get("full_name") == REPO
            and SHA.fullmatch(run.get("head_sha", "")) is not None)

def original_checkout(get, run, job, log):
    # PR association may disappear after merge. The first checkout command,
    # immutable run head, and actual two-parent Git commit are authoritative.
    raw = log.encode("utf-8")
    lines = log.splitlines()
    first = next((x for x in lines if "[command]" in x and "git checkout " in x), "")
    match = re.search(r"git checkout --progress --force refs/remotes/pull/([1-9][0-9]*)/merge(?:\s|$)", first)
    require(match is not None, "Missing original merge checkout")
    number = int(match.group(1))
    checkout = checkout_from_log(raw, number)
    require(checkout is not None, "Invalid original checkout log")
    commit = get("git/commits/" + checkout)
    parents = [p["sha"] for p in commit["parents"]]
    old = run["head_sha"]
    require(commit["sha"] == checkout and len(parents) == 2 and parents[1] == old
            and is_ancestor(parents[0], old), "Invalid original merge parents")
    require(commit["tree"]["sha"] == git("rev-parse", old + "^{tree}").decode().strip(),
            "Original tested tree differs from source head")
    require(job["run_id"] == run["id"] and job["head_sha"] == old,
            "Original job identity mismatch")
    return checkout, parents[0], number

def latest_job(get, run, name):
    attempt = run["run_attempt"]
    require(type(attempt) is int and 1 <= attempt <= 20, "Invalid attempt")
    selected = None
    for n in range(1, attempt + 1):
        page = get(f"actions/runs/{run['id']}/attempts/{n}/jobs?per_page=100")
        require(page["total_count"] == len(page["jobs"]), "Incomplete attempt inventory")
        rows = [j for j in page["jobs"] if j["name"] == name]
        require(len(rows) <= 1, "Duplicate job")
        if not rows:
            continue
        j = rows[0]
        require(j["run_id"] == run["id"] and j["head_sha"] == run["head_sha"]
                and j["run_attempt"] == n, "Job identity mismatch")
        if selected and j["started_at"] == selected["started_at"]:
            require(signature(j) == signature(selected), "Inconsistent carried job")
            continue
        if selected:
            require(time(j["started_at"]) > time(selected["completed_at"]), "Overlapping jobs")
        selected = j
    return selected

def passed_step(job, name):
    steps = [s for s in job.get("steps", []) if s.get("name") == name]
    return len(steps) == 1 and steps[0].get("conclusion") == "success"

def source_upload(get, run, job, name, identifier, size):
    page = get(f"actions/runs/{run['id']}/artifacts?per_page=100")
    require(page["total_count"] == len(page["artifacts"]), "Incomplete artifact inventory")
    rows = [a for a in page["artifacts"] if a["id"] == identifier]
    require(len(rows) == 1, "Original artifact not unique")
    meta = get(f"actions/artifacts/{identifier}")
    require(all(meta[k] == rows[0][k] for k in ("id", "name", "digest", "size_in_bytes",
                                              "expired", "workflow_run")), "Artifact metadata differs")
    data = get(f"actions/artifacts/{identifier}/zip", binary=True)
    digest = verify_archive(meta, data, name, identifier, size, job, str(run["id"]),
                            run["head_sha"], REPO_ID)
    return data, {"id": identifier, "digest": digest}

def native_upload(job, log, name, *step_names):
    step_names = step_names or ("Publish sanitized native Matter observations",)
    windows = [(time(s["started_at"]), time(s["completed_at"]) + timedelta(seconds=1))
               for s in job["steps"] if s["name"] in step_names
               and s["conclusion"] == "success"]
    pattern = re.compile(r"(\S+) Artifact " + re.escape(name) +
                         r" has been successfully uploaded! Final size is (\d+) bytes\. Artifact ID is (\d+)")
    matches = [m for line in log.splitlines() if (m := pattern.fullmatch(line))]
    require(len(matches) == 1, "Ambiguous native upload")
    stamp, size, identifier = matches[0].groups()
    require(any(a <= time(stamp) < b for a, b in windows), "Upload outside native producer")
    return int(identifier), int(size)

def original(get, run, job, ctx, workflow, key, destination):
    require(verified_repo(run, workflow) and run["status"] == "completed"
            and run["id"] != int(os.environ["GITHUB_RUN_ID"])
            and equivalent(run["head_sha"], ctx[3], workflow), "Ineligible original run")
    require(job["status"] == "completed" and job["conclusion"] == "success",
            "Original producer failed")
    steps = ((BUILD_STEP if key == "build" else API_STEP),) if workflow == API_WORKFLOW else MATERIAL_NATIVE
    require(all(passed_step(job, s) for s in steps), "Not an original material execution")
    log = get(f"actions/jobs/{job['id']}/logs", binary=True).decode("utf-8", "replace")
    checkout, base, number = original_checkout(get, run, job, log)
    source = {"run": run["id"], "head": run["head_sha"], "checkout": checkout,
              "base": base, "pr": number, "job": job["id"], "attempt": job["run_attempt"],
              "disposition": "VERIFIED_HISTORICAL_EQUIVALENCE", "new_material_pass": False}
    if workflow == API_WORKFLOW:
        uploads = artifact_ids(job, log)
        records = {}
        for name, (identifier, size) in uploads.items():
            data, records[name] = source_upload(get, run, job, name, identifier, size)
            extract(data, destination / name)
        if key == "build":
            name = "unsigned-release-provenance"
            identifier, size = native_upload(job, log, name, "Run actions/upload-artifact@v4", "Run actions/upload-artifact@v6")
            data, records[name] = source_upload(get, run, job, name, identifier, size)
            extract(data, destination / name)
            release = destination / name / "unsigned-release-provenance.txt"
            lines = release.read_text().splitlines()
            require(lines[:4] == [f"head={source['head']}", f"base={base}",
                                  f"checkout={checkout}", f"run={run['id']}"]
                    and any(re.fullmatch(r"[0-9a-f]{64}  .+\.apk", x) for x in lines),
                    "Original release provenance mismatch")
            folder = destination / "case-evidence-jvm"
            receipts = list(folder.rglob("case-evidence-jvm.json"))
            require(len(receipts) == 1, "Missing original JVM receipt")
            receipt = json.loads(receipts[0].read_text())
            require((receipt["head"], receipt["baseSha"], receipt["testedCheckout"],
                     receipt["eventSha"], receipt["run"], receipt["attempt"],
                     receipt["api"], receipt["stage"])
                    == (source["head"], base, checkout, checkout, str(run["id"]),
                        str(job["run_attempt"]), "", "jvm")
                    and not receipt["missing"] and not receipt["nonpassing"]
                    and "historicalJvmSource" not in receipt, "Original JVM receipt invalid")
            require(any(folder.rglob("*.xml")), "Missing original JVM XML")
            source["artifacts"] = records
            return source
        receipt_name = f"case-evidence-android-{key}"
        receipt_files = list((destination / receipt_name).rglob("case-evidence-android.json"))
        require(len(receipt_files) == 1, "Missing original case receipt")
        receipt = json.loads(receipt_files[0].read_text())
        require((receipt["head"], receipt["baseSha"], receipt["testedCheckout"],
                 receipt["eventSha"], receipt["run"], receipt["attempt"], receipt["api"], receipt["stage"])
                == (source["head"], base, checkout, checkout, str(run["id"]),
                    str(job["run_attempt"]), str(key), "android")
                and not receipt["missing"] and not receipt["nonpassing"]
                and "publicXmlSource" not in receipt, "Original receipt identity/coverage mismatch")
        require(any((destination / f"android-test-results-{key}").rglob("*.xml")),
                "Missing original XML")
        source["artifacts"] = records
    else:
        name = f"native-matter-https-evidence-{key}"
        identifier, size = native_upload(job, log, name)
        data, record = source_upload(get, run, job, name, identifier, size)
        extract(data, destination / name)
        folder = destination / name
        # upload-artifact may retain the workspace path when its configured
        # paths share only a higher-level ancestor. Require exactly one file;
        # a reused-reference.json or any second payload is still forbidden.
        files = [p for p in folder.rglob("*") if p.is_file()]
        require(len(files) == 1 and files[0].name == "matter-native-evidence.json",
                "Unexpected original Linux archive")
        proof = json.loads(files[0].read_text())
        target = folder / "matter-native-evidence.json"
        if files[0] != target:
            shutil.copyfile(files[0], target)
        require(proof.get("sdkRevision") == SDK[key][1]
                and proof.get("device") == "connectedhomeip Linux software light"
                and proof.get("transport") == "HTTPS with an isolated, ephemeral trust anchor"
                and isinstance(proof.get("observations"), list)
                and len(proof["observations"]) == 6, "Original native evidence invalid")
        source["artifacts"] = {name: record}
    return source

def choose(get, ctx, workflow, key, destination):
    name = ("build" if key == "build" else f"android-instrumented ({key})") if workflow == API_WORKFLOW else SDK[key][0]
    url = "actions/workflows/" + workflow.rsplit("/", 1)[-1] + "/runs?" + urlencode(
        {"event": "pull_request", "per_page": 15})
    runs = get(url)["workflow_runs"]
    for row in sorted(runs, key=lambda x: x["id"], reverse=True):
        if row["id"] == int(os.environ["GITHUB_RUN_ID"]) or not verified_repo(row, workflow):
            continue
        try:
            same = equivalent(row["head_sha"], ctx[3], workflow)
        except Exception:
            continue
        if not same:
            continue
        if row["status"] != "completed":
            continue
        run = get(f"actions/runs/{row['id']}")
        require(run["id"] == row["id"] and run["head_sha"] == row["head_sha"],
                "Mutable source identity")
        job = latest_job(get, run, name)
        if job is None or job["conclusion"] == "skipped":
            continue
        # A newer failed producer on equivalent inputs invalidates older proof.
        if job["conclusion"] != "success":
            return None
        step = (BUILD_STEP if key == "build" else API_STEP) if workflow == API_WORKFLOW else MATERIAL_NATIVE[-1]
        if not passed_step(job, step):
            # An already reused verification job is never a new source.
            marker = (BUILD_GATE if key == "build" else API_GATE) if workflow == API_WORKFLOW else NATIVE_GATE
            if passed_step(job, marker):
                continue
            return None
        return original(get, run, job, ctx, workflow, key, destination)
    return None

def files_digest(folder):
    return {str(p.relative_to(folder)): hashlib.sha256(p.read_bytes()).hexdigest()
            for p in folder.rglob("*") if p.is_file()}

def audit_api(get, key, receipt, current_job, folder):
    source = receipt.get("publicXmlSource")
    if not passed_step(current_job, API_GATE):
        require(source is None, "Unexpected historical source marker")
        return None
    if source is None:
        require(passed_step(current_job, API_STEP), "No material execution or original proof")
        return None
    require(not passed_step(current_job, API_STEP), "Ambiguous material and reuse execution")
    ctx = context(routine=True)
    require(ctx is not None, "Current reuse context invalid")
    run = get(f"actions/runs/{source['run']}")
    require(run["id"] == source["run"], "Original run ID mismatch")
    job = latest_job(get, run, f"android-instrumented ({key})")
    require(job is not None, "Original producer disappeared")
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        actual = original(get, run, job, ctx, API_WORKFLOW, key, root)
        require(actual == source, "Historical reference differs from authenticated source")
        require(files_digest(root / f"android-test-results-{key}") == files_digest(folder),
                "Reuploaded XML differs from original bytes")
    return actual

def jvm_xml(folder):
    files = list(folder.rglob("*.xml"))
    require(files and len({p.name for p in files}) == len(files), "Missing or duplicate JVM XML")
    return {p.name: hashlib.sha256(p.read_bytes()).hexdigest() for p in files}

def original_from_ref(get, ctx, workflow, key, source, root):
    run = get(f"actions/runs/{source['run']}")
    require(run["id"] == source["run"], "Original run ID mismatch")
    name = "build" if key == "build" else f"android-instrumented ({key})"
    job = latest_job(get, run, name)
    require(job is not None, "Original producer disappeared")
    actual = original(get, run, job, ctx, workflow, key, root)
    require(actual == source, "Historical reference differs from authenticated source")
    return actual

def audit_build(get, receipt, job, folder):
    source = receipt.get("historicalJvmSource")
    if source is None:
        if passed_step(job, BUILD_GATE):
            require(passed_step(job, BUILD_STEP) or
                    passed_step(job, "Build and verify the app with canonical offline narration"),
                    "Missing actual build or historical proof")
        return None
    require(passed_step(job, BUILD_GATE) and not passed_step(job, BUILD_STEP),
            "Ambiguous build provenance")
    ctx = context(routine=True)
    require(ctx is not None and ctx[2] == "main", "Invalid historical build context")
    with tempfile.TemporaryDirectory() as tmp:
        root = Path(tmp)
        actual = original_from_ref(get, ctx, API_WORKFLOW, "build", source, root)
        require(jvm_xml(root / "case-evidence-jvm") == jvm_xml(folder),
                "Reuploaded JVM XML differs from original bytes")
        return actual

def prior_material_failure(get, name):
    attempt = int(os.environ.get("GITHUB_RUN_ATTEMPT", "1"))
    if attempt <= 1:
        return False
    run = get("actions/runs/" + os.environ["GITHUB_RUN_ID"])
    previous = dict(run, run_attempt=attempt-1)
    job = latest_job(get, previous, name)
    return bool(job and job["conclusion"] != "success")

def build_gate():
    # A historical build never provides PIN/APK outputs to a real emulator.
    # Only omit compilation if all four API sources are already authenticated.
    plan = {}
    marker = Path("ci-jvm-source.json")
    dest = Path("core/domain/build/test-results/test")
    source = None
    require(not marker.exists() and not dest.exists(), "Unclean build evidence destination")
    try:
        ctx = context(routine=True)
        if (ctx and ctx[2] == "main" and int(os.environ.get("GITHUB_RUN_ATTEMPT", "1")) == 1
                and Path("matrizes/catalogue62-1/criterios_certificacao.csv").is_file()):
            get = client(REPO, os.environ["GH_TOKEN"])
            with tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                for api in APIS:
                    proof = choose(get, ctx, API_WORKFLOW, api, root / str(api))
                    if not proof:
                        break
                    plan[str(api)] = proof
                if set(plan) == {str(api) for api in APIS}:
                    source = choose(get, ctx, API_WORKFLOW, "build", root / "build")
                    if source:
                        folder = root / "build" / "case-evidence-jvm"
                        xmls = list(folder.rglob("*.xml"))
                        require(len({p.name for p in xmls}) == len(xmls), "Duplicate JVM XML")
                        dest.mkdir(parents=True)
                        for file in xmls:
                            shutil.copyfile(file, dest / file.name)
                        marker.write_text(json.dumps(source, indent=2) + "\n")
    except Exception as exc:
        source = None
        marker.unlink(missing_ok=True)
        if dest.exists():
            shutil.rmtree(dest)
        print("Historical build unavailable; execute:", type(exc).__name__)
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
        out.write("execute=" + ("false" if source else "true") + "\n")
        out.write("api_plan=" + json.dumps(plan if source else {}, separators=(",", ":")) + "\n")
    print(json.dumps(source or {"disposition": "EXECUTE", "new_material_pass": False}))

def main():
    if sys.argv[1:] == ["build"]:
        build_gate()
        return
    kind, key = sys.argv[1:]
    require(kind in ("android", "native"), "Unknown routing mode")
    if kind == "android":
        key = int(key)
        require(key in APIS, "Unknown API")
    else:
        require(key in SDK, "Unknown native SDK")
    workflow = API_WORKFLOW if kind == "android" else NATIVE_WORKFLOW
    source = None
    destination = (Path("app/build/outputs/androidTest-results/connected")
                   if kind == "android" else Path("matter-native-evidence.json"))
    marker = Path("ci-api-source.json" if kind == "android" else "reused-reference.json")
    require(not marker.exists() and not destination.exists(), "Unclean evidence destination")
    try:
        ctx = context(routine=True)
        if ctx:
            get = client(REPO, os.environ["GH_TOKEN"])
            with tempfile.TemporaryDirectory() as tmp:
                root = Path(tmp)
                if kind == "android" and os.environ.get("MMB_BUILD_EXECUTED") == "false":
                    plan = json.loads(os.environ["MMB_API_PLAN"])
                    source = original_from_ref(get, ctx, workflow, key, plan[str(key)], root)
                elif not (kind == "android" and prior_material_failure(get, f"android-instrumented ({key})")):
                    source = choose(get, ctx, workflow, key, root)
                if source:
                    if kind == "android":
                        destination.parent.mkdir(parents=True, exist_ok=True)
                        shutil.copytree(root / f"android-test-results-{key}", destination)
                    else:
                        shutil.copyfile(root / f"native-matter-https-evidence-{key}" /
                                        "matter-native-evidence.json", destination)
                    marker.write_text(json.dumps(source, indent=2) + "\n")
    except Exception as exc:
        source = None
        marker.unlink(missing_ok=True)
        if destination.is_dir():
            shutil.rmtree(destination)
        elif destination.exists():
            destination.unlink()
        print("Historical evidence unavailable; execute:", type(exc).__name__)
    require(not (kind == "android" and os.environ.get("MMB_BUILD_EXECUTED") == "false" and not source),
            "Historical build cannot supply a real emulator; source unavailable, re-run with material build")
    with Path(os.environ["GITHUB_OUTPUT"]).open("a") as out:
        out.write("execute=" + ("false" if source else "true") + "\n")
    print(json.dumps(source or {"disposition": "EXECUTE", "new_material_pass": False}))

if __name__ == "__main__":
    main()

"""Versioned, fail-closed projection of material inputs, distinct from routing.

Git object identities include file mode, path and content. The workflow
projection strips only the precisely known impact gate wrapper and its job;
arbitrary job/step conditions, commands, images, env and versions are retained.
"""
import hashlib
import os
from pathlib import Path
import re
import subprocess

SPECIALIZED = ("matter-android-sdk", "offline-narration", "historical-upgrade")
ALL_LABS = ("android", "security") + SPECIALIZED
ROUTING = frozenset({
    "scripts/ci_incremental.py", "scripts/test_ci_incremental.py",
    "scripts/ci_material_inputs.py", "scripts/test_ci_material_inputs.py",
    "scripts/ci_scope.py", "scripts/test_ci_scope.py",
    "scripts/test_native_restore_live.py", "scripts/test_android_retry_live.py",
    ".github/workflows/ci-specialized.yml",
    ".github/workflows/ci-incremental-test.yml",
    "docs/ci/CI_INCREMENTAL.md", "docs/ci/CI_ECO.md",
})
WORKFLOWS = frozenset(".github/workflows/"+lab+".yml" for lab in ALL_LABS)
GATE_SUFFIX = " && needs.impact-scope.result == 'success' && needs.impact-scope.outputs.run_lab == 'true'"
JOB = re.compile(r"^  ([a-z0-9-]+):\s*$")
def git_command(*args):
    # Trust only the actual runner workspace. The checkout action's temporary
    # HOME may lose its safe.directory when a host-owned mount enters a container.
    prefix=["git"]
    workspace=os.getenv("GITHUB_WORKSPACE")
    if os.getenv("GITHUB_ACTIONS")=="true" and workspace:
        root=Path(workspace).resolve(strict=True)
        if Path.cwd().resolve()!=root or not (root/".git").exists():
            raise ValueError("unexpected Git workspace")
        prefix+=["-c","safe.directory="+str(root)]
    return prefix+list(args)
def git(*args):
    return subprocess.check_output(git_command(*args), stderr=subprocess.PIPE)
def workflow_path(lab):
    if lab not in ALL_LABS:
        raise ValueError("unknown lab")
    return ".github/workflows/"+lab+".yml"
def split_recipe(source):
    lines = source.splitlines()
    start = lines.index("jobs:")
    # Permissions and environment are material; the exact added read-only
    # Actions permission is needed for the router, not a build input.
    first = lines.index("permissions:")
    header = [x for x in lines[first:start] if x != "  actions: read"]
    if not all(x.strip() for x in header):
        # Blank lines have no YAML semantics.
        header = [x for x in header if x.strip()]
    jobs = {}
    current = None
    for line in lines[start+1:]:
        match = JOB.fullmatch(line)
        if match:
            current = match[1]
            if current in jobs:
                raise ValueError("duplicate job")
            jobs[current] = []
        elif current is None:
            if line.strip():
                raise ValueError("unknown workflow structure")
        else:
            jobs[current].append(line)
    return header, jobs
def strip_gate(lines):
    out = []
    for line in lines:
        if line == "    needs: impact-scope":
            continue
        if line.startswith("    needs: [impact-scope, ") and line.endswith("]"):
            tail = line[len("    needs: [impact-scope, "):-1]
            line = "    needs: " + (tail if "," not in tail else "["+tail+"]")
        if line.startswith("    if: \u0024{{ (") and line.endswith(GATE_SUFFIX+" }}"):
            old = line[len("    if: \u0024{{ ("):-len(GATE_SUFFIX+" }}")]
            if not old.endswith(")"):
                raise ValueError("unexpected condition")
            line = "    if: \u0024{{ "+old[:-1]+" }}"
        if line == "    if: \u0024{{ needs.impact-scope.result == 'success' && needs.impact-scope.outputs.run_lab == 'true' }}":
            continue
        out.append(line)
    return out
def recipe(source, lab, native=False):
    header, jobs = split_recipe(source)
    if native:
        if lab != "matter-android-sdk":
            raise ValueError("native lab mismatch")
        required = ("java-deps","upstream","virtual-sdk-x64")
    elif lab == "security":
        required = ("dependency-scan",)
    else:
        required = tuple(n for n in jobs if n not in {"ci-scope","impact-scope","evidence-pending"})
    if not required or not set(required) <= jobs.keys():
        raise ValueError("missing material jobs")
    return "\n".join(header + [part for name in required for part in
                               ["  "+name+":"]+strip_gate(jobs[name])])
# Reviewed, exact F04 contract transition. Not a path allowlist for future
# production changes: any other blob/mode remains material. Migration exercises
# actual APK replacement, DB schemas, DAO, backup, PIN and persisted fixtures;
# this delta only changes an in-memory candidate and local guide/tutor checks.
# Dependency resolution uses unchanged Gradle inputs; SAST remains real.
# Android, packaged narration and Matter app integration are NOT exempted.
F04_CONTRACT_EQUIVALENCE = {
    "app/src/main/java/br/com/mundomagia/app/IndependentV1Panel.kt": ("46b22a9dc693fb79cf839cf20aed139fc8ef1cf4", "f847499fc2760e2c48694d119332e8dae4e193dd"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/CataloguePractice.kt": ("6855c8c4b4c3a11a9b78a8ec98794e1b979495a2", "50d62af688707faf95525baf4faa7820a72bfa71"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/Foundation.kt": ("829000b8f101b73cacf813c8f9160cce9133139f", "d564c06733cb2a49334f0ad0e6d57007a929a275"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/LocalTutor.kt": ("6e53001b2daf38bc097d4ca87a66f2769558d3d6", "f342410344814ade7b7168cc4e3427aef70cf286"),
    "core/domain/src/test/kotlin/br/com/mundomagia/domain/CataloguePracticeTest.kt": ("fcd583871dd0c926dd04ef0947529e9d71c1c06b", "2d668ec10bb356760765f4955cb7477677ed4a36"),
    "core/domain/src/test/kotlin/br/com/mundomagia/domain/LocalTutorTest.kt": ("3543dfe914ca8f0f399bb3eb154d6ba7c7fd0566", "6e50f0ccede1ea77b3ab5bf8ad27e34cf793133b"),
    "docs/auditoria/gesture-first-bindings.json": ("ca17d7e271fddfca3c3643f0520b74ffa4b07cfc", "6423ec48872f2221732dd6e019606589cce26d69"),
}
# Exact F05 accessibility-only transition: modifier dimensions/imports in three
# Compose panels. No persisted fields, fixture logic, SDK or dependency graph
# changes. Matter instrumentation does not launch or inspect these panels.
# Android and packaged narration must still run on the corrected UI.
F05_TOUCH_TARGET_EQUIVALENCE = {
    "app/src/main/java/br/com/mundomagia/app/LocalBackupPanel.kt": ("9696398dc7e4a3ae9b9d04c6948120d48b211e8b", "0f62e66393c966badb09a18ecbdf400f0846b399"),
    "app/src/main/java/br/com/mundomagia/app/IndependentV1Panel.kt": ("c2d4523d3300429aaa53651ff90a0a44da50b397", "eb8a888c2d9d6a6b7738aeb68708ca94b1c1606e"),
    "app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt": ("1826e2a35669b5b03ec0415300c1bc54355d7454", "0000bc26987d68087f5b58e7e38a71b6789cd2d9"),
}
def scoped_entry(lab, name, meta, path):
    if lab in {"historical-upgrade", "security", "matter-android-sdk"} and name in F05_TOUCH_TARGET_EQUIVALENCE:
        old,new=F05_TOUCH_TARGET_EQUIVALENCE[name]
        if meta==("100644 blob "+new).encode():
            meta=("100644 blob "+old).encode()
    if lab in {"historical-upgrade", "security"} and name in F04_CONTRACT_EQUIVALENCE:
        old,new=F04_CONTRACT_EQUIVALENCE[name]
        if meta==("100644 blob "+new).encode():
            return ("100644 blob "+old).encode()+b"\t"+path
    return meta+b"\t"+path
def material_signature(ref, lab, allowed):
    own = workflow_path(lab)
    raw = git("ls-tree","-r","-z",ref)
    h = hashlib.sha256(b"mmb-material-inputs-v2\0"+lab.encode()+b"\0")
    seen = set()
    for entry in raw.split(b"\0"):
        if not entry:
            continue
        meta,path = entry.split(b"\t",1)
        name = path.decode("utf-8","strict")
        if name in seen:
            raise ValueError("duplicate tree path")
        seen.add(name)
        if name == own:
            # Include workflow file mode and projected recipe.
            h.update(meta.split(b" ",1)[0]+b"\t"+path+b"\0")
            h.update(recipe(git("show",ref+":"+own).decode("utf-8"),lab).encode()+b"\0")
        elif name in ROUTING or name in WORKFLOWS or allowed(name):
            continue
        else:
            h.update(scoped_entry(lab,name,meta,path)+b"\0")
    if own not in seen:
        raise ValueError("missing workflow")
    return h.hexdigest()
def native_signature(ref, paths):
    own=workflow_path("matter-android-sdk")
    h=hashlib.sha256(b"mmb-native-inputs-v2\0")
    h.update(recipe(git("show",ref+":"+own).decode("utf-8"),"matter-android-sdk",native=True).encode()+b"\0")
    for p in paths:
        h.update(p.encode()+b"\0"+git("rev-parse",ref+":"+p)+b"\0")
    return h.hexdigest()

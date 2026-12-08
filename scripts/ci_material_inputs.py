"""Versioned, fail-closed projection of material inputs, distinct from routing.

Git object identities include file mode, path and content. The workflow
projection strips only the precisely known impact gate wrapper and its job;
arbitrary job/step conditions, commands, images, env and versions are retained.
"""
import hashlib
import re
import subprocess

SPECIALIZED = ("matter-android-sdk", "offline-narration", "historical-upgrade")
ALL_LABS = ("android", "security") + SPECIALIZED
ROUTING = frozenset({
    "scripts/ci_incremental.py", "scripts/test_ci_incremental.py",
    "scripts/ci_material_inputs.py", "scripts/test_ci_material_inputs.py",
    "scripts/ci_scope.py", "scripts/test_ci_scope.py",
    ".github/workflows/ci-specialized.yml",
    ".github/workflows/ci-incremental-test.yml",
    "docs/ci/CI_INCREMENTAL.md", "docs/ci/CI_ECO.md",
})
WORKFLOWS = frozenset(".github/workflows/"+lab+".yml" for lab in ALL_LABS)
GATE_SUFFIX = " && needs.impact-scope.result == 'success' && needs.impact-scope.outputs.run_lab == 'true'"
JOB = re.compile(r"^  ([a-z0-9-]+):\s*$")
def git(*args):
    return subprocess.check_output(["git", *args], stderr=subprocess.DEVNULL)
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
            h.update(entry+b"\0")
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

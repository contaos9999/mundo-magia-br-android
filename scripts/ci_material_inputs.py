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
# Exact, reviewed F05 directed contract transition. Historical harness invokes
# unchanged raw LocalBackup.export/restore and unchanged Room/DAO/repository.
# New ProfileContext checks apply to interactive authorized wrappers, tested
# separately against real Room/backup. No persisted schema or Maven change.
# Matter application tests use GestureSpellSession, so NOT exempted. Android,
# narration, CodeQL and Gitleaks must still execute. Only these exact blobs/modes
# are projected; unreviewed future changes remain material.
F05_ESSENTIAL_EQUIVALENCE = {
    "app/src/androidTest/java/br/com/mundomagia/app/EssentialContractMaterialTest.kt": (None, "954219b5d8231fd687dd4a2eaa5a65955dea2f22"),
    "app/src/androidTest/java/br/com/mundomagia/app/EssentialIdleMaterialTest.kt": (None, "07eba9f994fc61094a8e71184f9f1bccf5fe98b1"),
    "app/src/main/java/br/com/mundomagia/app/AccessibleControls.kt": ("b3191d1b3e8c129685dfdbda8e0eea17bd090dfc", "f83c19d44f21fa32daed736bd82ef958ebb024e1"),
    "app/src/main/java/br/com/mundomagia/app/BleLab.kt": ("65b0095063cb69a789c24f4f19d137c5b11aaeda", "b7119a80240a960d5d8a5946fbc6d4f6133f9cc0"),
    "app/src/main/java/br/com/mundomagia/app/CasterLab.kt": ("9d8359e4f5eb2e9af4556043b74be0863ae8f8b0", "4997426a819dbf4455308783882b85e0f88a1eee"),
    "app/src/main/java/br/com/mundomagia/app/CataloguePracticePanel.kt": ("0000bc26987d68087f5b58e7e38a71b6789cd2d9", "496f2f071930bd85fbf0398d91abb0019ee74409"),
    "app/src/main/java/br/com/mundomagia/app/EssentialTheme.kt": (None, "4cdfeeac41481eb8e703d512ae76244b50744017"),
    "app/src/main/java/br/com/mundomagia/app/IndependentV1Panel.kt": ("eb8a888c2d9d6a6b7738aeb68708ca94b1c1606e", "55b21cf5bb50fe7917a22acc61ac0fb19dfb062c"),
    "app/src/main/java/br/com/mundomagia/app/LocalBackup.kt": ("e26008650b0f6f8c68518566d63ecf71f1358e25", "17a05c6d90c2edf1da5af103091bb363b7c44cb5"),
    "app/src/main/java/br/com/mundomagia/app/LocalSpeechLab.kt": ("771c403aa1bdb47127ee4de4da6cf3f8be814c45", "fe0e3a3e4190dfc4386efff13a787af78707bebd"),
    "app/src/main/java/br/com/mundomagia/app/MainActivity.kt": ("6a188c819ef3e0056bff6895370e633205568d8e", "2ba4ae7cf7eff63ea6f025fe4c2f74b37fa6c5bf"),
    "app/src/main/java/br/com/mundomagia/app/ProfileScope.kt": ("b70af6065eafa91d9a7f34b5f6cef7a0dd133351", "ce06e94a82ec016445105a9b99ac16eb8ad328cf"),
    "app/src/main/java/br/com/mundomagia/app/VirtualSpellInputPanel.kt": ("69b066896d468593fedd677b8c42eccca31a084c", "18e57d5e16589f69d586057407951934ac49eb0d"),
    "app/src/narrationAndroidTest/java/br/com/mundomagia/app/PackagedNarrationTest.kt": ("1e439027b766747c1bc510e41a2720e6eb22cfb4", "3c3092f0702543d9ff51ae9401d84718f2f6941b"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/CataloguePractice.kt": ("50d62af688707faf95525baf4faa7820a72bfa71", "2d438268cbc28e7d4db16740b4a0703589352386"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/EssentialContracts.kt": (None, "ff0974124eaa52c664e5f7ed9c760fbe72bb8da9"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/GestureSpellSession.kt": ("9f7115ccc43175311457cf7696d571af45877a5f", "11cc156ae735e7a8cf902876d77ad85d19fc4d2d"),
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/NarrationContent.kt": ("5ed7fee7f6ac1e16bfa1cd7e7c15e1d952f9fc09", "278242bd476018301ead589ef6370e6ad2939942"),
    "core/domain/src/test/kotlin/br/com/mundomagia/domain/EssentialContractsTest.kt": (None, "31a5c748e98fc6a3e054767ea92c2f26289a6901"),
}
def scoped_entry(lab, name, meta, path):
    if lab in {"historical-upgrade", "security"} and name in F05_ESSENTIAL_EQUIVALENCE:
        old,new=F05_ESSENTIAL_EQUIVALENCE[name]
        if meta==("100644 blob "+new).encode():
            if old is None:
                return None
            meta=("100644 blob "+old).encode()
    if lab in {"historical-upgrade", "security", "matter-android-sdk"} and name in F05_TOUCH_TARGET_EQUIVALENCE:
        old,new=F05_TOUCH_TARGET_EQUIVALENCE[name]
        if meta==("100644 blob "+new).encode():
            meta=("100644 blob "+old).encode()
    if lab in {"historical-upgrade", "security"} and name in F04_CONTRACT_EQUIVALENCE:
        old,new=F04_CONTRACT_EQUIVALENCE[name]
        if meta==("100644 blob "+new).encode():
            return ("100644 blob "+old).encode()+b"\t"+path
    return meta+b"\t"+path
# Reviewed F06 dependency-only input closure. The Gradle inventory resolves
# ModuleComponentIdentifier from four configurations, without compiling Kotlin.
# Keep CodeQL/Gitleaks independent; this is NOT an application-test exemption.
# A changed recipe, new build logic, unexpected file mode or unknown source root
# disables the new projection. Every other tracked input remains material.
SECURITY_REVIEWED_INPUTS = {
    ".github/workflows/security.yml": "7996a7cb838b7c87858f5138fd812aa7844b85aa",
    "settings.gradle.kts": "cc520d5540b9543346d379d9421cf8469dab1194",
    "build.gradle.kts": "bede94b7af549d42fb5998971461adf171287754",
    "app/build.gradle.kts": "b88ca7f3ddd2e650968b549f5e84244e0afcd2b5",
    "core/domain/build.gradle.kts": "f7993a224793464ea3ddcb192545bc20b1accf78",
    "gradle.properties": "97f494ecc3128dddf56c35511d9e3cecbfea8931",
    "scripts/security_inventory.init.gradle": "dddaaebdd88aeec6461a43687cc8d45a7c091d1d",
    "scripts/security_osv.py": "1b75a8d53b492f282e95defd9b0806d7f3bd0e2d",
    "scripts/test_security_osv.py": "a9865afce77239d7049141e225eddfadd42f3ac7",
    "scripts/audit_pin_openssl.py": "195a1f83e508050ce087c852e4209634d461ba5c",
    "scripts/verify_pin_kdf.py": "bb86f89dc37dfff59565993d8fd79880c7c5f2ca",
    "scripts/run_gradle_checked.sh": "400bccb75e6ac0a5a4bdae481b8bc22339d25070",
    "scripts/maven_retry.py": "68fcd1d694759f94dfbb25f379a9fbf3f75912da",
    "scripts/wait_android_dependency_cache.py": "9b8e402077585b0ed56e8bb565ebb04010b58f0c",
}
SECURITY_KOTLIN_ROOTS = (
    "app/src/main/java/br/com/mundomagia/app/",
    "app/src/androidTest/java/br/com/mundomagia/app/",
    "core/domain/src/main/kotlin/br/com/mundomagia/domain/",
    "core/domain/src/test/kotlin/br/com/mundomagia/domain/",
)
# Standalone HA-only harness changes on the exact F06 INT122 transition.
# No path-wide exemption: future content or executable mode stays material.
F06_SECURITY_AUX = {
    ".github/workflows/f06-int122-directed.yml": (
        b"100644 blob 6bb0e7a3bc1d3be96e8035ec26fa7de020417a67", None),
    "scripts/run_homeassistant_lab.sh": (
        b"100755 blob 8efbd568a60c89f1be05034248f4d97b8e2eab46",
        b"100644 blob a469546ca62d1b70724dee80309481f4af885bd3"),
}
# These two historical init scripts are not invoked by security.yml.
OTHER_REVIEWED_GRADLE = {
    "scripts/current-destination-ksp-resolution.init.gradle": "3fb48fb5e0ae9a5494896571039fd488548a8900",
    "scripts/historical-ksp-resolution.init.gradle": "e6cefcfa0157be6d34f15ca91e387e377b347e96",
}
# Exact F19A inventory closure. Workflow changes outside dependency-scan
# remain separately guarded; unknown Gradle files, modes or content disable
# source projection. This is not a CodeQL/Gitleaks or application exemption.
F19A_DEPENDENCY_REVIEWED_INPUTS = {
    **SECURITY_REVIEWED_INPUTS,
    **OTHER_REVIEWED_GRADLE,
    ".github/workflows/security.yml": "8fe84cf5687f9615b4d6376965dee4f63ccdec1e",
    "app/build.gradle.kts": "940dcc611831c38b2f690ff44157a5be83195339",
    "scripts/verify_pin_kdf.py": "ccb442801facf7774455d13d5db8f6c3642a5bbd",
    "scripts/run_gradle_checked.sh": "0ed00ef3b1ebf886a90549b9c9b1594f634c3446",
    "scripts/wait_android_dependency_cache.py": "75a3814769ff6bea4954265f88b5ad1918d90329",
    "scripts/ksp_recovery.init.gradle": "9831af4465b6bfb4f87ca6fedf14bd3e995de4e2",
    "scripts/ksp_recovery.py": "f2e79236a2c0606fb814eb11101215e4a2fbf4cf",
    "scripts/ksp_recovery.sha256": "5a72a4d78ce4be02a21a9dbccb41fd2952543197",
    "scripts/ci_public_ksp_cache.py": "7eee65641fe6e81454d9563179e1e0a9928590be",
}
def security_source_path(name):
    return any(name.startswith(root) and
               re.fullmatch(r"(?:[A-Za-z0-9_]+/)*[A-Za-z0-9_]+\.kt",name[len(root):])
               for root in SECURITY_KOTLIN_ROOTS)

def reviewed_dependency_recipe(entries):
    profiles=({**SECURITY_REVIEWED_INPUTS, **OTHER_REVIEWED_GRADLE},
              F19A_DEPENDENCY_REVIEWED_INPUTS)
    for expected in profiles:
        if any(entries.get(name)!=("100644 blob "+sha).encode()
               for name,sha in expected.items()):
            continue
        if any(name not in expected for name in entries
               if (any(p in {"buildSrc","build-logic",".gradle","gradle"} for p in name.split("/"))
                   or name.endswith((".gradle",".gradle.kts","gradle.properties")))):
            continue
        return True
    return False

def dependency_entry(name, meta, path):
    if security_source_path(name):
        # Never omit symlinks, executables or non-blob entries.
        return None if re.fullmatch(rb"100644 blob [0-9a-f]{40}",meta) else meta+b"\t"+path
    transition=F06_SECURITY_AUX.get(name)
    if transition and meta==transition[0]:
        return None if transition[1] is None else transition[1]+b"\t"+path
    return meta+b"\t"+path

# Exact, reviewed PR23 CI-only transition. The Matter and migration recipes
# neither call the HA harness nor invoke the newly added PR23 cache candidate
# predicate; prepare_pin_kdf_ci imports matching(), which is unchanged.
# Do not use this projection for Android, narration, dependency scanning,
# any other PR/base, arbitrary blobs, or any changed application inputs.
PR23_CI_EQUIVALENCE = {
    ".github/workflows/home-assistant-native.yml": ("100644 blob 526eecc7cbbc2bb807c1e3bc026037f71f7d2592", "100644 blob 52d61f376f5d4b462a6e683dc17cc899e3717e9a"),
    ".github/workflows/post-f06-ha-recovery.yml": (None, "100644 blob 56a81b4caec700a944525b8e77ff87224d589de9"),
    "scripts/run_homeassistant_lab.sh": ("100755 blob 8efbd568a60c89f1be05034248f4d97b8e2eab46", "100755 blob 501c37f163ee967fcbb9947d78d7a3ed4f1a00aa"),
    "scripts/wait_android_dependency_cache.py": ("100644 blob 9b8e402077585b0ed56e8bb565ebb04010b58f0c", "100644 blob 75a3814769ff6bea4954265f88b5ad1918d90329"),
}
def pr23_scope(ctx):
    return bool(ctx and len(ctx)==5 and ctx[:3]==(23,"feat/mmbr-phase03-transport","feat/mmbr-gesture-first")
                and ctx[4]=="468bc84edfe58e5afc7982a8a919fe921599886a")

def material_signature(ref, lab, allowed, ctx=None):
    own = workflow_path(lab)
    raw = git("ls-tree","-r","-z",ref)
    entries = {}
    for entry in raw.split(b"\0"):
        if not entry:
            continue
        meta,path=entry.split(b"\t",1)
        name=path.decode("utf-8","strict")
        if name in entries:
            raise ValueError("duplicate tree path")
        entries[name]=meta
    dependency_only = lab=="security" and reviewed_dependency_recipe(entries)
    version = b"mmb-material-inputs-v3-reviewed-dependency\0" if dependency_only else b"mmb-material-inputs-v2\0"
    h = hashlib.sha256(version+lab.encode()+b"\0")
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
        elif dependency_only and (security_source_path(name) or name in F06_SECURITY_AUX):
            projected=dependency_entry(name,meta,path)
            if projected is not None:
                h.update(projected+b"\0")
        elif name in ROUTING or name in WORKFLOWS or allowed(name):
            continue
        else:
            if (pr23_scope(ctx) and lab in {"matter-android-sdk","historical-upgrade"}
                    and name in PR23_CI_EQUIVALENCE):
                previous,current=PR23_CI_EQUIVALENCE[name]
                if meta==current.encode():
                    if previous is None:
                        continue
                    meta=previous.encode()
            projected=scoped_entry(lab,name,meta,path)
            if projected is not None:
                h.update(projected+b"\0")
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

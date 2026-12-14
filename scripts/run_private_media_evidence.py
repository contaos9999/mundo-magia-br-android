#!/usr/bin/env python3
"""Run media-dependent checks locally and write an unsigned result for the isolated signer."""
import argparse
from contextlib import nullcontext
from private_execution_boundary import private_execution_allowed
import hashlib
import re
from pathlib import Path
import os
import shutil
import subprocess
import tempfile
import zipfile

from prepare_private_narration import restore
from private_media_receipt import (APIS, ARCHIVES, APP, MATTER_SDK_SUMS, PIN_CHECKOUT, PIN_SUMS,
                                  stage_methods, canonical, digest, git, junit, require, validate)
from run_catalogue62_private_lab import APP as PACKAGE, TEST
from verify_spell_evidence import trusted_ids, verify_spell_logs
from verify_packaged_narration import verify
from verify_pin_kdf import verify as verify_pin
from run_opencaster_material import validate_archive as validate_opencaster_archive, run_stage as run_opencaster_stage
from private_media_artifacts import preserve_apk


def run(*args, env=None):
    subprocess.run([str(arg) for arg in args], check=True, env=env)


def adb(serial, *args, capture=False):
    cmd = ["adb", "-s", serial, *args]
    if capture:
        return subprocess.check_output(cmd, text=True).strip()
    run(*cmd)


def require_clean_emulator(serial, api):
    require(serial.startswith("emulator-") and serial[9:].isdigit(), "Dedicated emulator required")
    require(adb(serial, "shell", "getprop", "ro.kernel.qemu", capture=True) == "1" and
            adb(serial, "shell", "getprop", "ro.build.version.sdk", capture=True) == str(api), "Wrong emulator API")
    packages = adb(serial, "shell", "pm", "list", "packages", "-3", capture=True)
    require(not any(line.removeprefix("package:").startswith(APP[:-1]) for line in packages.splitlines()),
            "Remove prior MMBR installations from the dedicated emulator")


def release_policy(app):
    aapt = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0/aapt"
    tree = subprocess.check_output([aapt, "dump", "xmltree", app, "AndroidManifest.xml"], text=True)
    badging = subprocess.check_output([aapt, "dump", "badging", app], text=True)
    for name in ("allowBackup", "usesCleartextTraffic"):
        require(re.search(rf"android:{name}\([^)]*\)=\(type 0x12\)0x0$", tree, re.M), f"Release {name} policy absent")
    require(not re.search(r"android:debuggable\([^)]*\)=\(type 0x12\)0xffffffff$", tree, re.M) and
            "android.permission.RECORD_AUDIO" not in badging, "Release privacy policy failed")


def main():
    p = argparse.ArgumentParser(description=__doc__)
    for name in ("narration", "spells", "pin", "matter-sdk", "results", "out"):
        p.add_argument("--" + name, type=Path, required=True)
    p.add_argument("--opencaster", type=Path, help="Authorized local ZIP; supplemental material stage")
    p.add_argument("--opencaster-sha256", help="Independently adjudicated full archive hash")
    p.add_argument("--opencaster-media-count", type=int, help="Adjudicated routed file count")
    p.add_argument("--base", required=True)
    p.add_argument("--checkout", required=True, help="Exact PR head checkout to test")
    p.add_argument("--head", required=True, help="Exact PR head associated with the tested tree")
    for api in APIS:
        p.add_argument(f"--api-{api}")
    p.add_argument("--sequential-emulator-root", type=Path, help="Owner-only directory; use one dedicated emulator at a time")
    a = p.parse_args()
    require(private_execution_allowed() and (Path.cwd()/"AGENTS.md").is_file(), "Use an authorized isolated checkout")
    repo = Path(git("rev-parse", "--show-toplevel"))
    require(Path.cwd() == repo and not git("status", "--porcelain"), "Use a clean checkout")
    checkout, tree = git("rev-parse", "HEAD"), git("rev-parse", "HEAD^{tree}")
    require(checkout == a.checkout == a.head, "Build the exact PR head")
    run("git", "merge-base", "--is-ancestor", a.base, a.head)
    head = a.head
    require(not a.out.exists() and not a.out.is_symlink(), "Output already exists")
    for name, path in vars(a).items():
        if isinstance(path, Path):
            resolved = path.resolve()
            require(not resolved.is_relative_to(repo), "Keep private inputs and receipts outside the worktree")
            setattr(a, name, resolved)
    require(all(x is None for x in (a.opencaster, a.opencaster_sha256, a.opencaster_media_count)) or
            all(x is not None for x in (a.opencaster, a.opencaster_sha256, a.opencaster_media_count)),
            "Provide all three OpenCaster inputs or none")
    if a.opencaster is not None:
        validate_opencaster_archive(a.opencaster, a.opencaster_sha256, a.opencaster_media_count)
    a.results.mkdir(mode=0o700)
    apk_evidence = a.results / "apks"
    if a.opencaster is not None:
        apk_evidence.mkdir(mode=0o700)
    require(digest(a.narration) == ARCHIVES["narration"] and digest(a.spells) == ARCHIVES["spells"], "Unapproved media")
    pin_checkout = verify_pin(a.pin)
    require(pin_checkout in (PIN_CHECKOUT, checkout) and digest(a.pin/"SHA256SUMS") == PIN_SUMS,
            "Unapproved PIN producer")
    require(digest(a.matter_sdk/"SHA256SUMS") == MATTER_SDK_SUMS, "Unapproved Matter SDK")
    serials = {api: getattr(a, f"api_{api}") for api in APIS}
    pool = None
    if a.sequential_emulator_root is not None:
        require(all(serial is None for serial in serials.values()), "Choose sequential or explicit emulators, not both")
        from hosted_emulator_pool import HostedEmulatorPool
        pool = HostedEmulatorPool(Path(os.environ["ANDROID_HOME"]), a.sequential_emulator_root)
    else:
        require(all(serial is not None for serial in serials.values()) and len(set(serials.values())) == len(APIS),
                "Use one dedicated emulator per API")
        for api, serial in serials.items():
            require_clean_emulator(serial, api)

    def session(api):
        return pool.session(api) if pool is not None else nullcontext(serials[api])
    app = repo / "app/build/outputs/apk/debug/app-debug.apk"
    test = repo / "app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
    release = repo / "app/build/outputs/apk/release/app-release-unsigned.apk"
    results = repo / "app/build/outputs/androidTest-results/connected"
    source = repo / "core/domain/build/narration/source.tsv"
    staged = {}
    apk_hashes = {}
    with tempfile.TemporaryDirectory(prefix="mmbr-private-media-") as work:
        private = Path(work)
        narration = private / "narration"
        spell_root = private / "spell-assets"
        (spell_root / "private-spell-audio").mkdir(parents=True)
        shutil.copyfile(a.spells, spell_root / "private-spell-audio/catalogue62.zip")
        env = {**os.environ, "MMB_PIN_NATIVE_DIR": str(a.pin), "PYTHONDONTWRITEBYTECODE": "1"}
        # Never run the build with signing credentials. The local runner uses
        # a different account or VM from the reviewed, immutable signer.
        run("bash", "scripts/run_gradle_checked.sh", ":core:domain:exportNarration", "--no-daemon", env=env)
        restore(a.narration, source, narration)
        options = [f"-PmmbNarrationDir={narration}", f"-PmmbPrivateSpellAudioDir={spell_root}", "-PmmbPrivateRelease=true"]

        def gradle(*args, serial=None):
            config = env if serial is None else {**env, "ANDROID_SERIAL": serial}
            run("bash", "scripts/run_gradle_checked.sh", *options, *args, "--no-daemon", env=config)

        def instrument(stage, serial, *args):
            expanded_matter = a.opencaster is not None
            api, classes = stage_methods(stage, expanded_matter)
            require_clean_emulator(serial, api)
            shutil.rmtree(results, ignore_errors=True)
            selection = ",".join(cls + "#" + name for cls, names in sorted(classes.items()) for name in sorted(names))
            gradle(*args, "-Pandroid.testInstrumentationRunnerArguments.class=" + selection,
                   ":app:connectedDebugAndroidTest", serial=serial)
            staged[stage] = {"api": api, "reports": junit(stage, results, expanded_matter)}
            shutil.copytree(results, a.results / stage, ignore=shutil.ignore_patterns("*.log", "*.pb"))
            for name in (TEST, PACKAGE):
                adb(serial, "uninstall", name)

        try:
            gradle(":app:assembleDebug", ":app:assembleDebugAndroidTest", ":app:assembleRelease", ":app:lintDebug")
            require(verify(release, narration, personal_release=True) == 275, "Release narration proof incomplete")
            require(verify(app, narration, personal_release=True) == 275, "Debug narration proof incomplete")
            verify_pin(a.pin, pin_checkout, apk=app)
            verify_pin(a.pin, pin_checkout, apk=release)
            release_policy(release)
            apk_hashes.update(debug=digest(app), test=digest(test), release=digest(release))
            if a.opencaster is not None:
                for name, path in (("debug", app), ("test", test), ("release", release)):
                    preserve_apk(path, apk_evidence, name, apk_hashes[name])
            for api in APIS[:-1]:
                with session(api) as serial:
                    instrument(f"android-{api}", serial)
                    require(digest(app) == apk_hashes["debug"] and digest(test) == apk_hashes["test"], "APK changed between APIs")
            with session(35) as serial:
                instrument("android-35", serial)
                require(digest(app) == apk_hashes["debug"] and digest(test) == apk_hashes["test"], "APK changed between APIs")
                adb(serial, "shell", "cmd", "connectivity", "airplane-mode", "enable")
                adb(serial, "shell", "svc", "wifi", "disable")
                try:
                    require_clean_emulator(serial, 35)
                    adb(serial, "install", "-t", str(app))
                    adb(serial, "install", "-t", str(test))
                    subprocess.run(["adb", "-s", serial, "exec-in", "run-as " + PACKAGE +
                        " sh -c 'mkdir -p files && cat > files/mmbr62-approved-test.zip'"],
                        input=a.spells.read_bytes(), check=True, timeout=60)
                    adb(serial, "logcat", "-c")
                    log = subprocess.check_output(["adb", "-s", serial, "shell", "am", "instrument", "-w", "-r",
                        "-e", "mmbrPrivateSpellAudio", "true", "-e", "class", APP+"PrivateSpellAudioMaterialTest",
                        TEST+"/androidx.test.runner.AndroidJUnitRunner"], timeout=1200)
                    tagged = adb(serial, "logcat", "-d", "-s", "MMBR62_PRIVATE:I", "*:S", capture=True)
                    with zipfile.ZipFile(a.spells) as archive:
                        ids = {Path(n).stem for n in archive.namelist() if re.fullmatch(r"spell_audio/[a-z_]+\.ogg", n)}
                    require(ids == trusted_ids(), "Private sounds differ from the canonical catalogue")
                    verify_spell_logs(log, tagged.encode(), ids)
                    (a.results / "spells-instrumentation.txt").write_bytes(log)
                    (a.results / "spells-metrics.txt").write_text(tagged)
                    staged["spells"] = {"api": 35, "instrumentation": hashlib.sha256(log).hexdigest(),
                        "metrics": hashlib.sha256(tagged.encode()).hexdigest(),
                        "methods": [APP+"PrivateSpellAudioMaterialTest#all62ApprovedRecordingsFollowValidatedLocalGestureExactlyOnceOffline"]}
                    if a.opencaster is not None:
                        proof = run_opencaster_stage(serial, a.opencaster, a.opencaster_sha256,
                                                     a.opencaster_media_count, a.results)
                        require(digest(app) == apk_hashes["debug"] and digest(test) == apk_hashes["test"],
                                "APK changed during OpenCaster proof")
                        # No schema-1 signed PASS is conferred on the supplemental scope.
                        proof.update(head=head, base=a.base, tree=tree, checkout=checkout,
                                     debug=apk_hashes["debug"], test=apk_hashes["test"])
                        with (a.results / "opencaster-evidence.json").open("xb") as output:
                            output.write(canonical(proof) + b"\n")
                    adb(serial, "uninstall", TEST)
                    adb(serial, "uninstall", PACKAGE)
                finally:
                    adb(serial, "shell", "cmd", "connectivity", "airplane-mode", "disable")
                    adb(serial, "shell", "svc", "wifi", "enable")
                sdk_option = f"-PmmbMatterAndroidSdkDir={a.matter_sdk}"
                gradle(sdk_option, ":app:assembleDebug", ":app:assembleDebugAndroidTest", ":app:lintDebug")
                require(verify(app, narration, personal_release=True) == 275, "Matter narration proof incomplete")
                with zipfile.ZipFile(app) as package:
                    for abi in ("arm64-v8a", "x86_64"):
                        for lib in ("libCHIPController.so", "libc++_shared.so"):
                            require(package.getinfo(f"lib/{abi}/{lib}").file_size > 0, "Missing Matter ABI")
                apk_hashes.update({"matter-debug": digest(app), "matter-test": digest(test)})
                instrument("matter", serial, sdk_option)
                require(digest(app) == apk_hashes["matter-debug"] and digest(test) == apk_hashes["matter-test"], "Matter APK changed")
                if a.opencaster is not None:
                    for name, path in (("matter-debug", app), ("matter-test", test)):
                        preserve_apk(path, apk_evidence, name, apk_hashes[name])
            require(git("rev-parse", "HEAD") == checkout and not git("diff", "--name-only", "HEAD"), "Checkout changed during tests")
            payload = {"schema": 1, "repo": "contaos9999/mundo-magia-br-android", "head": head, "base": a.base,
                "tree": tree, "checkout": checkout, "archives": ARCHIVES, "pinCheckout": pin_checkout,
                "inputs": {"inventory": digest(source), "pin": digest(a.pin/"SHA256SUMS"),
                    "matter-sdk": digest(a.matter_sdk/"SHA256SUMS")},
                "apks": apk_hashes, "stages": staged, "build": {"lintDebug": True, "narrationClips": 275,
                    "spellSounds": 62, "matterAbis": ["arm64-v8a", "x86_64"], "releasePolicy": True}}
            validate({**payload, "producer": "0" * 64}, head, a.base, tree, checkout,
                     unsigned_expansion=a.opencaster is not None)
            with a.out.open("xb") as output:
                output.write(canonical(payload) + b"\n")
        finally:
            if pool is None:
                for serial in serials.values():
                    for package in (APP[:-1] + ".test", APP[:-1]):
                        subprocess.run(["adb", "-s", serial, "uninstall", package], capture_output=True)
            # All physical inputs, APKs and generated logs stay in the isolated workspace.
            shutil.rmtree(repo/"app/build", ignore_errors=True)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Proposed private hosted runner component; no media access or host authorization.

Provision SDK images using the existing pinned project setup before invoking this
module. Run on an exclusive Linux runner. Only one fresh AVD is live at a time.
This module neither changes GITHUB_ACTIONS nor grants permission to use media.
"""
from contextlib import contextmanager
from pathlib import Path
import os
import signal
import subprocess
import tempfile
import time

APIS = (31, 33, 34, 35)
SERIAL = "emulator-5554"
SAFE_ENV = {"PATH", "HOME", "JAVA_HOME", "ANDROID_HOME", "ANDROID_SDK_ROOT",
            "LANG", "LC_ALL", "TMPDIR", "LD_LIBRARY_PATH"}


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def devices(text):
    rows = [line.split() for line in text.splitlines()
            if line.strip() and not line.startswith("List of devices attached")]
    require(all(len(row) >= 2 for row in rows), "Ambiguous ADB inventory")
    return {row[0]: row[1] for row in rows}


def boot_ready(qemu, sdk, expected_api, boot, packages):
    require(qemu.strip() == "1" and sdk.strip() == str(expected_api),
            "Wrong emulator identity or API")
    return boot.strip() == "1" and not any(
        row.startswith("package:br.com.mundomagia.app") for row in packages.splitlines())


def run_checked(args, env, timeout=60, stdin=None):
    return subprocess.run([str(a) for a in args], env=env, input=stdin,
                          text=True, capture_output=True, check=True,
                          timeout=timeout).stdout


class HostedEmulatorPool:
    def __init__(self, sdk, root, *, boot_timeout=300, command=run_checked,
                 spawn=subprocess.Popen, clock=time.monotonic, sleep=time.sleep):
        self.sdk = Path(sdk).resolve(strict=True)
        self.root = Path(root).resolve(strict=True)
        require(self.root.is_dir() and self.root.stat().st_uid == os.getuid()
                and self.root.stat().st_mode & 0o077 == 0, "Owner-only work directory required")
        require(30 <= boot_timeout <= 600, "Invalid boot timeout")
        self.boot_timeout, self.command, self.spawn = boot_timeout, command, spawn
        self.clock, self.sleep = clock, sleep
        self.adb = self.sdk / "platform-tools/adb"
        self.emulator = self.sdk / "emulator/emulator"
        self.avdmanager = self.sdk / "cmdline-tools/latest/bin/avdmanager"
        require(all(p.is_file() and os.access(p, os.X_OK)
                    for p in (self.adb, self.emulator, self.avdmanager)), "Incomplete Android SDK")
        self.active = False

    def _inventory(self, env):
        return devices(self.command([self.adb, "devices"], env))

    def _check_image(self, api):
        require(type(api) is int and api in APIS, "Unsupported API")
        image = self.sdk / f"system-images/android-{api}/google_apis/x86_64/system.img"
        require(image.is_file() and image.stat().st_size > 0, "SDK image must be provisioned first")

    def _wait(self, process, api, env):
        deadline = self.clock() + self.boot_timeout
        while self.clock() < deadline:
            require(process.poll() is None, "Emulator exited before boot")
            inventory = self._inventory(env)
            require(set(inventory) <= {SERIAL}, "Unexpected ADB device appeared")
            if inventory.get(SERIAL) == "device":
                def shell(*args):
                    return self.command([self.adb, "-s", SERIAL, "shell", *args], env, timeout=10)
                qemu, sdk = shell("getprop", "ro.kernel.qemu"), shell("getprop", "ro.build.version.sdk")
                if qemu.strip() and sdk.strip():
                    require(qemu.strip() == "1" and sdk.strip() == str(api), "Wrong emulator API")
                    if shell("getprop", "sys.boot_completed").strip() == "1":
                        try:
                            packages = shell("pm", "list", "packages", "-3")
                        except (subprocess.CalledProcessError, subprocess.TimeoutExpired):
                            packages = None
                        if packages is not None:
                            require(boot_ready(qemu, sdk, api, "1", packages), "Stale MMBR installation")
                            return
            self.sleep(2)
        raise TimeoutError(f"API {api} boot deadline exceeded")

    def _stop(self, process, env):
        try:
            if process.poll() is None and SERIAL in self._inventory(env):
                self.command([self.adb, "-s", SERIAL, "emu", "kill"], env, timeout=10)
        finally:
            try:
                process.wait(timeout=20)
            except subprocess.TimeoutExpired:
                os.killpg(process.pid, signal.SIGKILL)
                process.wait(timeout=10)
        deadline = self.clock() + 30
        while self.clock() < deadline:
            inventory = self._inventory(env)
            require(set(inventory) <= {SERIAL}, "Unexpected ADB device during cleanup")
            if not inventory:
                return
            self.sleep(1)
        raise RuntimeError("Emulator did not disconnect")

    @contextmanager
    def session(self, api):
        """Yield the serial once and never silently retry a boot or test."""
        self._check_image(api)
        require(not self.active, "Concurrent sessions are prohibited")
        self.active = True
        try:
            with tempfile.TemporaryDirectory(prefix=f"api{api}-", dir=self.root) as temp:
                temp = Path(temp)
                env = {k: v for k, v in os.environ.items() if k in SAFE_ENV}
                env.update(ANDROID_HOME=str(self.sdk), ANDROID_SDK_ROOT=str(self.sdk),
                           ANDROID_AVD_HOME=str(temp / "avd"), ANDROID_USER_HOME=str(temp / "android"))
                Path(env["ANDROID_AVD_HOME"]).mkdir(mode=0o700)
                Path(env["ANDROID_USER_HOME"]).mkdir(mode=0o700)
                require(not self._inventory(env), "Runner already has an ADB device")
                self.command([self.emulator, "-accel-check"], env, timeout=20)
                name = f"mmbr-private-api{api}"
                self.command([self.avdmanager, "create", "avd", "-n", name, "-k",
                              f"system-images;android-{api};google_apis;x86_64"],
                             env, timeout=90, stdin="no\n")
                with (temp / "emulator.log").open("wb") as log:
                    process = self.spawn([str(self.emulator), "-avd", name, "-port", "5554",
                                          "-no-window", "-gpu", "swiftshader_indirect", "-no-snapshot",
                                          "-noaudio", "-no-boot-anim", "-accel", "on", "-wipe-data"],
                                         env=env, stdout=log, stderr=subprocess.STDOUT,
                                         start_new_session=True)
                    try:
                        self._wait(process, api, env)
                        yield SERIAL
                    finally:
                        self._stop(process, env)
        finally:
            self.active = False

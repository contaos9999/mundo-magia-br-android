#!/usr/bin/env python3
import unittest
from historical_offline_recovery import recoverable

BASE = """ > Task :app:preDebugBuild UP-TO-DATE
> Task :app:checkDebugAarMetadata FAILED
FAILURE: Build failed with an exception.
> Could not resolve all files for configuration ':app:debugRuntimeClasspath'.
   > Could not resolve org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.20.
      > No cached version of org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.20 available for offline mode.
   > Could not resolve androidx.tracing:tracing:1.0.0.
      > No cached version of androidx.tracing:tracing:1.0.0 available for offline mode.
   > Could not resolve com.squareup.okio:okio:3.4.0.
      > No cached version of com.squareup.okio:okio:3.4.0 available for offline mode.
BUILD FAILED in 1m
"""
class RestrictedRecovery(unittest.TestCase):
    def test_observed_failure(self):
        self.assertTrue(recoverable(BASE))
    def test_instrumented_metadata_resolution(self):
        self.assertTrue(recoverable(BASE.replace("checkDebugAarMetadata","checkDebugAndroidTestAarMetadata").replace("debugRuntimeClasspath","debugAndroidTestRuntimeClasspath")))
    def test_other_task_failure(self):
        self.assertFalse(recoverable(BASE+"\n> Task :app:compileDebugKotlin FAILED\n"))
        self.assertFalse(recoverable(BASE+"\n> Task :app:testDebugUnitTest FAILED\n"))
    def test_actual_metadata_incompatibility(self):
        self.assertFalse(recoverable(BASE+"\n2 issues were found when checking AAR metadata:\n"))
    def test_no_missing_cache(self):
        self.assertFalse(recoverable(" > Task :app:checkDebugAarMetadata FAILED\nCould not resolve all files for configuration ':app:debugRuntimeClasspath'."))
    def test_unrelated_failure(self):
        self.assertFalse(recoverable(BASE+"\n1 test completed, 1 failed\n"))
        self.assertFalse(recoverable(BASE.replace("debugRuntimeClasspath","releaseRuntimeClasspath")))
    def test_exact_ksp(self):
        self.assertTrue(recoverable("Plugin [id: 'com.google.devtools.ksp', version: '2.0.21-1.0.28', apply: false]\n(could not resolve plugin artifact 'com.google.devtools.ksp:symbol-processing-gradle-plugin:2.0.21-1.0.28')"))
        self.assertFalse(recoverable("could not resolve plugin artifact 'some.other.plugin:x:1'"))
if __name__ == "__main__":
    unittest.main()

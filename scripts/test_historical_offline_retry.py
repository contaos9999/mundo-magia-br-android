import unittest
from historical_offline_retry import cache_miss_only

MISS = """> Task :app:checkDebugAarMetadata FAILED
FAILURE: Build failed with an exception.
* What went wrong:
Execution failed for task ':app:checkDebugAarMetadata'.
> Could not resolve all files for configuration ':app:debugRuntimeClasspath'.
   > Could not resolve org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.20.
      > No cached version of org.jetbrains.kotlin:kotlin-stdlib-jdk8:1.8.20 available for offline mode.
   > Could not resolve androidx.tracing:tracing:1.0.0.
      > No cached version of androidx.tracing:tracing:1.0.0 available for offline mode.
"""
class HistoricalOfflineRetryTest(unittest.TestCase):
    def test_observed_aar_dependency_cache_miss(self):
        self.assertTrue(cache_miss_only(MISS))
    def test_old_configuration_miss(self):
        self.assertTrue(cache_miss_only("No cached version of dep available for offline mode."))
    def test_refuses_other_task(self):
        self.assertFalse(cache_miss_only(MISS.replace(":app:checkDebugAarMetadata", ":app:compileDebugKotlin")))
    def test_refuses_compiler_or_test_failure_even_with_cache_miss(self):
        for tail in ("\ne: compile error", "\n10 tests completed, 1 failed", "\n> Task :app:compileDebugKotlin FAILED"):
            self.assertFalse(cache_miss_only(MISS + tail))
    def test_refuses_network_and_integrity_failure(self):
        for tail in ("\nCould not GET URL", "\nPKIX failure", "\nchecksum mismatch"):
            self.assertFalse(cache_miss_only(MISS + tail))
    def test_refuses_unexplained_metadata_failure(self):
        self.assertFalse(cache_miss_only(MISS.replace("Could not resolve all files for configuration ':app:debugRuntimeClasspath'.","AAR metadata incompatible")))
    def test_refuses_other_resolution_cause(self):
        self.assertFalse(cache_miss_only(MISS+"\n   > Could not resolve other:dep:1.\n      > Incompatible dependency version."))

if __name__ == "__main__":
    unittest.main()

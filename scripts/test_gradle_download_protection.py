import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ON_PULL_REQUEST = ("gate", "historical-upgrade", "security", "home-assistant-native")


class GradleDownloadProtection(unittest.TestCase):
    def test_every_gradle_setup_uses_the_mirror(self):
        for name in ON_PULL_REQUEST:
            with self.subTest(workflow=name):
                text = (ROOT / ".github/workflows" / (name + ".yml")).read_text()
                setups = text.count("uses: gradle/actions/setup-gradle@")
                self.assertGreater(setups, 0)
                self.assertEqual(setups, text.count("cp scripts/maven-mirror.init.gradle"))

    def test_dependency_checksums_are_enforced(self):
        text = (ROOT / "gradle/verification-metadata.xml").read_text()
        self.assertIn("<verify-metadata>true</verify-metadata>", text)
        self.assertGreater(text.count("<sha256 "), 100)

    def test_mirror_is_never_asked_for_google_groups(self):
        # Central holds different copies of some of them, which would break the recorded checksums.
        text = (ROOT / "scripts/maven-mirror.init.gradle").read_text()
        for group in (r"androidx\\..*", r"com\\.android(\\..*)?", r"com\\.google\\.android(\\..*)?"):
            self.assertIn("excludeGroupByRegex('" + group + "')", text)

    def test_retry_does_not_pin_a_plugin_version(self):
        text = (ROOT / "scripts/run_gradle_checked.sh").read_text()
        self.assertIsNone(re.search(r"\d+\.\d+\.\d+", text))


if __name__ == "__main__":
    unittest.main()

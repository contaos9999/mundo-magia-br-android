import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from risk_tier import tier

M = "app/src/main/java/br/com/mundomagia/app/"


class Tier(unittest.TestCase):
    def test_about_screen_is_low_or_medium(self):
        self.assertEqual("baixo-medio", tier([M + "AboutPanel.kt", "app/src/main/res/drawable-nodpi/criador.webp",
                                               M + "RestorationFeatureCards.kt", "docs/SOBRE.md"]))

    def test_sensitive_and_unknown_are_high(self):
        for path in (M + "ParentPinPanel.kt", M + "MainActivity.kt", M + "CasterLab.kt", "app/build.gradle.kts",
                     "app/src/main/AndroidManifest.xml", ".github/workflows/android.yml", "scripts/risk_tier.py",
                     "docs/governanca/POLITICA_DE_RISCO.md", "app/src/main/res/xml/network_security_config.xml",
                     "settings.gradle.kts", "arquivo/novo.bin"):
            self.assertEqual("alto", tier([path]), path)

    def test_one_high_file_raises_everything(self):
        self.assertEqual("alto", tier(["docs/a.md", M + "ParentPinPanel.kt"]))

    def test_empty_change_is_high(self):
        self.assertEqual("alto", tier([]))


if __name__ == "__main__":
    unittest.main()

import hashlib
import json
import tempfile
import unittest
import xml.etree.ElementTree as ET
from pathlib import Path

from complete_dependency_checksums import NS, complete

LIST = f"""<?xml version="1.0" encoding="UTF-8"?>
<verification-metadata xmlns="{NS}">
   <configuration><verify-metadata>true</verify-metadata></configuration>
   <components>
      <component group="g" name="app" version="2"><artifact name="app-2.module"><sha256 value="kept"/></artifact></component>
      <component group="g" name="lib" version="3"><artifact name="lib-3.pom"><sha256 value="kept"/></artifact></component>
      <component group="g" name="lib-android" version="3"><artifact name="lib-android-3.pom"><sha256 value="kept"/></artifact></component>
   </components>
</verification-metadata>
"""
LIB_2 = json.dumps({"variants": [{"available-at": {"group": "g", "module": "lib-android", "version": "2"}}]})
PARENT = "<parent><groupId>g</groupId><artifactId>%s</artifactId><version>1</version></parent>"
FILES = {
    ("g", "app", "2"): {
        # Gradle opens the .pom first: its parent is read even when a .module exists.
        "app-2.pom": "<project>" + PARENT % "app-parent" + "</project>",
        "app-2.module": json.dumps({"variants": [{
            "dependencies": [{"group": "g", "module": "lib", "version": {"requires": "2"}},
                             {"group": "g", "module": "unknown", "version": {"requires": "1"}}],
            "dependencyConstraints": [{"group": "g", "module": "lib", "version": {"strictly": "9"}}]}]})},
    # Recorded with the .pom only, although a .module exists too.
    ("g", "lib", "3"): {"lib-3.pom": "<project/>", "lib-3.module": "{}"},
    ("g", "lib-android", "3"): {"lib-android-3.pom": "<project/>"},
    ("g", "lib", "2"): {"lib-2.module": LIB_2},
    ("g", "lib-android", "2"): {"lib-android-2.pom": "<project>" + PARENT % "parent" +
        "<properties><list.version>5</list.version></properties>"
        "<dependencyManagement><dependencies><dependency><groupId>g</groupId><artifactId>list</artifactId>"
        "<version>${list.version}</version><type>pom</type><scope>import</scope></dependency></dependencies></dependencyManagement>"
        "<dependencies><dependency><groupId>g</groupId><artifactId>lib</artifactId><version>${elsewhere}</version></dependency>"
        "<dependency><groupId>g</groupId><artifactId>lib</artifactId><version>3</version><exclusions><exclusion>"
        "<groupId>x</groupId><artifactId>y</artifactId></exclusion></exclusions></dependency></dependencies></project>"},
    ("g", "parent", "1"): {"parent-1.pom": "<project/>"},
    ("g", "app-parent", "1"): {"app-parent-1.pom": "<project/>"},
    ("g", "list", "5"): {"list-5.pom": "<project/>"},
}


def fetch(key):
    return {name: text.encode() for name, text in FILES.get(key, {}).items()}


class CompleteChecksums(unittest.TestCase):
    def test_follows_every_name_and_keeps_what_was_recorded(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "list.xml"
            path.write_text(LIST)
            added, absent = complete(path, fetch)
            self.assertEqual({"app-2.pom", "app-parent-1.pom", "lib-3.module", "lib-2.module", "lib-android-2.pom",
                              "parent-1.pom", "list-5.pom"}, {file for _, file in added})
            self.assertEqual([("g", "lib", "9")], absent)
            text = path.read_text()
            self.assertEqual(3, text.count('value="kept"'))
            self.assertIn(hashlib.sha256(LIB_2.encode()).hexdigest(), text)
            self.assertIn("<verify-metadata>true</verify-metadata>", text)
            self.assertEqual({}, complete(path, fetch)[0], "a second run has nothing to add")
            ET.parse(path)


if __name__ == "__main__":
    unittest.main()

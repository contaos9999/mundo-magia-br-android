"""The public build never compiles src/matterSdk and src/homeSdk: their libraries are not public.
This catches, without those libraries, the error that only the complete package would show:
a name of the domain module used in an app file that forgot to import it."""
import pathlib
import re
import unittest

ROOT = pathlib.Path(__file__).resolve().parents[1]
DOMAIN = ROOT / "core/domain/src/main/kotlin"
APP = ROOT / "app/src"
TOP = re.compile(
    r"^(?:(?:public|data|sealed|enum|value|abstract|open|fun|annotation)\s+)*(?:object|class|interface|typealias)\s+([A-Z]\w*)",
    re.M,
)
NOISE = re.compile(r'/\*.*?\*/|//[^\n]*|"""(?:.|\n)*?"""|"(?:\\.|[^"\\\n])*"', re.S)


def package(text):
    found = re.search(r"^package\s+([\w.]+)", text, re.M)
    return found.group(1) if found else ""


def domain_names():
    names = {}
    for path in DOMAIN.rglob("*.kt"):
        text = path.read_text(encoding="utf-8")
        for name in TOP.findall(NOISE.sub("", text)):
            names.setdefault(name, set()).add(package(text))
    return names


def missing(text, names, local=frozenset()):
    """Names of the domain module that the file uses and neither imports nor declares."""
    here = package(text)
    imports = re.findall(r"^import\s+([\w.]+?)(\.\*)?(?:\s+as\s+(\w+))?\s*$", text, re.M)
    stars = {path for path, star, _ in imports if star}
    known = {alias or path.rsplit(".", 1)[-1] for path, star, alias in imports if not star}
    code = NOISE.sub("", re.sub(r"^(?:import|package)\s.*$", "", text, flags=re.M))
    known |= set(re.findall(r"\b(?:class|object|interface|typealias)\s+(\w+)", code)) | local
    used = set(re.findall(r"(?<![\w.])([A-Z]\w*)(?=\s*(?:\.|\(|::))", code))
    return sorted(n for n in used & names.keys() if n not in known and here not in names[n] and not names[n] & stars)


class VariantImportsTest(unittest.TestCase):
    def test_variant_sources_import_what_they_use(self):
        names = domain_names()
        self.assertGreater(len(names), 50)
        files = sorted(APP.rglob("*.kt"))
        self.assertTrue(any("matterSdk" in f.parts for f in files) and any("homeSdk" in f.parts for f in files))
        local = {n for f in files for n in TOP.findall(NOISE.sub("", f.read_text(encoding="utf-8")))}
        wrong = {}
        for f in files:
            lost = missing(f.read_text(encoding="utf-8"), names, local)
            if lost:
                wrong[str(f.relative_to(ROOT))] = lost
        self.assertEqual({}, wrong)

    def test_detects_the_forgotten_import(self):
        names = {"LateReport": {"a.domain"}}
        body = "val x=LateReport.look()\n"
        self.assertEqual(["LateReport"], missing("package a.app\n" + body, names))
        self.assertEqual([], missing("package a.app\nimport a.domain.LateReport\n" + body, names))
        self.assertEqual([], missing("package a.app\nimport a.domain.*\n" + body, names))
        self.assertEqual([], missing('package a.app\nval t="LateReport.look()" // LateReport.x\n', names))


if __name__ == "__main__":
    unittest.main()

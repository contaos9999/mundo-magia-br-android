#!/usr/bin/env python3
"""Synthetic collector tests; never produce canonical material PASS."""
import json, os, pathlib, subprocess, sys, tempfile, unittest, xml.etree.ElementTree as ET
from case_binding_revision import active_bindings, binding_key, binding_revision
ROOT=pathlib.Path(__file__).resolve().parents[1]
class CollectorTest(unittest.TestCase):
    def exercise(self,mode,stage="jvm"):
        bindings=active_bindings()
        methods=sorted({(b["classname"],b["method"]) for b in bindings if b["stage"]==stage})
        self.assertTrue(methods)
        with tempfile.TemporaryDirectory() as tmp:
            folder=pathlib.Path(tmp);suite=ET.Element("testsuite")
            for i,(cls,method) in enumerate(methods):
                if i==0 and mode=="missing": continue
                t=ET.SubElement(suite,"testcase",classname=cls,name=method)
                if i==0 and mode in ("failure","skipped"): ET.SubElement(t,mode)
            if stage=="android":
                dedicated=json.loads((ROOT/"docs/auditoria/phase02_dedicated_bindings.json").read_text())
                for cls,method in sorted({(b["classname"],b["method"]) for b in dedicated["bindings"]}):
                    ET.SubElement(ET.SubElement(suite,"testcase",classname=cls,name=method),"skipped")
            ET.ElementTree(suite).write(folder/"fixture.xml",encoding="utf-8")
            output=folder/"report.json"
            env={k:v for k,v in os.environ.items() if k not in ("GITHUB_ACTIONS","GITHUB_SHA","MMB_PR_HEAD","MMB_PR_BASE")}
            result=subprocess.run([sys.executable,str(ROOT/"scripts/collect_case_evidence.py"),stage,str(folder),str(output)],env=env,capture_output=True,text=True)
            self.assertTrue(output.exists(),result.stderr)
            report=json.loads(output.read_text())
            self.assertEqual(257,len(report["cases"]))
            self.assertTrue(all(c["materialVerdict"]=="PENDING" for c in report["cases"]))
            self.assertEqual(report["head"],report["testedCheckout"])
            self.assertEqual(40,len(report["testedCheckout"]))
            self.assertEqual(mode=="pass",result.returncode==0)
            self.assertEqual(mode=="missing",bool(report["missing"]))
            self.assertEqual(mode in ("failure","skipped"),bool(report["nonpassing"]))
    def test_pass(self): self.exercise("pass")
    def test_missing(self): self.exercise("missing")
    def test_failure(self): self.exercise("failure")
    def test_skipped(self): self.exercise("skipped")
    def test_android_dedicated_skips_do_not_mask_routine_failures(self):
        for mode in ("pass","missing","failure","skipped"):
            with self.subTest(mode=mode): self.exercise(mode,"android")
    def test_gesture_first_retires_only_partial_legacy_bindings(self):
        active = {binding_key(binding): binding for binding in active_bindings()}
        revision = binding_revision()
        self.assertFalse({tuple(key) for key in revision["retired"]} & active.keys())
        self.assertTrue(all(active[binding_key(binding)]["coverage"] == "PARTIAL"
                            for binding in revision["observations"]))

    def test_dedicated_routes_preserve_partial_scope(self):
        regular=json.loads((ROOT/"docs/auditoria/executable_bindings.json").read_text())
        dedicated=json.loads((ROOT/"docs/auditoria/phase02_dedicated_bindings.json").read_text())
        key=lambda b:(b["caseId"],b["stage"],b["classname"],b["method"])
        normal={key(b) for b in regular}
        special={key(b) for b in dedicated["bindings"]}
        self.assertEqual(len(normal),len(regular))
        self.assertEqual(len(special),len(dedicated["bindings"]))
        self.assertFalse(normal & special)
        self.assertEqual(15,len(special))
        self.assertTrue(all(b["coverage"]=="PARTIAL" and b["stage"]=="android" and b["executionRoute"] and b["receiptStatus"] in ("OBSERVED_PASS_REVIEW_REQUIRED","PENDING") for b in dedicated["bindings"]))
        self.assertTrue(all(b["receipt"].get("artifact") or b["receipt"].get("artifacts") or b["receiptStatus"]=="PENDING" for b in dedicated["bindings"]))
        self.assertFalse({(b["classname"],b["method"]) for b in active_bindings()} & {(b["classname"],b["method"]) for b in dedicated["bindings"]})
        narration = [b for b in dedicated["bindings"] if b["classname"] == "br.com.mundomagia.app.PackagedNarrationTest"
                     and b["method"] == "everyCanonicalClipIsPackagedAndPlaybackIsRevocable"]
        self.assertEqual({"T-INT-041", "T-INT-039", "E2E-006"}, {b["caseId"] for b in narration})
        self.assertEqual(dedicated["currentTotal"],len(regular)+len(dedicated["bindings"]))
        self.assertEqual(dedicated["routineCount"],len(regular))
        self.assertEqual(dedicated["dedicatedCount"],len(dedicated["bindings"]))
        self.assertEqual(dedicated["originalTotal"]+dedicated["addedCount"],dedicated["currentTotal"])
if __name__=="__main__": unittest.main()

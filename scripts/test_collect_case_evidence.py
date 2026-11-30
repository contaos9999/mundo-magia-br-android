#!/usr/bin/env python3
"""Synthetic collector tests; never produce canonical material PASS."""
import json, os, pathlib, subprocess, sys, tempfile, unittest, xml.etree.ElementTree as ET
ROOT=pathlib.Path(__file__).resolve().parents[1]
class CollectorTest(unittest.TestCase):
    def exercise(self,mode):
        bindings=json.loads((ROOT/"docs/auditoria/executable_bindings.json").read_text())
        methods=sorted({(b["classname"],b["method"]) for b in bindings if b["stage"]=="jvm"})
        self.assertTrue(methods)
        with tempfile.TemporaryDirectory() as tmp:
            folder=pathlib.Path(tmp);suite=ET.Element("testsuite")
            for i,(cls,method) in enumerate(methods):
                if i==0 and mode=="missing": continue
                t=ET.SubElement(suite,"testcase",classname=cls,name=method)
                if i==0 and mode in ("failure","skipped"): ET.SubElement(t,mode)
            ET.ElementTree(suite).write(folder/"fixture.xml",encoding="utf-8")
            output=folder/"report.json"
            env={k:v for k,v in os.environ.items() if k not in ("GITHUB_ACTIONS","GITHUB_SHA","MMB_PR_HEAD","MMB_PR_BASE")}
            result=subprocess.run([sys.executable,str(ROOT/"scripts/collect_case_evidence.py"),"jvm",str(folder),str(output)],env=env,capture_output=True,text=True)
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
if __name__=="__main__": unittest.main()

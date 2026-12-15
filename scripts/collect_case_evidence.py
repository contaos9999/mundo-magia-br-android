#!/usr/bin/env python3
"""Record exact executed JUnit methods against canonical case IDs. Never certify a case from partial evidence."""
import csv, hashlib, json, os, pathlib, subprocess, sys, xml.etree.ElementTree as ET
from case_binding_revision import active_bindings
from private_media_receipt import ROUTINE_MEDIA_METHODS, signed_routine_observations
root=pathlib.Path(__file__).resolve().parents[1]
stage, result_dir, output = sys.argv[1:4]
assert stage in {"jvm","android"}
with (root/"matrizes/testes.csv").open(encoding="utf-8-sig",newline="") as f:
    cases=list(csv.DictReader(f,delimiter=";"))
assert len(cases)==257 and len({c["ID"] for c in cases})==257
bindings=active_bindings()
public_only = os.environ.get("MMB_PUBLIC_CASES_ONLY") == "true"
if public_only:
    assert os.environ.get("GITHUB_EVENT_NAME") in {"push", "workflow_dispatch"}, "PRs require the full evidence"
    bindings = [b for b in bindings if (b["classname"], b["method"]) not in ROUTINE_MEDIA_METHODS]
assert all(b["caseId"] in {c["ID"] for c in cases} and b["coverage"] in {"PARTIAL","COMPLETE"} for b in bindings)
assert len({(b["caseId"],b["stage"],b["classname"],b["method"]) for b in bindings})==len(bindings)
tests={}
for path in sorted(pathlib.Path(result_dir).rglob("*.xml")):
    raw=path.read_bytes()
    try: doc=ET.fromstring(raw)
    except ET.ParseError: continue
    digest=hashlib.sha256(raw).hexdigest()
    for t in doc.iter("testcase"):
        ident=(t.get("classname",""),t.get("name",""))
        status="FAIL" if t.find("failure") is not None or t.find("error") is not None else "SKIPPED" if t.find("skipped") is not None else "PASS"
        tests.setdefault(ident,[]).append({"result":status,"xml":str(path.relative_to(root)) if path.is_relative_to(root) else str(path),"sha256":digest})
if stage == "android" and (receipt := os.environ.get("MMB_SIGNED_CASE_RECEIPT")):
    head = os.environ["MMB_PR_HEAD"]
    tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=root, text=True).strip()
    verified = signed_routine_observations(pathlib.Path(receipt).read_bytes(),
        os.environ["MMB_PRIVATE_MEDIA_PRODUCER_PEM"].encode("ascii"), head, os.environ["MMB_PR_BASE"],
        tree, int(os.environ["MMB_API"]))
    for ident, result in verified.items():
        assert ident not in tests, "Duplicate signed/public observation"
        tests[ident] = [result]
out=[]
missing=[]
nonpassing=[]
for case in cases:
    links=[]
    for b in bindings:
        if b["caseId"]!=case["ID"] or b["stage"]!=stage: continue
        records=tests.get((b["classname"],b["method"]),[])
        if not records: missing.append((b["caseId"],b["classname"],b["method"]))
        elif any(r["result"]!="PASS" for r in records): nonpassing.append((b["caseId"],b["classname"],b["method"]))
        links.append({**b,"observations":records})
    out.append({"caseId":case["ID"],"requirement":case["Rastreio"],"materialVerdict":"PENDING","evidence":links})
checkout=subprocess.check_output(["git","rev-parse","HEAD"],cwd=root,text=True).strip()
event_sha=os.environ.get("GITHUB_SHA",checkout)
source_sha=os.environ.get("MMB_PR_HEAD",checkout)
base_sha=os.environ.get("MMB_PR_BASE",checkout)
if os.environ.get("GITHUB_ACTIONS")=="true":
    assert checkout==event_sha,"Tested checkout differs from GitHub event SHA"
    assert all(len(s)==40 and all(c in "0123456789abcdef" for c in s) for s in (source_sha,base_sha,checkout))
report={"head":source_sha,"testedCheckout":checkout,"eventSha":event_sha,"baseSha":base_sha,"run":os.environ.get("GITHUB_RUN_ID","local"),"attempt":os.environ.get("GITHUB_RUN_ATTEMPT","local"),"job":os.environ.get("GITHUB_JOB","local"),"api":os.environ.get("MMB_API",""),"stage":stage,"cases":out,"missing":missing,"nonpassing":nonpassing}
if stage == "android" and pathlib.Path("ci-api-source.json").is_file():
    report["publicXmlSource"] = json.loads(pathlib.Path("ci-api-source.json").read_text())
if stage == "jvm" and pathlib.Path("ci-jvm-source.json").is_file():
    report["historicalJvmSource"] = json.loads(pathlib.Path("ci-jvm-source.json").read_text())
pathlib.Path(output).write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n")
print("Canonical cases:",len(out),"partial bindings observed:",sum(bool(b["observations"]) for c in out for b in c["evidence"]),"missing:",len(missing))
if missing:
    print("Mapped methods without XML evidence:",missing)
if nonpassing:
    print("Mapped methods with nonpassing observations:",nonpassing)
if missing or nonpassing:
    sys.exit(1)

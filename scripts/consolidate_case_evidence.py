#!/usr/bin/env python3
"""Consolidate genuine JUnit receipts from verified producers of the same candidate/run. Partial observations never certify material cases."""
import collections, csv, hashlib, json, os, pathlib, subprocess, sys, xml.etree.ElementTree as ET
from fetch_case_evidence import receipt_attempt
from case_binding_revision import active_bindings, binding_revision
from private_media_receipt import ROUTINE_MEDIA_METHODS, signed_routine_observations
ROOT=pathlib.Path(__file__).resolve().parents[1]
source=pathlib.Path(sys.argv[1])
output=pathlib.Path(sys.argv[2])
def read_csv(path):
    with path.open(encoding="utf-8-sig",newline="") as handle:
        return list(csv.DictReader(handle,delimiter=";"))
cases=read_csv(ROOT/"matrizes/testes.csv")
triage=read_csv(ROOT/"docs/auditoria/testes.csv")
canonical={c["ID"]:c for c in cases}
review={c["ID"]:c for c in triage}
assert len(cases)==len(canonical)==len(triage)==len(review)==257 and canonical.keys()==review.keys()
original_bindings=json.loads((ROOT/"docs/auditoria/executable_bindings.json").read_text())
bindings=active_bindings()
public_only = os.environ.get("MMB_PUBLIC_CASES_ONLY") == "true"
if public_only:
    assert os.environ.get("GITHUB_EVENT_NAME") in {"push", "workflow_dispatch"}, "PRs require the full evidence"
    bindings = [b for b in bindings if (b["classname"], b["method"]) not in ROUTINE_MEDIA_METHODS]
key=lambda b:(b["caseId"],b["stage"],b["classname"],b["method"])
by_key={key(b):b for b in bindings}
assert len(by_key)==len(bindings)
assert all(b["coverage"] in {"PARTIAL","COMPLETE"} for b in bindings)
# Dedicated laboratory methods are not part of the routine four-API XML suite.
# Preserve their separate mandatory certification gate; never turn references into observations.
dedicated=json.loads((ROOT/"docs/auditoria/phase02_dedicated_bindings.json").read_text())
special=dedicated["bindings"]
assert dedicated["schema"]==1 and len(special)==dedicated["dedicatedCount"]==15
assert dedicated["routineCount"]==len(original_bindings) and dedicated["currentTotal"]==len(original_bindings)+len(special)==dedicated["originalTotal"]+dedicated["addedCount"]
assert len({key(b) for b in special})==len(special) and not ({key(b) for b in special} & set(by_key))
assert not ({(b["classname"],b["method"]) for b in special} & {(b["classname"],b["method"]) for b in bindings})
assert all(b["caseId"] in canonical and b["stage"]=="android" and b["coverage"]=="PARTIAL" and b["executionRoute"] and b["receiptStatus"] in {"OBSERVED_PASS_REVIEW_REQUIRED","PENDING"} for b in special)
rules=json.loads((ROOT/"docs/auditoria/complete_case_rules.json").read_text())
rules_by_case={r["caseId"]:r for r in rules}
assert len(rules_by_case)==len(rules)
complete=[b for b in bindings if b["coverage"]=="COMPLETE"]
assert len(complete)==len(rules)
for b in complete:
    r=rules_by_case[b["caseId"]]
    assert b["stage"]=="android" and b["classname"]==r["classname"] and b["method"]==r["method"]
    assert r["criterion"]==canonical[r["caseId"]]["Procedimento / resultado esperado"] and r["requiredApis"]==["31","33","34","35"]
environments={"case-evidence-jvm":("jvm","")}
environments.update({f"case-evidence-android-{api}":("android",str(api)) for api in (31,33,34,35)})
checkout=subprocess.check_output(["git","rev-parse","HEAD"],cwd=ROOT,text=True).strip()
head=os.environ.get("MMB_PR_HEAD",checkout)
base=os.environ.get("MMB_PR_BASE",checkout)
run=os.environ.get("GITHUB_RUN_ID","local")
attempt=os.environ.get("GITHUB_RUN_ATTEMPT","local")
identity={"head":head,"base":base,"testedCheckout":checkout,"eventSha":checkout,"run":run,"attempt":attempt}
provenance=json.loads((source/"producer-provenance.json").read_text()) if os.environ.get("GITHUB_ACTIONS")=="true" else None
signed_path = os.environ.get("MMB_SIGNED_CASE_RECEIPT")
signed = pathlib.Path(signed_path).read_bytes() if signed_path else None
if signed is not None:
    tree = subprocess.check_output(["git", "rev-parse", "HEAD^{tree}"], cwd=ROOT, text=True).strip()
    pem = os.environ["MMB_PRIVATE_MEDIA_PRODUCER_PEM"].encode("ascii")
all_observations=collections.defaultdict(list)
equivalents = provenance.get("equivalentApis", {}) if provenance else {}
jvm_equivalent = provenance.get("equivalentJvm") if provenance else None
for artifact,(stage,api) in environments.items():
    folder=source/artifact
    candidates=list(folder.rglob("case-evidence-"+stage+".json"))
    assert len(candidates)==1, f"Missing/duplicate {artifact}"
    receipt=json.loads(candidates[0].read_text())
    assert (receipt["stage"],receipt["api"])==(stage,api)
    assert receipt.get("publicXmlSource") == equivalents.get(api), "Unverified historical API marker"
    assert receipt.get("historicalJvmSource") == (jvm_equivalent if stage == "jvm" else None), "Unverified historical JVM marker"
    verified_attempt=receipt_attempt(provenance,identity,artifact,stage,api) if provenance is not None else attempt
    assert (receipt["head"],receipt["baseSha"],receipt["testedCheckout"],receipt["eventSha"],receipt["run"],receipt["attempt"])==(head,base,checkout,checkout,run,verified_attempt)
    assert not receipt["missing"] and not receipt["nonpassing"]
    assert receipt["job"]==("build" if stage=="jvm" else "android-instrumented") or os.environ.get("GITHUB_ACTIONS")!="true"
    raw_folder=folder if stage=="jvm" else source/f"android-test-results-{api}"
    xmls={}
    observed_status=collections.defaultdict(list)
    for path in raw_folder.rglob("*.xml"):
        raw=path.read_bytes();digest=hashlib.sha256(raw).hexdigest()
        try: doc=ET.fromstring(raw)
        except ET.ParseError: continue
        for t in doc.iter("testcase"):
            ident=(t.get("classname",""),t.get("name",""))
            result="FAIL" if t.find("failure") is not None or t.find("error") is not None else "SKIPPED" if t.find("skipped") is not None else "PASS"
            xmls.setdefault(digest,set()).add((ident,result))
            observed_status[ident].append(result)
    verified_signed={}
    if signed is not None and stage == "android":
        verified_signed=signed_routine_observations(signed, pem, head, base, tree, int(api))
        for ident, obs in verified_signed.items():
            assert ident not in observed_status, "Duplicate signed/public observation"
            observed_status[ident] = ["PASS"]
            xmls.setdefault(obs["sha256"], set()).add((ident, "PASS"))
    seen=set()
    rows=receipt["cases"]
    assert len(rows)==257 and {c["caseId"] for c in rows}==canonical.keys()
    for row in rows:
        cid=row["caseId"]
        assert row["requirement"]==canonical[cid]["Rastreio"] and row["materialVerdict"]=="PENDING"
        for b in row["evidence"]:
            k=key(b)
            assert k in by_key and k not in seen and b["caseId"]==cid and b["stage"]==stage
            assert all(b.get(name)==value for name,value in by_key[k].items())
            seen.add(k)
            assert b["observations"]
            assert observed_status[(b["classname"],b["method"])]==["PASS"], f"Missing, duplicate or nonpassing raw JUnit result: {k}"
            assert len(b["observations"])==1
            for obs in b["observations"]:
                assert obs["result"]=="PASS"
                assert ((b["classname"],b["method"]),"PASS") in xmls.get(obs["sha256"],set()), f"XML proof missing: {k}"
            observation={"environment":artifact,"binding":by_key[k],"observations":b["observations"]}
            if api in equivalents and (b["classname"],b["method"]) not in ROUTINE_MEDIA_METHODS:
                observation["historicalSource"]=equivalents[api]
            signed_observation=verified_signed.get((b["classname"],b["method"]))
            if signed_observation is not None:
                assert b["observations"]==[signed_observation], "Signed observation was changed"
                if signed_observation.get("historicalSource"):
                    observation["historicalSource"]=signed_observation["historicalSource"]
            if stage == "jvm" and jvm_equivalent:
                observation["historicalSource"]=jvm_equivalent
            all_observations[cid].append(observation)
    assert seen=={k for k in by_key if k[1]==stage}
rows=[]
for cid,c in canonical.items():
    t=review[cid]
    assert t["Procedimento original"]==c["Procedimento / resultado esperado"] and t["Ambiente"]==c["Ambiente"] and t["Rastreio"]==c["Rastreio"]
    evidence=all_observations[cid]
    material="PENDING"
    if cid in rules_by_case and os.environ.get("GITHUB_ACTIONS")=="true":
        required={"case-evidence-android-"+api for api in rules_by_case[cid]["requiredApis"]}
        actual={e["environment"] for e in evidence if e["binding"]["coverage"]=="COMPLETE"}
        if actual==required and not any("historicalSource" in e for e in evidence): material="PASS"
    rows.append({"caseId":cid,"trace":c["Rastreio"],"version":c["Versão"],"type":c["Tipo"],"criterion":c["Procedimento / resultado esperado"],"environment":c["Ambiente"],"candidate":t["Código/teste candidato"],"gap":t["Lacuna"],"automatedEvidence":"COMPLETE_PASS" if material=="PASS" else "PARTIAL_PASS" if evidence else "NO_MAPPED_EXECUTION","materialVerdict":material,"observations":evidence})
report={"head":head,"base":base,"testedCheckout":checkout,"run":run,"attempt":attempt,"caseCount":len(rows),"partialCases":sum(bool(r["observations"]) for r in rows),"materialPass":sum(r["materialVerdict"]=="PASS" for r in rows),"materialPending":sum(r["materialVerdict"]=="PENDING" for r in rows),"cases":rows}
report["dedicatedPhase02Evidence"]={"status":"SEPARATE_ADJUDICATION_REQUIRED","bindingCount":len(special),"manifestSha256":hashlib.sha256((ROOT/"docs/auditoria/phase02_dedicated_bindings.json").read_bytes()).hexdigest(),"bindings":[{"caseId":b["caseId"],"classname":b["classname"],"method":b["method"],"route":b["executionRoute"],"referenceStatus":b["receiptStatus"],"applicability":"HISTORICAL" if b["executionRoute"] in binding_revision()["historicalDedicatedRoutes"] else "CURRENT","materialVerdict":"PENDING"} for b in special]}
report["bindingRevision"] = binding_revision()["revision"]
if public_only:
    report["mediaEvidence"] = "SEPARATE_PR_CERTIFICATION_REQUIRED"
if provenance is not None: report["producerProvenance"]=provenance
from ci_private_media_equivalence import historical_marker
media_equivalence=historical_marker(signed) if signed is not None else None
if media_equivalence:
    report["historicalMediaEquivalence"]=media_equivalence
if equivalents or jvm_equivalent or media_equivalence:
    report["historicalEquivalentApis"]=sorted(equivalents)
    report["historicalEquivalentJvm"]=bool(jvm_equivalent)
    report["historicalEquivalentCases"]=[r["caseId"] for r in rows if any(
        "historicalSource" in e for e in r["observations"])]
output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n")
print("Validated 257 original cases:",report["partialCases"],"with authenticated XML links;",report["materialPass"],"material PASS;",report["materialPending"],"pending material adjudication.")

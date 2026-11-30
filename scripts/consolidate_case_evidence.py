#!/usr/bin/env python3
"""Consolidate genuine same-attempt JUnit receipts. Partial observations never certify material cases."""
import collections, csv, hashlib, json, os, pathlib, subprocess, sys, xml.etree.ElementTree as ET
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
bindings=json.loads((ROOT/"docs/auditoria/executable_bindings.json").read_text())
key=lambda b:(b["caseId"],b["stage"],b["classname"],b["method"])
by_key={key(b):b for b in bindings}
assert len(by_key)==len(bindings)
assert all(b["coverage"]=="PARTIAL" for b in bindings)
environments={"case-evidence-jvm":("jvm","")}
environments.update({f"case-evidence-android-{api}":("android",str(api)) for api in (31,33,34,35)})
checkout=subprocess.check_output(["git","rev-parse","HEAD"],cwd=ROOT,text=True).strip()
head=os.environ.get("MMB_PR_HEAD",checkout)
base=os.environ.get("MMB_PR_BASE",checkout)
run=os.environ.get("GITHUB_RUN_ID","local")
attempt=os.environ.get("GITHUB_RUN_ATTEMPT","local")
all_observations=collections.defaultdict(list)
for artifact,(stage,api) in environments.items():
    folder=source/artifact
    candidates=list(folder.rglob("case-evidence-"+stage+".json"))
    assert len(candidates)==1, f"Missing/duplicate {artifact}"
    receipt=json.loads(candidates[0].read_text())
    assert (receipt["stage"],receipt["api"])==(stage,api)
    assert (receipt["head"],receipt["baseSha"],receipt["testedCheckout"],receipt["eventSha"],receipt["run"],receipt["attempt"])==(head,base,checkout,checkout,run,attempt)
    assert not receipt["missing"] and not receipt["nonpassing"]
    raw_folder=folder if stage=="jvm" else source/f"android-test-results-{api}"
    xmls={}
    for path in raw_folder.rglob("*.xml"):
        raw=path.read_bytes();digest=hashlib.sha256(raw).hexdigest()
        try: doc=ET.fromstring(raw)
        except ET.ParseError: continue
        for t in doc.iter("testcase"):
            ident=(t.get("classname",""),t.get("name",""))
            result="FAIL" if t.find("failure") is not None or t.find("error") is not None else "SKIPPED" if t.find("skipped") is not None else "PASS"
            xmls.setdefault(digest,set()).add((ident,result))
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
            for obs in b["observations"]:
                assert obs["result"]=="PASS"
                assert ((b["classname"],b["method"]),"PASS") in xmls.get(obs["sha256"],set()), f"XML proof missing: {k}"
            all_observations[cid].append({"environment":artifact,"binding":by_key[k],"observations":b["observations"]})
    assert seen=={k for k in by_key if k[1]==stage}
rows=[]
for cid,c in canonical.items():
    t=review[cid]
    assert t["Procedimento original"]==c["Procedimento / resultado esperado"] and t["Ambiente"]==c["Ambiente"] and t["Rastreio"]==c["Rastreio"]
    evidence=all_observations[cid]
    rows.append({"caseId":cid,"trace":c["Rastreio"],"version":c["Versão"],"type":c["Tipo"],"criterion":c["Procedimento / resultado esperado"],"environment":c["Ambiente"],"candidate":t["Código/teste candidato"],"gap":t["Lacuna"],"automatedEvidence":"PARTIAL_PASS" if evidence else "NO_MAPPED_EXECUTION","materialVerdict":"PENDING","observations":evidence})
report={"head":head,"base":base,"testedCheckout":checkout,"run":run,"attempt":attempt,"caseCount":len(rows),"partialCases":sum(bool(r["observations"]) for r in rows),"materialPass":0,"materialPending":len(rows),"cases":rows}
output.write_text(json.dumps(report,ensure_ascii=False,indent=2)+"\n")
print("Validated 257 original cases:",report["partialCases"],"with partial authenticated XML links;",report["materialPending"],"pending material adjudication.")

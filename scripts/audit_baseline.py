#!/usr/bin/env python3
"""Structural audit and campaign inventory; deliberately does not certify runtime behavior."""
import csv
import json
import pathlib
import re
import sys
from collections import Counter
from case_binding_revision import active_bindings

ROOT = pathlib.Path(__file__).resolve().parents[1]
SIZES = {"modulos":40,"requisitos":96,"integracoes":123,"testes":257,
         "fluxos_e2e":23,"compatibilidade_versoes":15,"riscos":14}
tables = {}
for name, expected in SIZES.items():
    with (ROOT / "matrizes" / (name + ".csv")).open(encoding="utf-8-sig", newline="") as stream:
        rows = list(csv.DictReader(stream, delimiter=";"))
    assert len(rows) == expected, (name, len(rows), expected)
    assert all(row.get("ID") and None not in row and None not in row.values() for row in rows), name
    table = {row["ID"]: row for row in rows}
    assert len(table) == len(rows), ("duplicate ID", name)
    tables[name] = table
m, r, i, t = (tables[n] for n in ("modulos","requisitos","integracoes","testes"))
dependencies = set()
for ident, row in m.items():
    for dep in filter(None, row["Dependências obrigatórias"].split(",")):
        assert dep in m and int(m[dep]["Ordem topológica"]) < int(row["Ordem topológica"]), (ident, dep)
        dependencies.add((dep, ident))
for ident, row in r.items():
    assert row["Módulo"] in m or row["Módulo"] == "TRANSVERSAL", ident
    assert row["Teste"] in t and t[row["Teste"]]["Rastreio"] == ident, ident
for ident, row in i.items():
    assert row["Provedor"] in m and row["Consumidor"] in m, ident
    assert "T-"+ident in t and t["T-"+ident]["Rastreio"] == ident, ident
    assert row["Contrato"] == m[row["Provedor"]]["Contrato publicado"], ident
required_contracts = {(row["Provedor"], row["Consumidor"]) for row in i.values() if row["Tipo"] == "Obrigatória"}
assert required_contracts == dependencies, (dependencies - required_contracts, required_contracts - dependencies)
for ident, row in tables["fluxos_e2e"].items():
    assert ident in t and all(dep in m for dep in row["Módulos"].split(",")), ident
for ident in tables["compatibilidade_versoes"]:
    assert "T-"+ident in t and t["T-"+ident]["Rastreio"] == ident, ident
expected_tests = {row["Teste"] for row in r.values()} | {"T-"+key for key in i} | set(tables["fluxos_e2e"]) | {"T-"+key for key in tables["compatibilidade_versoes"]}
assert set(t) == expected_tests, (set(t)-expected_tests,expected_tests-set(t))
print("PASS: inventory counts, unique IDs and structural references only.")
print("Case types:", dict(Counter(row["Tipo"] for row in t.values())))

# Check active bindings against the actual Kotlin test sources. Historical
# bindings retired by the approved revision remain available for traceability.
sources = {}
for source_root in (ROOT / "app/src", ROOT / "core/domain/src"):
    for path in source_root.rglob("*.kt"):
        sources.setdefault(path.stem, []).append(path.read_text(encoding="utf-8"))
for binding in active_bindings():
    assert binding["caseId"] in t, binding
    class_name = binding["classname"].rsplit(".", 1)[-1]
    method = re.escape(binding["method"])
    assert any(re.search(r"\bfun\s+" + method + r"\s*\(", source) for source in sources.get(class_name, [])), binding

history = json.loads((ROOT / "docs/auditoria/historical_versions.json").read_text(encoding="utf-8"))
destination = next(version for version in history["versions"] if version["key"] == "current")
database = (ROOT / "app/src/main/java/br/com/mundomagia/app/LocalDatabase.kt").read_text(encoding="utf-8")
app_gradle = (ROOT / "app/build.gradle.kts").read_text(encoding="utf-8")
schema = re.search(r"@Database\s*\([\s\S]*?\bversion\s*=\s*(\d+)", database)
version_code = re.search(r"\bversionCode\s*=\s*(\d+)", app_gradle)
assert schema and int(schema[1]) == destination["schema"], "Historical upgrade target has a stale Room schema"
assert version_code and int(version_code[1]) == destination["versionCode"], "Historical upgrade target has a stale APK version code"

# Audit a versioned overlay without replacing the canonical tables or their statuses.
overlay = ROOT / "matrizes" / "gesture-first-1"
if overlay.exists():
    assert {p.stem for p in overlay.glob("*.csv")} == tables.keys()
    revision_counts = {}
    for name, original in tables.items():
        with (overlay / (name + ".csv")).open(encoding="utf-8-sig", newline="") as stream:
            rows = list(csv.DictReader(stream, delimiter=";"))
        keys = {row["ID"] for row in rows}
        assert rows and len(keys) == len(rows) and keys <= original.keys(), name
        for row in rows:
            baseline = original[row["ID"]]
            description = " | ".join(v for k, v in baseline.items() if k not in ("ID", "Status", "Evidência", "Commit"))
            assert row["Descrição original"] == description, (name, row["ID"])
            assert all(value and value.strip() for value in row.values()), (name, row["ID"])
            assert "homologado" not in row["Situação material"].lower(), (name, row["ID"])
            assert len(row["SHA base"]) == 40 and all(c in "0123456789abcdef" for c in row["SHA base"])
        revision_counts[name] = len(rows)
    print("Gesture First overlays validated against original IDs:", revision_counts)
if len(sys.argv) > 1:
    with pathlib.Path(sys.argv[1]).open("w",encoding="utf-8-sig",newline="") as stream:
        columns=["ID","Rastreio","Versão","Tipo","Procedimento / resultado esperado","Ambiente",
                 "Resultado material","Evidência","HEAD da evidência","Observações"]
        writer=csv.DictWriter(stream,fieldnames=columns,delimiter=";")
        writer.writeheader()
        for row in t.values():
            writer.writerow({**{key:row[key] for key in columns[:6]},"Resultado material":"PENDENTE DE ADJUDICAÇÃO INDIVIDUAL",
                             "Evidência":"","HEAD da evidência":"","Observações":""})

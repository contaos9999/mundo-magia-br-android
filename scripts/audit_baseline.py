#!/usr/bin/env python3
"""Structural audit and campaign inventory; deliberately does not certify runtime behavior."""
import csv
import pathlib
import sys
from collections import Counter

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
for ident, row in m.items():
    for dep in filter(None, row["Dependências obrigatórias"].split(",")):
        assert dep in m and int(m[dep]["Ordem topológica"]) < int(row["Ordem topológica"]), (ident, dep)
for ident, row in r.items():
    assert row["Módulo"] in m or row["Módulo"] == "TRANSVERSAL", ident
    assert row["Teste"] in t and t[row["Teste"]]["Rastreio"] == ident, ident
for ident, row in i.items():
    assert row["Provedor"] in m and row["Consumidor"] in m, ident
    assert "T-"+ident in t and t["T-"+ident]["Rastreio"] == ident, ident
for ident, row in tables["fluxos_e2e"].items():
    assert ident in t and all(dep in m for dep in row["Módulos"].split(",")), ident
for ident in tables["compatibilidade_versoes"]:
    assert "T-"+ident in t and t["T-"+ident]["Rastreio"] == ident, ident
expected_tests = {row["Teste"] for row in r.values()} | {"T-"+key for key in i} | set(tables["fluxos_e2e"]) | {"T-"+key for key in tables["compatibilidade_versoes"]}
assert set(t) == expected_tests, (set(t)-expected_tests,expected_tests-set(t))
print("PASS: inventory counts, unique IDs and structural references only.")
print("Case types:", dict(Counter(row["Tipo"] for row in t.values())))
if len(sys.argv) > 1:
    with pathlib.Path(sys.argv[1]).open("w",encoding="utf-8-sig",newline="") as stream:
        columns=["ID","Rastreio","Versão","Tipo","Procedimento / resultado esperado","Ambiente",
                 "Resultado material","Evidência","HEAD da evidência","Observações"]
        writer=csv.DictWriter(stream,fieldnames=columns,delimiter=";")
        writer.writeheader()
        for row in t.values():
            writer.writerow({**{key:row[key] for key in columns[:6]},"Resultado material":"PENDENTE DE ADJUDICAÇÃO INDIVIDUAL",
                             "Evidência":"","HEAD da evidência":"","Observações":""})

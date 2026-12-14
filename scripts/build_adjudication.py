"""Join the verified CI receipts with the original modules, requirements and contracts."""
import argparse
import csv
import json
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
PASS = "PASS MATERIAL"
OPEN = "PENDENTE DE PROVA INTEGRAL"


def by_id(relative, count):
    with (ROOT / relative).open(encoding="utf-8-sig", newline="") as stream:
        rows = list(csv.DictReader(stream, delimiter=";"))
    indexed = {item["ID"]: item for item in rows}
    if len(rows) != count or len(indexed) != count:
        raise ValueError(f"Unexpected IDs in {relative}")
    return indexed


def build(evidence):
    plan = by_id("matrizes/testes.csv", 257)
    modules = by_id("matrizes/modulos.csv", 40)
    requirements = by_id("matrizes/requisitos.csv", 96)
    requirement_review = by_id("docs/auditoria/requisitos.csv", 96)
    integrations = by_id("matrizes/integracoes.csv", 123)
    integration_review = by_id("docs/auditoria/integracoes.csv", 123)
    routes = json.loads((ROOT / "docs/auditoria/execution_routes.json").read_text())
    if routes["schema"] != 1:
        raise ValueError("Unsupported execution route schema")
    route_by_case = {}
    for name, route in routes["routes"].items():
        for case_id in route["ids"]:
            if case_id in route_by_case:
                raise ValueError(f"Duplicate execution route for {case_id}")
            route_by_case[case_id] = (name, route["next"])
    receipts = {row["caseId"]: row for row in evidence["cases"]}
    if plan.keys() != receipts.keys() or plan.keys() != route_by_case.keys() or len(evidence["cases"]) != 257:
        raise ValueError("Case inventory does not match original test plan")
    if requirement_review.keys() != requirements.keys() or integration_review.keys() != integrations.keys():
        raise ValueError("Triage IDs do not match canonical inventory")

    cases = {}
    for case_id, original in plan.items():
        proof = receipts[case_id]
        criterion = original["Procedimento / resultado esperado"]
        if proof["criterion"] != criterion or proof["environment"] != original["Ambiente"]:
            raise ValueError(f"Original criterion or environment changed for {case_id}")
        receipt_status = proof["materialVerdict"]
        if receipt_status not in {"PASS", "PENDING"}:
            raise ValueError(f"Unexpected material verdict for {case_id}: {receipt_status}")
        if receipt_status == "PASS" and (
            proof["automatedEvidence"] != "COMPLETE_PASS" or not proof["observations"]
        ):
            raise ValueError(f"Missing complete proof for {case_id}")
        status = PASS if receipt_status == "PASS" else OPEN
        route, action = route_by_case[case_id]
        cases[case_id] = {
            "criterion": criterion,
            "trace": original["Rastreio"],
            "status": status,
            "environment": original["Ambiente"],
            "route": route,
            "availableEvidence": proof["automatedEvidence"],
            "checks": proof["observations"],
            "openCriterion": None if status == PASS else proof["gap"],
            "nextAction": None if status == PASS else action,
            "remainingWork": None if status == PASS else f"{proof['gap']} {action}",
        }

    contracts = {}
    for code, original in integrations.items():
        review = integration_review[code]
        case_id = f"T-{code}"
        verdict = cases[case_id]
        if review["Semântica original"] != original["Semântica"] or review["Validação original"] != original["Validação"]:
            raise ValueError(f"Original integration changed for {code}")
        if (review["Provedor"], review["Consumidor"], review["Contrato"]) != (
            original["Provedor"], original["Consumidor"], original["Contrato"]
        ) or verdict["trace"] != code:
            raise ValueError(f"Integration endpoints or case changed for {code}")
        contracts[code] = {
            "producer": original["Provedor"],
            "consumer": original["Consumidor"],
            "schema": original["Contrato"],
            "status": verdict["status"],
            "case": case_id,
            "criterion": original["Semântica"],
            "validation": original["Validação"],
            "availableEvidence": verdict["availableEvidence"],
            "checks": verdict["checks"],
            "openCriterion": verdict["openCriterion"],
            "nextAction": verdict["nextAction"],
            "producerCandidate": review["Código produtor candidato"],
            "consumerCandidate": review["Código consumidor candidato"],
            "remainingWork": verdict["remainingWork"],
        }

    requirement_rows = {}
    for code, original in requirements.items():
        review = requirement_review[code]
        if review["Critério original"] != original["Requisito / critério"] or review["Módulo"] != original["Módulo"]:
            raise ValueError(f"Original requirement changed for {code}")
        primary = original["Teste"]
        if review["Teste"] != primary or primary not in cases or cases[primary]["trace"] != code:
            raise ValueError(f"Primary case changed for {code}")
        related = [case_id for case_id, item in cases.items() if code in {
            part.strip() for part in item["trace"].split(",")
        }]
        requirement_rows[code] = {
            "module": original["Módulo"],
            "criterion": original["Requisito / critério"],
            "primaryCase": primary,
            "status": "AGUARDA ADJUDICAÇÃO DO CRITÉRIO" if cases[primary]["status"] == PASS else OPEN,
            "nextAction": cases[primary]["nextAction"] or "Conferir a cobertura do requisito original.",
            "cases": {case_id: cases[case_id]["status"] for case_id in related},
            "reviewedGap": review["Lacuna identificada"],
        }

    module_rows = {}
    for code, original in modules.items():
        linked_requirements = [key for key, row in requirement_rows.items() if row["module"] == code]
        linked_contracts = [key for key, row in contracts.items() if code in (row["producer"], row["consumer"])]
        module_rows[code] = {
            "name": original["Nome"],
            "version": original["Versão"],
            "requirements": linked_requirements,
            "contracts": linked_contracts,
            "requirementCaseResults": dict(Counter(
                cases[requirement_rows[key]["primaryCase"]]["status"] for key in linked_requirements
            )),
            "contractResults": dict(Counter(contracts[key]["status"] for key in linked_contracts)),
        }

    return {
        "head": evidence["head"],
        "base": evidence["base"],
        "testedCheckout": evidence["testedCheckout"],
        "run": evidence["run"],
        "attempt": evidence["attempt"],
        **({"producerProvenance": evidence["producerProvenance"]} if "producerProvenance" in evidence else {}),
        "notes": [
            "O julgamento de um caso segue o recibo autenticado do mesmo run.",
            "Uma rota de campanha física não torna a pendência exclusivamente externa.",
            "Módulos e requisitos apresentam a situação de seus vínculos. A homologação integral requer julgamento de seus critérios.",
        ],
        "caseResults": dict(Counter(row["status"] for row in cases.values())),
        "contractResults": dict(Counter(row["status"] for row in contracts.values())),
        "requirementResults": dict(Counter(row["status"] for row in requirement_rows.values())),
        "modules": module_rows,
        "requirements": requirement_rows,
        "contracts": contracts,
        "cases": cases,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    report = build(json.loads(args.source.read_text(encoding="utf-8")))
    args.output.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(report["caseResults"])


if __name__ == "__main__":
    main()

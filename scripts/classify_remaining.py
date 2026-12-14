"""Gera plano individual sem atribuir veredito ou alterar matriz canônica."""
import csv
import json
import sys
from pathlib import Path

root = Path(__file__).resolve().parents[1]
with (root / "matrizes/testes.csv").open(encoding="utf-8-sig", newline="") as stream:
    cases = list(csv.DictReader(stream, delimiter=";"))
manifest = json.loads((root / "docs/auditoria/execution_routes.json").read_text(encoding="utf-8"))
assert manifest["schema"] == 1
routes = {}
for name, route in manifest["routes"].items():
    for case in route["ids"]:
        if case in routes:
            raise ValueError("Rota duplicada: " + case)
        routes[case] = (name, route["next"])
ids = [case["ID"] for case in cases]
if len(ids) != 257 or len(set(ids)) != 257 or set(ids) != set(routes):
    raise ValueError("Rotas não coincidem com os 257 IDs originais")
with Path(sys.argv[1]).open("w", encoding="utf-8", newline="") as stream:
    writer = csv.writer(stream, delimiter=";")
    writer.writerow(["ID", "Versão", "Critério original", "Ambiente original", "Rota prioritária", "Próxima ação", "Natureza"])
    for case in cases:
        route, action = routes[case["ID"]]
        writer.writerow([case["ID"], case["Versão"], case["Procedimento / resultado esperado"], case["Ambiente"], route, action, "PLANEJAMENTO_SEM_VEREDITO"])
print("257 rotas únicas verificadas; nenhum PASS atribuído.")

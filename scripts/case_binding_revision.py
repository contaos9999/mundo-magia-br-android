"""Keep historical executable bindings intact and apply the active revision at collection."""
import json
from pathlib import Path

AUDIT = Path(__file__).resolve().parents[1] / "docs" / "auditoria"


def binding_revision():
    return json.loads((AUDIT / "gesture-first-bindings.json").read_text())


def binding_key(binding):
    return (binding["caseId"], binding["classname"], binding["method"])


def active_bindings():
    original = json.loads((AUDIT / "executable_bindings.json").read_text())
    revision = binding_revision()
    retired = {tuple(key) for key in revision["retired"]}
    extra = revision["observations"]
    assert revision["revision"] == "gesture-first-1"
    assert retired <= {binding_key(binding) for binding in original if binding["coverage"] == "PARTIAL"}
    assert all(binding["coverage"] == "PARTIAL" for binding in extra)
    rows = [binding for binding in original if binding_key(binding) not in retired] + extra
    assert len({binding_key(binding) for binding in rows}) == len(rows)
    dedicated = json.loads((AUDIT / "phase02_dedicated_bindings.json").read_text())
    special = {(binding["classname"], binding["method"]) for binding in dedicated["bindings"]}
    routine = {(binding["classname"], binding["method"]) for binding in rows}
    assert not routine & special, "A test method must belong to exactly one evidence route"
    return rows

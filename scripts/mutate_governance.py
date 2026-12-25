#!/usr/bin/env python3
"""Disables each control in an isolated copy and checks that the matrix notices."""
import ast
import json
import os
import shutil
import subprocess
import sys
import tempfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
MODULES = ("verify_ai_review.py", "verdict_ledger.py", "governance_evidence.py", "ai_review_gate.py",
           "verify_lab_before_signing.py")


class Disable(ast.NodeTransformer):
    def __init__(self, target):
        self.target, self.count = target, 0

    def visit_Call(self, node):
        self.generic_visit(node)
        if getattr(node.func, "id", getattr(node.func, "attr", None)) == "require":
            if self.count == self.target:
                node.args[0] = ast.Constant(True)
            self.count += 1
        return node


def controls(source):
    counter = Disable(-1)
    counter.visit(ast.parse(source))
    lines = [n.lineno for n in ast.walk(ast.parse(source)) if isinstance(n, ast.Call)
             and getattr(n.func, "id", getattr(n.func, "attr", None)) == "require"]
    return counter.count, sorted(lines)


FLIP = {ast.Eq: ast.NotEq, ast.NotEq: ast.Eq, ast.Lt: ast.LtE, ast.LtE: ast.Lt, ast.Gt: ast.GtE, ast.GtE: ast.Gt,
        ast.Is: ast.IsNot, ast.IsNot: ast.Is, ast.In: ast.NotIn, ast.NotIn: ast.In}


class Operator(ast.NodeTransformer):
    """Inverts the n-th comparison or boolean operator."""

    def __init__(self, target):
        self.target, self.count, self.line = target, 0, None

    def hit(self, node):
        found = self.count == self.target
        self.count += 1
        if found:
            self.line = node.lineno
        return found

    def visit_Compare(self, node):
        self.generic_visit(node)
        if self.hit(node):
            node.ops[0] = FLIP[type(node.ops[0])]()
        return node

    def visit_BoolOp(self, node):
        self.generic_visit(node)
        if self.hit(node):
            node.op = ast.Or() if isinstance(node.op, ast.And) else ast.And()
        return node


def passes(name, source):
    with tempfile.TemporaryDirectory() as folder:
        copy = Path(folder)
        shutil.copytree(ROOT / "scripts", copy / "scripts")
        shutil.copytree(ROOT / ".github", copy / ".github")
        (copy / "scripts" / name).write_text(source)
        try:
            run = subprocess.run([sys.executable, str(copy / "scripts/test_governance_matrix.py")], capture_output=True,
                                 env=dict(os.environ, PYTHONDONTWRITEBYTECODE="1"), timeout=60)
        except subprocess.TimeoutExpired:
            return False
    return run.returncode == 0


def operators():
    """Informative report: surviving operator mutants are listed for the reviewer."""
    jobs = []
    for name in MODULES:
        source = (ROOT / "scripts" / name).read_text()
        counter = Operator(-1)
        counter.visit(ast.parse(source))
        for number in range(counter.count):
            mutation = Operator(number)
            code = ast.unparse(mutation.visit(ast.parse(source)))
            jobs.append((name, mutation.line, code, source.split("\n")[mutation.line - 1].strip()[:100]))
    with ThreadPoolExecutor(os.cpu_count() or 2) as pool:
        alive = list(pool.map(lambda job: passes(job[0], job[2]), jobs))
    survivors = [{"module": j[0], "line": j[1], "source": j[3]} for j, live in zip(jobs, alive) if live]
    print(json.dumps({"operators": len(jobs), "detected": len(jobs) - len(survivors), "survivors": survivors}, indent=1))


def main():
    clean = subprocess.run([sys.executable, str(ROOT / "scripts/test_governance_matrix.py")], capture_output=True,
                           env=dict(os.environ, PYTHONDONTWRITEBYTECODE="1"))
    if clean.returncode:
        print("The unmodified matrix fails; mutation results would be meaningless")
        return 2
    results = []
    for name in MODULES:
        source = (ROOT / "scripts" / name).read_text()
        total, _ = controls(source)
        for number in range(total):
            tree = ast.parse(source)
            mutated = ast.unparse(Disable(number).visit(tree))
            changed = next(a for a, b in zip(ast.walk(ast.parse(source)), ast.walk(ast.parse(mutated)))
                           if isinstance(a, ast.Call) and getattr(a.func, "id", getattr(a.func, "attr", None)) == "require"
                           and ast.dump(a) != ast.dump(b))
            with tempfile.TemporaryDirectory() as folder:
                copy = Path(folder)
                shutil.copytree(ROOT / "scripts", copy / "scripts")
                shutil.copytree(ROOT / ".github", copy / ".github")
                (copy / "scripts" / name).write_text(mutated)
                run = subprocess.run([sys.executable, str(copy / "scripts/test_governance_matrix.py")],
                                     capture_output=True, env=dict(os.environ, PYTHONDONTWRITEBYTECODE="1"))
            results.append({"module": name, "control": ast.unparse(changed.args[1])[:90],
                            "detected": run.returncode != 0})
    survivors = [r for r in results if not r["detected"]]
    print(json.dumps({"controls": len(results), "detected": len(results) - len(survivors),
                      "survivors": survivors}, indent=2))
    return 1 if survivors else 0


if __name__ == "__main__":
    sys.exit(operators() if sys.argv[1:] == ["operators"] else main())

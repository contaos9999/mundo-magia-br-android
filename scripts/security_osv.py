#!/usr/bin/env python3
"""Query public Maven coordinates only, no credentials or source code. Fail closed on incomplete responses."""
import json, pathlib, re, sys, urllib.request
def query_batch(queries, sender):
    result = [[] for _ in queries]
    pending = list(enumerate(queries))
    for _ in range(20):
        if not pending:
            return result
        response = sender([q for _, q in pending])
        rows = response.get("results")
        if not isinstance(rows, list) or len(rows) != len(pending):
            raise ValueError("Incomplete OSV response")
        next_pending = []
        for (index, q), row in zip(pending, rows):
            if not isinstance(row, dict) or set(row) - {"vulns", "next_page_token"}:
                raise ValueError("Unexpected OSV result")
            vulns = row.get("vulns", [])
            if not isinstance(vulns, list):
                raise ValueError("Invalid vulnerability list")
            for v in vulns:
                if not isinstance(v.get("id"), str) or not v["id"]:
                    raise ValueError("Missing vulnerability identifier")
                result[index].append(v["id"])
            token = row.get("next_page_token")
            if token:
                if not isinstance(token, str) or token == q.get("page_token"):
                    raise ValueError("Invalid OSV continuation")
                next_pending.append((index, {**q, "page_token": token}))
        pending = next_pending
    raise ValueError("OSV pagination limit exceeded")

def send(queries):
    payload = json.dumps({"queries": queries}).encode()
    request = urllib.request.Request("https://api.osv.dev/v1/querybatch", data=payload, headers={"Content-Type":"application/json"})
    with urllib.request.urlopen(request, timeout=90) as reply:
        if reply.status != 200:
            raise ValueError("OSV request failed")
        return json.loads(reply.read(8_000_001))

def scan(inventory, sender=send):
    rows = inventory["packages"]
    if inventory["schema"] != 1 or not rows:
        raise ValueError("Missing dependency inventory")
    seen = set()
    for row in rows:
        name, version = row["name"], row["version"]
        if not re.fullmatch(r"[A-Za-z0-9_.-]+:[A-Za-z0-9_.-]+", name) or not re.fullmatch(r"[A-Za-z0-9_.+\-]+", version):
            raise ValueError("Unsupported coordinate")
        if (name,version) in seen:
            raise ValueError("Duplicate dependency")
        seen.add((name,version))
    findings = []
    for start in range(0,len(rows),100):
        chunk = rows[start:start+100]
        queries = [{"package":{"name":r["name"],"ecosystem":"Maven"},"version":r["version"]} for r in chunk]
        for row, ids in zip(chunk,query_batch(queries,sender)):
            if ids:
                findings.append({**row,"vulnerabilityIds":sorted(set(ids))})
    return {"schema":1,"scannedPackages":len(rows),"findings":findings,"source":"OSV /v1/querybatch"}

def main():
    inventory = json.loads(pathlib.Path(sys.argv[1]).read_text())
    report = scan(inventory)
    pathlib.Path(sys.argv[2]).write_text(json.dumps(report,indent=2)+"\n")
    print("OSV packages:",report["scannedPackages"],"affected:",len(report["findings"]))
    return 1 if report["findings"] else 0
if __name__ == "__main__":
    sys.exit(main())

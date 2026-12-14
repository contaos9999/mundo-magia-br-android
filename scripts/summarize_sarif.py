#!/usr/bin/env python3
import json,pathlib,sys
source=pathlib.Path(sys.argv[1])
rows=[]
files=list(source.glob("*.sarif"))
if not files:
    raise SystemExit("Missing SARIF")
for file in files:
    data=json.loads(file.read_text())
    if not data.get("runs"):
        raise SystemExit("Invalid SARIF")
    for run in data["runs"]:
        for finding in run.get("results",[]):
            locations=[]
            for loc in finding.get("locations",[]):
                p=loc.get("physicalLocation",{})
                locations.append({"path":p.get("artifactLocation",{}).get("uri"),"line":p.get("region",{}).get("startLine")})
            rows.append({"rule":finding.get("ruleId"),"level":finding.get("level"),"locations":locations})
report={"schema":1,"sarifFiles":len(files),"findings":rows}
pathlib.Path(sys.argv[2]).write_text(json.dumps(report,indent=2)+"\n")
print("SARIF findings:",len(rows))
for row in rows:
    print(json.dumps(row,separators=(",",":")))

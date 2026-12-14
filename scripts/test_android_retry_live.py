"""Live, read-only validation against the actual selectively retried Android run."""
import json
from pathlib import Path
from ci_incremental import api, checkout_proof, android_retry_artifacts, artifacts_valid, same_material

run=api("/actions/runs/48163898437")
assert run["head_sha"]=="e6b1caa490ae964e1c89f0ecd766ddfb37cdacba"
assert run["conclusion"]=="success" and run["run_attempt"]==2
jobs=api("/actions/runs/48163898437/jobs?filter=latest&per_page=100")
assert jobs["total_count"]==len(jobs["jobs"])
rows=api("/actions/runs/48163898437/artifacts?per_page=100")
assert rows["total_count"]==len(rows["artifacts"])
assert not artifacts_valid("android",rows["artifacts"],jobs["jobs"])
proof=checkout_proof(run,jobs["jobs"],"android",24,"83a08453338ea0c3361c1e781ff49d60317b8756")
assert proof
selected=android_retry_artifacts(run,jobs["jobs"],rows["artifacts"],proof)
assert artifacts_valid("android",selected,jobs["jobs"])
ids={a["name"]:a["id"] for a in selected}
assert ids["android-test-results-35"]==16221822077
assert ids["case-evidence-android-35"]==16220578045
assert 16221875323 not in ids.values() and 16220043481 not in ids.values()
assert same_material(run["head_sha"],"HEAD","android")
# Replacing the correct artifact's digest must be rejected, not silently accepted.
tampered=[dict(a,digest="sha256:"+"0"*64) if a["id"]==16221822077 else a for a in rows["artifacts"]]
try:
    android_retry_artifacts(run,jobs["jobs"],tampered,proof)
except ValueError:
    pass
else:
    raise AssertionError("tampered inventory accepted")
result={"run":run["id"],"attempt":run["run_attempt"],"producer_checkout":proof["checkout"],
        "selected":ids,"rejected_failed_attempt":[16221875323,16220043481],
        "same_material":True,"tampering_rejected":True}
Path("android-retry-proof.json").write_text(json.dumps(result,indent=2)+"\n")
print(json.dumps(result))

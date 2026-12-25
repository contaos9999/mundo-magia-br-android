#!/usr/bin/env python3
"""Narrow, independently signed CI-only equivalence; not a material receipt.

The original PR27 schema-2 receipt remains byte-for-byte intact. The new
signature authorizes historical applicability, never rewrites its observations.
This module is also loaded by the administrator-pinned verifier. No private key,
policy enrollment, GitHub App token or private media is available to CI.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys

REPO = "contaos9999/mundo-magia-br-android"
SOURCE_HEAD = "e4b59c3667fa5ea60e3dad81bdc25b1ccf26f4fe"
SOURCE_BASE = "baef8ec2d4d8225eece362680fb2458e3512d307"
SOURCE_TREE = "e6bbd8bd766c9ccad8ca9d12bb4763201b0b07c0"
SOURCE_RECEIPT = "5ce473939ff375ce874dd1cb3838ed66d21c7b20193726d889e08dd825d2f470"
SOURCE_POLICY = "4fd94f0106c0c3f509be99943db080ceed81d5abec872dbfc80b7ca8181cb0ac"
PRODUCER = "58ebd50b5c9c0e774efd22f45efeef73df236a8d4768191a33f892d522b014f0"
SCOPE = "CI_ONLY_HISTORICAL_EQUIVALENCE_V1"
SHA = re.compile(r"^[0-9a-f]{40}$")
# No app, test, Gradle, native, input, media, receipt policy, matrix, dependency,
# or arbitrary script path is exempt. Verification changes here require a new
# independent review AND a new administrator-enrolled verifier commit.
CONTROL_PATHS = frozenset({
    ".github/workflows/android.yml",
    ".github/workflows/ci-incremental-test.yml",
    ".github/workflows/ci-specialized.yml",
    ".github/workflows/matter-native.yml",
    "docs/ci/CI_INCREMENTAL.md",
    "scripts/ci_incremental.py",
    "scripts/ci_selective_evidence.py",
    "scripts/collect_case_evidence.py",
    "scripts/consolidate_case_evidence.py",
    "scripts/fetch_case_evidence.py",
    "scripts/test_ci_incremental.py",
    "scripts/test_ci_selective_evidence.py",
    "scripts/test_ci_scope.py",
    "scripts/private_media_receipt.py",
    "scripts/publish_private_media_check.py",
    "scripts/ci_private_media_equivalence.py",
    "scripts/ci_specialized_reference.py",
    "scripts/test_ci_private_media_equivalence.py",
    "scripts/verify_ai_review.py",
    "scripts/ai_review_gate.py",
    "scripts/mutate_governance.py",
    "scripts/verify_lab_before_signing.py",
    ".github/workflows/ai-review-gate.yml",
    ".github/workflows/governance-tests.yml",
    ".github/mmbr-governance-policy.json",
    "scripts/test_governance_matrix.py",
    "scripts/verdict_ledger.py",
    "scripts/governance_evidence.py",
})

def require(ok, message):
    if not ok:
        raise ValueError(message)

def digest(raw):
    return hashlib.sha256(raw).hexdigest()

def git(*args):
    return subprocess.check_output(["git", *args], stderr=subprocess.PIPE)

def oid(ref):
    return git("rev-parse", ref+"^{tree}").decode("ascii").strip()

def ancestor(first, second):
    return subprocess.run(["git","merge-base","--is-ancestor",first,second],
                          stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL).returncode == 0

def tree_entries(ref):
    entries = {}
    for raw in git("ls-tree","-r","-z",ref).split(b"\0"):
        if not raw:
            continue
        meta, path = raw.split(b"\t",1)
        name = path.decode("utf-8","strict")
        require(name not in entries,"Duplicate Git path")
        entries[name] = meta.decode("ascii")
    return entries

def project_delta(first, second):
    changes = []
    for path in sorted(first.keys() | second.keys()):
        old,new=first.get(path),second.get(path)
        if old==new:
            continue
        require(path in CONTROL_PATHS,"Non-CI input changed: "+path)
        require(new is not None and re.fullmatch(r"100644 blob [0-9a-f]{40}",new)
                and (old is None or re.fullmatch(r"100644 blob [0-9a-f]{40}",old)),
                "Unexpected mode, deletion or file type: "+path)
        changes.append({"path":path,"before":old,"after":new})
    return changes

def validate_delta(head, base, tree):
    require(all(isinstance(x,str) and SHA.fullmatch(x) for x in (head,base,tree)),
            "Invalid candidate identity")
    require(oid(SOURCE_HEAD)==SOURCE_TREE and oid(head)==tree,
            "Source or target tree identity differs")
    require(ancestor(SOURCE_HEAD,base) and ancestor(base,head),
            "Source and protected base must be ancestors of candidate")
    original=tree_entries(SOURCE_HEAD)
    # Check both transitions independently. No intermediate product change
    # may be hidden by comparing only final heads.
    project_delta(original,tree_entries(base))
    changes=project_delta(original,tree_entries(head))
    require(changes,"No CI-only delta to authorize")
    # A CI workflow is not automatically a neutral material input. Preserve
    # the original executable build, emulator and Linux Matter recipes.
    from ci_selective_evidence import api_recipe,native_recipe,API_WORKFLOW,NATIVE_WORKFLOW
    for path,recipe in ((API_WORKFLOW,api_recipe),(NATIVE_WORKFLOW,native_recipe)):
        baseline=recipe(git("show",SOURCE_HEAD+":"+path).decode("utf-8"))
        require(all(recipe(git("show",ref+":"+path).decode("utf-8"))==baseline
                    for ref in (base,head)), "Material workflow recipe changed: "+path)
    return changes

def source_policy_for(target_policy):
    from private_media_receipt import canonical
    from opencaster_receipt_scope import validate_policy
    validate_policy(target_policy)
    original={**target_policy,"head":SOURCE_HEAD,"base":SOURCE_BASE,"tree":SOURCE_TREE}
    require(digest(canonical(original))==SOURCE_POLICY,
            "Original policy or its non-identity scope changed")
    return original

def source_verified(raw,pem,target_policy):
    import private_media_receipt as media
    require(digest(raw)==SOURCE_RECEIPT,"Original signed receipt digest differs")
    require(media.fingerprint(pem)==PRODUCER,"Unenrolled historical producer")
    original=source_policy_for(target_policy)
    receipt=media.verify(raw,pem,SOURCE_HEAD,SOURCE_BASE,SOURCE_TREE,SOURCE_HEAD,original)
    require(receipt["schema"]==2 and receipt["producer"]==PRODUCER,
            "Not the original expanded material receipt")
    return receipt

def review_binding(head,base,tree):
    import verify_ai_review as ai
    return {"scope":"equivalence","repo":REPO,"pr":"none","commit":head,"tree":tree,"base":base,
            "candidate":SOURCE_HEAD,"candidate_tree":SOURCE_TREE,"lock_sha256":SOURCE_POLICY,
            "evidence_sha256":"none","policy_sha256":"none",
            "verifier_sha256":ai.verifier_digest(),"role":"primary"}

def review_identity(head,base,tree,comment_id):
    import verify_ai_review as ai
    require(type(comment_id) is int and comment_id>0,"Independent review comment required")
    return {"id":comment_id,"appId":ai.REVIEWER_APP_ID,
            "bodySha256":digest(ai.header(review_binding(head,base,tree)).encode("ascii"))}

def check_review(head,base,tree,comment_id):
    import verify_ai_review as ai
    record=review_identity(head,base,tree,comment_id)
    get=lambda path: json.loads(subprocess.check_output(["gh","api","--method","GET",path],
                                                        stderr=subprocess.PIPE))
    import verdict_ledger
    history=verdict_ledger.load(get)[0]
    require(any(e["id"]==comment_id and e["action"]=="created" for e in history),
            "Verdict was never recorded in the ledger")
    ai.verify(ai.fetch_comments(REPO,get),comment_id,review_binding(head,base,tree),history=history)
    return record

def authorization(head,base,tree,target_policy,review_id=None):
    from private_media_receipt import canonical
    source_policy_for(target_policy)
    require(all(target_policy[k]==v for k,v in
                (("head",head),("base",base),("tree",tree))),"Wrong target policy identity")
    payload={"schema":1,"repo":REPO,"producer":PRODUCER,"scope":SCOPE,
            "head":head,"base":base,"tree":tree,"checkout":head,
            "sourceHead":SOURCE_HEAD,"sourceBase":SOURCE_BASE,"sourceTree":SOURCE_TREE,
            "sourceReceiptSha256":SOURCE_RECEIPT,"sourcePolicySha256":SOURCE_POLICY,
            "targetPolicySha256":digest(canonical(target_policy)),
            "changedPaths":validate_delta(head,base,tree),
            "new_material_pass":False}
    if review_id is not None:
        payload["review"]=review_identity(head,base,tree,review_id)
    return payload

def verify_historical(raw,pem,head,base,tree,checkout,policy):
    import private_media_receipt as media
    require(policy is not None and checkout==head,"Historical equivalence requires enrolled target policy")
    outer=json.loads(raw)
    require(set(outer)=={"historical","authorization"} and raw==media.canonical(outer)+b"\n",
            "Invalid canonical equivalence envelope")
    source_raw=media.canonical(outer["historical"])+b"\n"
    result=source_verified(source_raw,pem,policy)
    approved=media.verify_envelope(media.canonical(outer["authorization"])+b"\n",pem)
    review_id=approved.get("review",{}).get("id")
    review_identity(head,base,tree,review_id)
    require(approved==authorization(head,base,tree,policy,review_id),
            "Historical authorization differs from exact Git inputs or policy")
    if os.getenv("GITHUB_ACTIONS")=="true" and os.getenv("GITHUB_EVENT_NAME")=="pull_request":
        event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
        require("ci:full" not in {x["name"] for x in event["pull_request"].get("labels",[])},
                "Explicit full campaign requires a fresh material receipt")
    return result

def historical_marker(raw):
    value=json.loads(raw)
    if set(value)!={"historical","authorization"}:
        return None
    # Only call after signature and target verification.
    return {"disposition":SCOPE,"head":SOURCE_HEAD,
            "receiptSha256":SOURCE_RECEIPT,"new_material_pass":False}

def main():
    import private_media_receipt as media
    from opencaster_receipt_scope import parse_policy
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--original-receipt",type=Path,required=True)
    p.add_argument("--original-policy",type=Path,required=True)
    p.add_argument("--public-key",type=Path,required=True)
    p.add_argument("--head",required=True)
    p.add_argument("--base",required=True)
    p.add_argument("--out-dir",type=Path,required=True)
    p.add_argument("--signing-key",type=Path)
    p.add_argument("--approve-head")
    p.add_argument("--review-comment",type=int)
    args=p.parse_args()
    require(os.getenv("GITHUB_ACTIONS")!="true","Independent signing host only")
    old=parse_policy(args.original_policy.read_bytes())
    require(digest(media.canonical(old))==SOURCE_POLICY,"Use the original enrolled policy")
    target={**old,"head":args.head,"base":args.base,"tree":oid(args.head)}
    pem=args.public_key.read_bytes()
    raw=args.original_receipt.read_bytes()
    source_verified(raw,pem,target)
    if args.signing_key:
        require(args.approve_head==args.head,"Explicit reviewed HEAD required for signing")
        check_review(args.head,args.base,target["tree"],args.review_comment)
    elif args.review_comment is not None:
        check_review(args.head,args.base,target["tree"],args.review_comment)
    payload=authorization(args.head,args.base,target["tree"],target,args.review_comment)
    # No overwrites, no network mutation. Never export the key.
    args.out_dir.mkdir(mode=0o700,parents=False,exist_ok=False)
    (args.out_dir/"proposed-policy.json").write_bytes(media.canonical(target)+b"\n")
    (args.out_dir/"unsigned-equivalence.json").write_bytes(media.canonical(payload)+b"\n")
    if args.signing_key:
        key=args.signing_key
        require(key.is_file() and not key.is_symlink() and key.stat().st_mode & 0o077==0,
                "Protected owner-only signing key required")
        require(media.fingerprint(media.pub_from_private(key))==PRODUCER,"Wrong signing identity")
        signed=media.sign(payload,key)
        outer=media.canonical({"historical":json.loads(raw),"authorization":json.loads(signed)})+b"\n"
        media.verify(outer,pem,args.head,args.base,target["tree"],args.head,target)
        (args.out_dir/"signed-equivalence.json").write_bytes(outer)
        print("SIGNED_HISTORICAL_EQUIVALENCE_VERIFIED",digest(outer))
    else:
        print("UNSIGNED_PROPOSAL_ONLY")
    print("TARGET_POLICY_SHA256",digest(media.canonical(target)))
    print("NO_NEW_MATERIAL_PASS; NO_REMOTE_MUTATION; NO_WORKFLOW")

if __name__=="__main__":
    main()

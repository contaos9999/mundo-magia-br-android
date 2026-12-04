#!/usr/bin/env python3
"""Review PAI serials against actual authenticated direct PAA CRLs.
Not a DAC attestation verifier, not an operational trust approval.
"""
import datetime as dt
import hashlib
import json
from collections import Counter
from pathlib import Path
import sys

from cryptography import x509
from cryptography.hazmat.primitives import serialization
from audit_matter_revocation_signers import audit_point, decode_certificate, skid, akid, verify, verify_root
from matter_crl_validation import validate_direct_crl

def status(cert,root,required_points,verified_points,now):
    verify(cert,root,now)
    if not cert.extensions.get_extension_for_class(x509.BasicConstraints).value.ca:
        raise ValueError("expected PAI CA certificate")
    return serial_status(cert,required_points,verified_points)

def serial_status(cert,required_points,verified_points):
    # A revoked serial from any authenticated, relevant CRL is decisive for this review.
    serial=f"{cert.serial_number:X}"
    if any(serial in proof["revoked_serial_numbers"] for index,proof in verified_points.items() if index in required_points):
        return "REVOKED_IN_REVIEWED_CRL"
    # Every distinct DCL record needs its own proof, even when URLs coincide.
    if not required_points or not required_points.keys() <= verified_points.keys():
        return "INCONCLUSIVE_MISSING_CRL"
    by_url={}
    for index,url in required_points.items():
        digest=verified_points[index]["sha256"]
        if url in by_url and by_url[url]!=digest:
            return "INCONCLUSIVE_DISTRIBUTION_SCOPE"
        by_url[url]=digest
    required_urls=set(by_url)
    try:
        points=cert.extensions.get_extension_for_class(x509.CRLDistributionPoints).value
    except x509.ExtensionNotFound:
        points=[]
    for dp in points:
        if dp.relative_name is not None or dp.reasons is not None or dp.crl_issuer is not None or not dp.full_name:
            return "INCONCLUSIVE_DISTRIBUTION_SCOPE"
        if any(not isinstance(n,x509.UniformResourceIdentifier) or n.value not in required_urls for n in dp.full_name):
            return "INCONCLUSIVE_DISTRIBUTION_SCOPE"
    return "NOT_LISTED_IN_REVIEWED_DIRECT_CRLS"

def load_snapshot(paa_dir,points_dir,crl_dir,now):
    manifest=json.loads((paa_dir/"snapshot.json").read_text())
    point_meta=json.loads((points_dir/"review.json").read_text())
    raw=(points_dir/"revocation-points.json").read_bytes()
    batch=json.loads((crl_dir/"pilot.json").read_text())
    if hashlib.sha256(raw).hexdigest()!=point_meta["sha256"] or batch["source_points_sha256"]!=point_meta["sha256"]:
        raise ValueError("snapshot mismatch")
    for m in (manifest,point_meta,batch):
        if not dt.timedelta(0)<=now-dt.datetime.fromisoformat(m["observed_at"])<=dt.timedelta(hours=24):
            raise ValueError("stale snapshot")
    if manifest["source"]!="https://on.dcl.csa-iot.org" or point_meta["source"]!=manifest["source"]:
        raise ValueError("unexpected source")
    roots={}
    for row in manifest["roots"]:
        if row["file"]!="paa/"+row["skid"]+".der":
            raise ValueError("invalid root path")
        data=(paa_dir/row["file"]).read_bytes()
        if hashlib.sha256(data).hexdigest()!=row["sha256"]:
            raise ValueError("root digest mismatch")
        c=x509.load_der_x509_certificate(data)
        verify_root(c,now)
        if skid(c).hex()!=row["skid"] or skid(c) in roots:
            raise ValueError("root identity mismatch")
        roots[skid(c)]=c
    rows=json.loads(raw)
    if len(rows)!=point_meta["points"] or len(rows)!=batch["points_total"]:
        raise ValueError("point inventory mismatch")
    attempted={x["index"]:x for x in batch["points"]}
    if len(attempted)!=len(batch["points"]) or any(not 0<=i<len(rows) for i in attempted):
        raise ValueError("invalid review point indices")
    return roots,rows,attempted,point_meta["sha256"]

def direct_evidence(issuer_cert,is_paa,rows,attempted,roots,crl_dir,now):
    """Revalidate all direct records for one exact issuer and certificate role."""
    issuer=skid(issuer_cert)
    required={}
    verified={}
    for i,p in enumerate(rows):
        if p["isPAA"]!=is_paa or bytes.fromhex(p["issuerSubjectKeyID"].replace(":",""))!=issuer:
            continue
        required[i]=p["dataURL"]
        item=attempted.get(i,{})
        if item.get("state")!="DIRECT_CRL_VERIFIED_FOR_REVIEW":
            continue
        try:
            binding=audit_point(p,roots,now)
            if binding["delegated"] or binding["authority_skid"]!=issuer.hex():
                raise ValueError("not direct issuer")
            if item["file"]!=f"{i}.crl" or item["url_sha256"]!=hashlib.sha256(p["dataURL"].encode()).hexdigest():
                raise ValueError("CRL record mismatch")
            cert=decode_certificate(p["crlSignerCertificate"])
            if cert.public_bytes(serialization.Encoding.DER)!=issuer_cert.public_bytes(serialization.Encoding.DER):
                raise ValueError("CRL signer differs from expected issuer")
            if p["dataDigest"] or str(p["dataFileSize"])!="0" or p["dataDigestType"]!=0:
                raise ValueError("unsupported point digest metadata")
            data=(crl_dir/item["file"]).read_bytes()
            if hashlib.sha256(data).hexdigest()!=item["sha256"]:
                raise ValueError("CRL digest mismatch")
            proof=validate_direct_crl(data,cert,now,p["dataURL"],target_scope="PAI" if is_paa else "DAC")
            if len([r for r in rows if r["issuerSubjectKeyID"].replace(":","").upper()==issuer.hex().upper()])>1:
                idp=x509.load_der_x509_crl(data).extensions.get_extension_for_class(x509.IssuingDistributionPoint).value
                if list(idp.full_name or [])!=[x509.UniformResourceIdentifier(p["dataURL"])]:
                    raise ValueError("partition mismatch")
            verified[i]=proof
        except Exception:
            # Missing, expired, altered or unsupported evidence never counts as clean.
            continue
    return required,verified

def review(paa_dir,points_dir,crl_dir,out,now=None):
    now=now or dt.datetime.now(dt.timezone.utc)
    roots,rows,attempted,source_digest=load_snapshot(paa_dir,points_dir,crl_dir,now)
    evidence={issuer:direct_evidence(root,True,rows,attempted,roots,crl_dir,now)
              for issuer,root in roots.items()}
    results=[]
    seen=set()
    for i,p in enumerate(rows):
        if p["isPAA"]:
            continue
        try:
            binding=audit_point(p,roots,now)
            cert=decode_certificate(p["crlSignerDelegator"] or p["crlSignerCertificate"])
            root=roots[akid(cert)]
            cert_hash=hashlib.sha256(cert.public_bytes(serialization.Encoding.DER)).hexdigest()
            if cert_hash in seen:
                continue
            seen.add(cert_hash)
            issuer=skid(root)
            required,verified=evidence.get(issuer,({},{}))
            decision=status(cert,root,required,verified,now)
            results.append({"source_index":i,"certificate_sha256":cert_hash,"pai_skid":skid(cert).hex(),
                            "paa_skid":issuer.hex(),"status":decision})
        except Exception:
            results.append({"source_index":i,"status":"INCONCLUSIVE_ISSUER_OR_CERTIFICATE"})
    counts=dict(Counter(r["status"] for r in results))
    out.write_text(json.dumps({"observed_at":now.isoformat(),"source_points_sha256":source_digest,
                               "counts":counts,"results":results,"dac_attestation_verified":False,
                               "commissioning_authorized":False},indent=2)+"\n")
    print("PAI serial review:",counts,"NOT a commissioning approval.")

if __name__=="__main__":
    review(*(Path(x) for x in sys.argv[1:]))

#!/usr/bin/env python3
"""Audit CRL signer chains from a DCL review snapshot; never authorize commissioning."""
import base64
import re
import datetime as dt
import hashlib
import json
from pathlib import Path
import sys
from collections import Counter

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from matter_crl_validation import utc

VID=x509.ObjectIdentifier("1.3.6.1.4.1.37244.2.1")
PID=x509.ObjectIdentifier("1.3.6.1.4.1.37244.2.2")

def decode_certificate(pem):
    # Only a single certificate block; tolerate ASCII whitespace in base64, never
    # rewrite certificate DER or accept trailing objects/non-base64 characters.
    if not isinstance(pem,str) or len(pem)>8192:
        raise ValueError("invalid certificate envelope")
    match=re.fullmatch(r"[ \t\r\n]*-----BEGIN CERTIFICATE-----[ \t\r\n]+([A-Za-z0-9+/= \t\r\n]+)-----END CERTIFICATE-----[ \t\r\n]*",pem)
    if match is None:
        raise ValueError("invalid certificate envelope")
    der=base64.b64decode(re.sub(r"[ \t\r\n]","",match.group(1)),validate=True)
    cert=x509.load_der_x509_certificate(der)
    if cert.public_bytes(serialization.Encoding.DER)!=der:
        raise ValueError("noncanonical certificate DER")
    return cert

def skid(c):
    return c.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest

def akid(c):
    return c.extensions.get_extension_for_class(x509.AuthorityKeyIdentifier).value.key_identifier

def check_cert(c, now):
    if not utc(c,"not_valid_before") <= now <= utc(c,"not_valid_after"):
        raise ValueError("certificate outside validity")
    key=c.public_key()
    if not isinstance(key,ec.EllipticCurvePublicKey) or not isinstance(key.curve,ec.SECP256R1) or not isinstance(c.signature_hash_algorithm,hashes.SHA256):
        raise ValueError("unsupported certificate algorithm")

def verify(c, issuer, now):
    check_cert(c,now)
    check_cert(issuer,now)
    if c.issuer!=issuer.subject or akid(c)!=skid(issuer):
        raise ValueError("issuer or AKID mismatch")
    if not issuer.extensions.get_extension_for_class(x509.BasicConstraints).value.ca or not issuer.extensions.get_extension_for_class(x509.KeyUsage).value.key_cert_sign:
        raise ValueError("issuer cannot sign certificates")
    issuer.public_key().verify(c.signature,c.tbs_certificate_bytes,ec.ECDSA(c.signature_hash_algorithm))

def verify_root(root,now):
    # RFC 5280 permits omission of AKID in a self-signed trust anchor.
    # Its exact DER must still match the approved, hashed snapshot.
    check_cert(root,now)
    if root.issuer!=root.subject:
        raise ValueError("root is not self-issued")
    if not root.extensions.get_extension_for_class(x509.BasicConstraints).value.ca or not root.extensions.get_extension_for_class(x509.KeyUsage).value.key_cert_sign:
        raise ValueError("root cannot sign certificates")
    try:
        authority=akid(root)
    except x509.ExtensionNotFound:
        authority=skid(root)
    if authority!=skid(root):
        raise ValueError("root AKID mismatch")
    root.public_key().verify(root.signature,root.tbs_certificate_bytes,ec.ECDSA(root.signature_hash_algorithm))

def identifier(c, oid, marker):
    values=c.subject.get_attributes_for_oid(oid)
    if len(values)>1:
        raise ValueError("ambiguous VID/PID")
    if values:
        return int(values[0].value,16)
    # Matter legacy common-name fallback, exactly four hexadecimal digits.
    import re
    found=[]
    for cn in c.subject.get_attributes_for_oid(x509.NameOID.COMMON_NAME):
        found.extend(re.findall(r"(?:^|[^A-Za-z0-9])"+marker+r"([0-9A-Fa-f]{4})(?![0-9A-Fa-f])",cn.value))
    if len(found)>1:
        raise ValueError("ambiguous legacy VID/PID")
    return int(found[0],16) if found else None

def audit_point(point,roots,now):
    if point["revocationType"]!=1:
        raise ValueError("unsupported point type")
    signer=decode_certificate(point["crlSignerCertificate"])
    check_cert(signer,now)
    if not signer.extensions.get_extension_for_class(x509.KeyUsage).value.crl_sign:
        raise ValueError("signer lacks cRLSign")
    delegator=None
    if point["crlSignerDelegator"]:
        delegator=decode_certificate(point["crlSignerDelegator"])
        verify(signer,delegator,now)
    top=delegator or signer
    # A self-signed signer must match the approved root DER, not merely its name.
    if top.issuer==top.subject:
        root=roots.get(skid(top))
        if root is None or top.public_bytes(serialization.Encoding.DER)!=root.public_bytes(serialization.Encoding.DER):
            raise ValueError("unapproved self-signed root")
        verify_root(root,now)
    else:
        root=roots.get(akid(top))
        if root is None:
            raise ValueError("issuer absent from approved PAA snapshot")
        verify(top,root,now)
    authority=root if point["isPAA"] else top
    if skid(authority).hex().upper()!=point["issuerSubjectKeyID"].replace(":","").upper():
        raise ValueError("point issuer SKID mismatch")
    if not authority.extensions.get_extension_for_class(x509.BasicConstraints).value.ca:
        raise ValueError("point authority not CA")
    vid=identifier(authority,VID,"Mvid:")
    pid=identifier(authority,PID,"Mpid:")
    if vid is None and not point["isPAA"]:
        raise ValueError("missing PAI VID")
    if vid is not None and vid!=point["vid"]:
        raise ValueError("point VID mismatch")
    if point["pid"] and pid!=point["pid"]:
        raise ValueError("point PID mismatch")
    return {"signer_skid":skid(signer).hex(),"authority_skid":skid(authority).hex(),
            "paa_skid":skid(root).hex(),"delegated":skid(signer)!=skid(authority)}

def audit(paa_dir,points_dir,out,now=None):
    now=now or dt.datetime.now(dt.timezone.utc)
    manifest=json.loads((paa_dir/"snapshot.json").read_text())
    pm=json.loads((points_dir/"review.json").read_text())
    for m in (manifest,pm):
        observed=dt.datetime.fromisoformat(m["observed_at"])
        if m["source"]!="https://on.dcl.csa-iot.org" or not dt.timedelta(0)<=now-observed<=dt.timedelta(hours=24):
            raise ValueError("unexpected or stale review snapshot")
    roots={}
    for row in manifest["roots"]:
        expected="paa/"+row["skid"]+".der"
        if row["file"]!=expected:
            raise ValueError("invalid root path")
        raw=(paa_dir/expected).read_bytes()
        if hashlib.sha256(raw).hexdigest()!=row["sha256"]:
            raise ValueError("root hash mismatch")
        cert=x509.load_der_x509_certificate(raw)
        if skid(cert).hex()!=row["skid"] or skid(cert) in roots:
            raise ValueError("root identity mismatch")
        verify_root(cert,now)
        roots[skid(cert)]=cert
    raw=(points_dir/"revocation-points.json").read_bytes()
    if hashlib.sha256(raw).hexdigest()!=pm["sha256"]:
        raise ValueError("points hash mismatch")
    rows=json.loads(raw)
    if len(rows)!=pm["points"]:
        raise ValueError("point count mismatch")
    results=[]
    for i,p in enumerate(rows):
        entry={"index":i,"issuer_skid":p.get("issuerSubjectKeyID"),"url_sha256":hashlib.sha256(p["dataURL"].encode()).hexdigest()}
        try:
            entry.update(audit_point(p,roots,now))
            entry["state"]="SIGNER_CHAIN_VERIFIED"
        except Exception as e:
            entry["state"]="UNRESOLVED"
            # Only fixed validation errors or exception type; never log URLs or PEM.
            entry["reason"]=str(e) if type(e) is ValueError and str(e) in {
                "certificate outside validity","unsupported certificate algorithm","issuer or AKID mismatch",
                "issuer cannot sign certificates","ambiguous VID/PID","ambiguous legacy VID/PID",
                "unsupported point type","signer lacks cRLSign","unapproved self-signed root",
                "issuer absent from approved PAA snapshot","point issuer SKID mismatch","point authority not CA",
                "missing PAI VID","point VID mismatch","point PID mismatch","invalid certificate envelope","noncanonical certificate DER"} else type(e).__name__
        results.append(entry)
    counts=dict(Counter(x["state"] for x in results))
    out.write_text(json.dumps({"observed_at":now.isoformat(),"points_sha256":pm["sha256"],
        "counts":counts,"points":results,"crls_verified":0,"commissioning_authorized":False},indent=2)+"\n")
    print("DCL signer chain audit:",counts,"CRLs not yet verified.")

if __name__=="__main__":
    audit(*(Path(x) for x in sys.argv[1:]))

#!/usr/bin/env python3
"""Collect signed CD keys from the production DCL under the pinned upstream CSA root."""
import base64
import datetime as dt
import hashlib
import json
from pathlib import Path
import sys
import urllib.parse

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from fetch_matter_paa_snapshot import get, identity, CD_SUBJECT, CD_SKID, ORIGIN
from matter_crl_validation import utc

REFERENCE = Path(__file__).resolve().parents[1] / "integrations/matter/android/cd-reference.json"
REV = "3bcdd56ba54fb88b2afb4bfef575014671df7aa7"

def load_root(now):
    ref = json.loads(REFERENCE.read_text())
    if ref["upstream"] != REV:
        raise ValueError("Unexpected reference revision")
    der = base64.b64decode(ref["root_der_b64"], validate=True)
    root = x509.load_der_x509_certificate(der)
    expected_subject, expected_skid = identity({"subject": CD_SUBJECT, "subjectKeyId": CD_SKID})
    if (root.subject.public_bytes() != expected_subject or root.issuer != root.subject or
            root.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest != expected_skid or
            not root.extensions.get_extension_for_class(x509.BasicConstraints).value.ca or
            not root.extensions.get_extension_for_class(x509.KeyUsage).value.key_cert_sign):
        raise ValueError("Unexpected CSA root identity")
    verify_signature(root, root, now)
    return root

def verify_signature(cert, issuer, now):
    if not utc(cert, "not_valid_before") <= now <= utc(cert, "not_valid_after"):
        raise ValueError("CD certificate outside validity")
    key = issuer.public_key()
    subject_key = cert.public_key()
    if (not isinstance(key, ec.EllipticCurvePublicKey) or not isinstance(key.curve, ec.SECP256R1)
            or not isinstance(subject_key, ec.EllipticCurvePublicKey) or not isinstance(subject_key.curve, ec.SECP256R1)
            or not isinstance(cert.signature_hash_algorithm, hashes.SHA256)):
        raise ValueError("Unexpected CD signature algorithm")
    key.verify(cert.signature, cert.tbs_certificate_bytes, ec.ECDSA(cert.signature_hash_algorithm))

def signer_der(row, cert, root, now):
    subject, skid = identity(row)
    if cert.subject.public_bytes() != subject or cert.issuer != root.subject or cert.subject == root.subject:
        raise ValueError("CD signer identity mismatch")
    if cert.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest != skid:
        raise ValueError("CD signer SKID mismatch")
    root_skid = root.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest
    if cert.extensions.get_extension_for_class(x509.AuthorityKeyIdentifier).value.key_identifier != root_skid:
        raise ValueError("CD signer AKID mismatch")
    if not cert.extensions.get_extension_for_class(x509.KeyUsage).value.digital_signature:
        raise ValueError("CD signer cannot sign")
    verify_signature(cert, root, now)
    return cert.public_bytes(serialization.Encoding.DER)

def collect(out, fetch=get, now=None):
    now = now or dt.datetime.now(dt.timezone.utc)
    if out.exists():
        raise ValueError("Output must be new")
    root = load_root(now)
    path = "/dcl/pki/child-certificates/" + urllib.parse.quote(CD_SUBJECT, safe="") + "/" + CD_SKID
    rows, seen = [], set()
    for _ in range(100):
        response = fetch(path)
        page = response["childCertificates"]["certIds"]
        if not isinstance(page,list) or len(rows)+len(page)>1024:
            raise ValueError("Invalid CD signer list")
        rows.extend(page)
        cursor = (response.get("pagination") or response["childCertificates"].get("pagination") or {}).get("next_key")
        if not cursor:
            break
        if not isinstance(cursor,str) or len(cursor)>2048 or cursor in seen:
            raise ValueError("Invalid cursor")
        seen.add(cursor)
        path = path.split("?",1)[0] + "?" + urllib.parse.urlencode({"pagination.key":cursor})
    else:
        raise ValueError("Incomplete CD signer list")
    keys, excluded, seen = {}, [], set()
    for row in rows:
        subject, skid = identity(row)
        if (subject,skid) in seen:
            raise ValueError("Duplicate CD identity")
        seen.add((subject,skid))
        cert_path = "/dcl/pki/certificates/" + urllib.parse.quote(row["subject"],safe="") + "/" + urllib.parse.quote(row["subjectKeyId"],safe=":")
        certs = fetch(cert_path)["approvedCertificates"]["certs"]
        if not isinstance(certs,list) or not certs:
            raise ValueError("Approved CD signer missing")
        candidates = set()
        for entry in certs:
            pem = entry["pemCert"]
            if not isinstance(pem,str) or len(pem)>8192 or pem.count("-----BEGIN CERTIFICATE-----")!=1 or pem.count("-----END CERTIFICATE-----")!=1:
                raise ValueError("Invalid CD signer PEM")
            cert = x509.load_pem_x509_certificate(pem.encode("ascii"))
            try:
                candidates.add(signer_der(row,cert,root,now))
            except ValueError as exc:
                if str(exc) != "CD certificate outside validity":
                    raise
                excluded.append({"skid":skid.hex(),"reason":"outside-validity"})
        if not candidates:
            continue
        if len(candidates)!=1 or skid.hex() in keys:
            raise ValueError("Ambiguous CD signer")
        keys[skid.hex()] = candidates.pop()
    if not keys:
        raise ValueError("No currently valid CD signer")
    out.mkdir(parents=True)
    root_der = root.public_bytes(serialization.Encoding.DER)
    (out/"csa-cd-root.der").write_bytes(root_der)
    records = []
    for skid, der in sorted(keys.items()):
        name = skid + ".der"
        (out/name).write_bytes(der)
        records.append({"skid":skid,"file":name,"sha256":hashlib.sha256(der).hexdigest()})
    manifest = {"source":ORIGIN,"observed_at":now.isoformat(),"upstream":REV,
                "root_sha256":hashlib.sha256(root_der).hexdigest(),"signers":records,"excluded":excluded,
                "signature_chain_verified":True,"revocation_checked":False,"commissioning_authorized":False}
    (out/"cd-review.json").write_text(json.dumps(manifest,indent=2,sort_keys=True)+"\n")
    print(f"Validated {len(records)} CD signer signatures under the pinned CSA root; not a commissioning approval.")

if __name__ == "__main__":
    collect(Path(sys.argv[1]))

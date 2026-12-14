#!/usr/bin/env python3
"""Collect a reviewable production DCL PAA snapshot; never enable commissioning."""
import base64
import datetime as dt
import hashlib
import json
from pathlib import Path
import re
import ssl
import sys
import urllib.parse
import urllib.request

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec

ORIGIN = "https://on.dcl.csa-iot.org"
CD_SUBJECT = "MFIxDDAKBgNVBAoMA0NTQTEsMCoGA1UEAwwjTWF0dGVyIENlcnRpZmljYXRpb24gYW5kIFRlc3RpbmcgQ0ExFDASBgorBgEEAYKifAIBDARDNUEw"
CD_SKID = "97:E4:69:D0:C5:04:14:C2:6F:C7:01:F7:7E:94:77:39:09:8D:F6:A5"
MAX_RESPONSE = 4 * 1024 * 1024

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        raise ValueError("DCL redirect refused")

def get(path):
    if not path.startswith("/dcl/pki/") or "://" in path:
        raise ValueError("Unexpected DCL path")
    opener = urllib.request.build_opener(NoRedirect(), urllib.request.HTTPSHandler(context=ssl.create_default_context()))
    req = urllib.request.Request(ORIGIN + path, headers={"Accept": "application/json", "User-Agent": "MundoMagia-PAA-review/1"})
    with opener.open(req, timeout=30) as response:
        raw = response.read(MAX_RESPONSE + 1)
        if response.status != 200 or len(raw) > MAX_RESPONSE:
            raise ValueError("Invalid DCL response")
    obj = json.loads(raw)
    if not isinstance(obj, dict):
        raise ValueError("Unexpected DCL JSON")
    return obj

def identity(row):
    subject, skid = row["subject"], row["subjectKeyId"]
    if not isinstance(subject, str) or len(subject) > 4096 or not re.fullmatch(r"(?:[0-9A-Fa-f]{2}:){19}[0-9A-Fa-f]{2}", skid):
        raise ValueError("Invalid DCL identity")
    return base64.b64decode(subject, validate=True), bytes.fromhex(skid.replace(":", ""))

def root_der(row, pem, now):
    subject, skid = identity(row)
    if not isinstance(pem, str) or len(pem) > 8192 or pem.count("-----BEGIN CERTIFICATE-----") != 1 or pem.count("-----END CERTIFICATE-----") != 1:
        raise ValueError("Expected one PEM certificate")
    cert = x509.load_pem_x509_certificate(pem.encode("ascii"))
    if cert.subject.public_bytes() != subject or cert.issuer != cert.subject:
        raise ValueError("DCL subject mismatch or not self-issued")
    if cert.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest != skid:
        raise ValueError("DCL SKID mismatch")
    if not cert.extensions.get_extension_for_class(x509.BasicConstraints).value.ca or not cert.extensions.get_extension_for_class(x509.KeyUsage).value.key_cert_sign:
        raise ValueError("Not a signing CA")
    key = cert.public_key()
    if not isinstance(key, ec.EllipticCurvePublicKey) or not isinstance(key.curve, ec.SECP256R1) or not isinstance(cert.signature_hash_algorithm, hashes.SHA256):
        raise ValueError("Unexpected Matter PAA algorithm")
    key.verify(cert.signature, cert.tbs_certificate_bytes, ec.ECDSA(cert.signature_hash_algorithm))
    # Ubuntu 24.04 may provide cryptography before the timezone-aware properties.
    before = getattr(cert, "not_valid_before_utc", None)
    after = getattr(cert, "not_valid_after_utc", None)
    if before is None:
        before = cert.not_valid_before.replace(tzinfo=dt.timezone.utc)
    if after is None:
        after = cert.not_valid_after.replace(tzinfo=dt.timezone.utc)
    if not before <= now <= after:
        raise ValueError("PAA outside validity interval")
    return cert.public_bytes(serialization.Encoding.DER)

def snapshot(out, fetch=get, now=None):
    now = now or dt.datetime.now(dt.timezone.utc)
    if out.exists():
        raise ValueError("Snapshot output must be new")
    query = "/dcl/pki/root-certificates"
    rows = []
    cursors = set()
    for _ in range(100):
        response = fetch(query)
        approved = response["approvedRootCertificates"]
        page = approved["certs"]
        if not isinstance(page, list) or len(rows) + len(page) > 4096:
            raise ValueError("Invalid root list")
        rows.extend(page)
        pagination = response.get("pagination") or approved.get("pagination") or {}
        cursor = pagination.get("next_key")
        if not cursor:
            break
        if not isinstance(cursor, str) or len(cursor) > 2048 or cursor in cursors:
            raise ValueError("Invalid pagination")
        cursors.add(cursor)
        query = "/dcl/pki/root-certificates?" + urllib.parse.urlencode({"pagination.key": cursor})
    else:
        raise ValueError("Incomplete root list")
    seen = set()
    verified = {}
    excluded = []
    for row in rows:
        subject, skid = identity(row)
        if row["subject"] == CD_SUBJECT and row["subjectKeyId"].upper() == CD_SKID:
            continue
        if (subject, skid) in seen:
            raise ValueError("Duplicate root identity")
        seen.add((subject, skid))
        path = "/dcl/pki/certificates/" + urllib.parse.quote(row["subject"], safe="") + "/" + urllib.parse.quote(row["subjectKeyId"], safe=":")
        approved = fetch(path)["approvedCertificates"]["certs"]
        if not isinstance(approved, list) or not approved:
            raise ValueError("Approved certificate missing")
        valid = []
        for entry in approved:
            try:
                der = root_der(row, entry["pemCert"], now)
            except (ValueError, x509.ExtensionNotFound) as exc:
                if str(exc) == "PAA outside validity interval":
                    excluded.append({"skid": skid.hex(), "reason": "outside-validity"})
                    continue
                raise
            valid.append(der)
        distinct = set(valid)
        if not distinct:
            continue
        if len(distinct) != 1:
            raise ValueError("Ambiguous valid PAA certificate")
        der = distinct.pop()
        if skid.hex() in verified and verified[skid.hex()] != der:
            raise ValueError("Ambiguous SKID")
        verified[skid.hex()] = der
    if not verified:
        raise ValueError("No valid production PAA")
    out.mkdir(parents=True)
    (out / "paa").mkdir()
    entries = []
    for skid, der in sorted(verified.items()):
        name = "paa/" + skid + ".der"
        (out / name).write_bytes(der)
        entries.append({"skid": skid, "file": name, "sha256": hashlib.sha256(der).hexdigest()})
    manifest = {"schema": 1, "source": ORIGIN, "observed_at": now.isoformat(), "roots": entries,
                "excluded": excluded, "revocation_checked": False, "cd_signers_checked": False, "commissioning_authorized": False}
    (out / "snapshot.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
    print(f"Collected {len(entries)} locally validated PAA certificates; NOT a commissioning trust approval.")

if __name__ == "__main__":
    snapshot(Path(sys.argv[1]))

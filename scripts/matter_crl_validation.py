#!/usr/bin/env python3
"""Conservative, scoped validation of a direct signed CRL. Not a complete Matter revocation policy."""
import datetime as dt
import hashlib
import json
import sys
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.x509.oid import ExtensionOID

def utc(obj, prop):
    result = getattr(obj, prop + "_utc", None)
    if result is not None:
        return result
    legacy = getattr(obj, prop)
    return legacy.replace(tzinfo=dt.timezone.utc) if legacy is not None else None

class CrlFreshnessError(ValueError):
    """Diagnostic only: signature verified, temporal acceptance denied."""
    def __init__(self, reason, raw, last, next_update):
        super().__init__(reason)
        self.evidence = {
            "sha256": hashlib.sha256(raw).hexdigest(),
            "this_update": last.isoformat(),
            "next_update": next_update.isoformat() if next_update is not None else None,
            "signature_verified": True,
            "freshness_verified": False,
        }


def require_freshness(raw, last, next_update, now):
    if next_update is None:
        raise CrlFreshnessError("CRL nextUpdate missing", raw, last, next_update)
    if next_update <= last:
        raise CrlFreshnessError("CRL invalid update interval", raw, last, next_update)
    if last > now:
        raise CrlFreshnessError("CRL thisUpdate in future", raw, last, next_update)
    if now >= next_update:
        raise CrlFreshnessError("CRL nextUpdate expired", raw, last, next_update)


def validate_direct_crl(raw, signer, now, expected_url, *, target_scope=None):
    """Return serial numbers only after cryptographic and scope validation.
    Caller must independently prove signer chain and DCL point association.
    Reject delegated, delta, reason-partitioned or indirect CRLs rather than guessing.
    A caller that proves the DCL authority role may specify 'PAI' (CA certs)
    or 'DAC' (end-entity certs). Otherwise restricted type scopes are rejected.
    """
    if target_scope not in (None,"PAI","DAC"):
        raise ValueError("Unknown certificate scope")
    if not 1 <= len(raw) <= 8 * 1024 * 1024 or now.tzinfo is None:
        raise ValueError("Invalid CRL input")
    crl = x509.load_der_x509_crl(raw)
    if crl.public_bytes(serialization.Encoding.DER) != raw:
        raise ValueError("Noncanonical CRL")
    if crl.issuer != signer.subject:
        raise ValueError("CRL issuer mismatch")
    if not utc(signer, "not_valid_before") <= now <= utc(signer, "not_valid_after"):
        raise ValueError("CRL signer outside validity")
    if not signer.extensions.get_extension_for_class(x509.BasicConstraints).value.ca or not signer.extensions.get_extension_for_class(x509.KeyUsage).value.crl_sign:
        raise ValueError("Signer not authorized for CRL")
    skid = signer.extensions.get_extension_for_class(x509.SubjectKeyIdentifier).value.digest
    if crl.extensions.get_extension_for_class(x509.AuthorityKeyIdentifier).value.key_identifier != skid:
        raise ValueError("CRL authority key mismatch")
    last, next_update = utc(crl, "last_update"), utc(crl, "next_update")
    key = signer.public_key()
    if not isinstance(key, ec.EllipticCurvePublicKey) or not isinstance(key.curve, ec.SECP256R1) or not isinstance(crl.signature_hash_algorithm, hashes.SHA256):
        raise ValueError("Unsupported CRL signature algorithm")
    key.verify(crl.signature, crl.tbs_certlist_bytes, ec.ECDSA(crl.signature_hash_algorithm))
    require_freshness(raw, last, next_update, now)
    number = crl.extensions.get_extension_for_class(x509.CRLNumber).value.crl_number
    for ext in crl.extensions:
        if ext.oid == ExtensionOID.DELTA_CRL_INDICATOR:
            raise ValueError("Delta CRL requires full RFC5280 processing")
        if ext.oid == ExtensionOID.ISSUING_DISTRIBUTION_POINT:
            value = ext.value
            if (value.indirect_crl or value.only_contains_attribute_certs or value.only_some_reasons is not None
                    or value.relative_name is not None
                    or (value.only_contains_ca_certs and target_scope!="PAI")
                    or (value.only_contains_user_certs and target_scope!="DAC")):
                raise ValueError("Restricted CRL scope not implemented")
            if value.full_name is not None and list(value.full_name) != [x509.UniformResourceIdentifier(expected_url)]:
                raise ValueError("CRL distribution point mismatch")
        elif ext.critical and ext.oid not in {ExtensionOID.AUTHORITY_KEY_IDENTIFIER, ExtensionOID.CRL_NUMBER}:
            raise ValueError("Unknown critical CRL extension")
    revoked = set()
    for entry in crl:
        if entry.serial_number <= 0 or entry.serial_number in revoked or utc(entry, "revocation_date") > now:
            raise ValueError("Invalid revoked certificate entry")
        for ext in entry.extensions:
            if ext.oid == x509.CRLEntryExtensionOID.CERTIFICATE_ISSUER or ext.critical:
                raise ValueError("Indirect or unsupported critical entry")
            if isinstance(ext.value, x509.CRLReason) and ext.value.reason == x509.ReasonFlags.remove_from_crl:
                raise ValueError("Unexpected removal in complete CRL")
        revoked.add(entry.serial_number)
    return {"issuer_skid": skid.hex(), "crl_number": number, "next_update": next_update.isoformat(),
            "sha256": hashlib.sha256(raw).hexdigest(), "target_scope":target_scope,
            "this_update":last.isoformat(), "revoked_serial_numbers": sorted(f"{n:X}" for n in revoked),
            "direct_signature_and_time_verified": True, "chain_and_distribution_authority_verified": False,
            "commissioning_authorized": False}

if __name__ == "__main__":
    raw, signer_path, url = sys.argv[1:]
    signer = x509.load_der_x509_certificate(Path(signer_path).read_bytes())
    result = validate_direct_crl(Path(raw).read_bytes(), signer, dt.datetime.now(dt.timezone.utc), url)
    print(json.dumps(result, sort_keys=True, indent=2))

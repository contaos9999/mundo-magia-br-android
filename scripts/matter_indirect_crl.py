"""Offline proof for one target certificate under a DCL-reviewed delegated CRL point.
Caller must separately prove the approved PAA/PAI and exact DCL association.
Never enables commissioning or infers complete coverage from one distribution point.
"""
import hashlib
import datetime as dt
from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec


def require(ok, message):
    if not ok:
        raise ValueError(message)


def value(obj, cls):
    return obj.extensions.get_extension_for_class(cls).value


def utc(obj, name):
    current = getattr(obj, name + "_utc", None)
    if current is not None:
        return current
    legacy = getattr(obj, name, None)
    return legacy.replace(tzinfo=dt.timezone.utc) if legacy is not None else None


def skid(cert):
    key_id = value(cert, x509.SubjectKeyIdentifier).digest
    require(len(key_id) == 20, 'invalid SKID')
    return key_id


def akid(obj):
    a = value(obj, x509.AuthorityKeyIdentifier)
    require(a.key_identifier is not None and len(a.key_identifier) == 20 and
            a.authority_cert_issuer is None and a.authority_cert_serial_number is None, 'unsupported AKID')
    return a.key_identifier


def certificate(cert, now):
    key = cert.public_key()
    require(utc(cert, "not_valid_before") <= now < utc(cert, "not_valid_after") and
            isinstance(key, ec.EllipticCurvePublicKey) and isinstance(key.curve, ec.SECP256R1) and
            isinstance(cert.signature_hash_algorithm, hashes.SHA256), 'invalid certificate time or algorithm')
    allowed = {x509.ExtensionOID.BASIC_CONSTRAINTS, x509.ExtensionOID.KEY_USAGE,
               x509.ExtensionOID.SUBJECT_KEY_IDENTIFIER, x509.ExtensionOID.AUTHORITY_KEY_IDENTIFIER,
               x509.ExtensionOID.CRL_DISTRIBUTION_POINTS}
    require(all(not e.critical or e.oid in allowed for e in cert.extensions), 'unknown critical certificate extension')
    require(cert.extensions.get_extension_for_class(x509.BasicConstraints).critical and
            cert.extensions.get_extension_for_class(x509.KeyUsage).critical, 'missing critical certificate role')
    skid(cert)


def issued(child, parent, now):
    certificate(child, now)
    certificate(parent, now)
    require(child.issuer == parent.subject and akid(child) == skid(parent) and
            value(parent, x509.BasicConstraints).ca and value(parent, x509.KeyUsage).key_cert_sign,
            'delegation chain mismatch')
    parent.public_key().verify(child.signature, child.tbs_certificate_bytes, ec.ECDSA(hashes.SHA256()))


def matching_dp(cert, url, signer_name):
    # Only a complete URI point with exact cRLIssuer (or absent for a direct point).
    expected = None if signer_name is None else [x509.DirectoryName(signer_name)]
    matches = [p for p in value(cert, x509.CRLDistributionPoints)
               if list(p.full_name or []) == [x509.UniformResourceIdentifier(url)] and
               p.relative_name is None and p.reasons is None and p.crl_issuer == expected]
    require(len(matches) == 1, 'certificate distribution point mismatch')


def verified_crl(raw, signer, now, url, indirect, ca_only):
    require(now.tzinfo is not None and 0 < len(raw) <= 4 * 1024 * 1024, 'invalid CRL input')
    crl = x509.load_der_x509_crl(raw)
    require(crl.public_bytes(serialization.Encoding.DER) == raw and crl.issuer == signer.subject and
            akid(crl) == skid(signer) and value(signer, x509.KeyUsage).crl_sign, 'CRL signer mismatch')
    require(isinstance(crl.signature_hash_algorithm, hashes.SHA256), 'invalid CRL signature algorithm')
    signer.public_key().verify(crl.signature, crl.tbs_certlist_bytes, ec.ECDSA(hashes.SHA256()))
    require(utc(crl, "next_update") is not None and utc(crl, "last_update") <= now < utc(crl, "next_update"),
            'CRL outside validity')
    number = value(crl, x509.CRLNumber).crl_number
    require(0 <= number < 2**160, 'invalid CRL number')
    allowed = {x509.ExtensionOID.AUTHORITY_KEY_IDENTIFIER, x509.ExtensionOID.CRL_NUMBER,
               x509.ExtensionOID.ISSUING_DISTRIBUTION_POINT}
    for e in crl.extensions:
        require(e.oid not in (x509.ExtensionOID.DELTA_CRL_INDICATOR, x509.ExtensionOID.FRESHEST_CRL),
                'delta or freshest CRL unsupported')
        require(not e.critical or e.oid in allowed, 'unknown critical CRL extension')
    try:
        extension = crl.extensions.get_extension_for_class(x509.IssuingDistributionPoint)
    except x509.ExtensionNotFound:
        require(not indirect, 'indirect CRL requires IDP')
    else:
        idp = extension.value
        require(extension.critical and idp.indirect_crl == indirect and idp.relative_name is None and
                idp.only_some_reasons is None and not idp.only_contains_attribute_certs and
                list(idp.full_name or []) == [x509.UniformResourceIdentifier(url)] and
                not (idp.only_contains_ca_certs and not ca_only) and
                not (idp.only_contains_user_certs and ca_only), 'CRL IDP scope mismatch')
    return crl, number


def serials(crl, now, indirect, allowed_issuers):
    issuer = crl.issuer
    seen = set()
    for entry in crl:
        require(entry.serial_number > 0 and utc(entry, "revocation_date") <= now, 'invalid revoked entry')
        for e in entry.extensions:
            if e.oid == x509.CRLEntryExtensionOID.CERTIFICATE_ISSUER:
                names = list(e.value)
                require(indirect and e.critical and len(names) == 1 and isinstance(names[0], x509.DirectoryName),
                        'unsupported certificateIssuer')
                issuer = names[0].value
            else:
                require(not e.critical, 'unknown critical revoked entry')
                require(not isinstance(e.value, x509.CRLReason) or e.value.reason != x509.ReasonFlags.remove_from_crl,
                        'removeFromCRL unsupported')
        require(issuer in allowed_issuers, 'unexpected entry issuer')
        identity = (issuer, entry.serial_number)
        require(identity not in seen, 'duplicate issuer and serial')
        seen.add(identity)
    return seen


def review_delegated_target(raw, signer, authority, target, signer_direct_crl, direct_url, url, now):
    """Conservative RFC 5280 subset: directly delegated, non-CA CRL signer.
    Both the delegated point and separate direct signer-revocation point must be
    approved by the caller. No delta, reasons partition, alternate issuer or fallback.
    """
    issued(signer, authority, now)
    issued(target, authority, now)
    require(signer.subject != authority.subject and skid(signer) != skid(authority) and
            target.serial_number != signer.serial_number and not value(signer, x509.BasicConstraints).ca and
            value(signer, x509.KeyUsage).crl_sign and not value(signer, x509.KeyUsage).key_cert_sign,
            'unsupported delegated signer role')
    matching_dp(signer, direct_url, None)
    matching_dp(target, url, signer.subject)
    direct, direct_number = verified_crl(signer_direct_crl, authority, now, direct_url, False, False)
    direct_entries = serials(direct, now, False, {authority.subject})
    require((authority.subject, signer.serial_number) not in direct_entries, 'delegated signer revoked')
    crl, number = verified_crl(raw, signer, now, url, True, value(target, x509.BasicConstraints).ca)
    entries = serials(crl, now, True, {authority.subject, signer.subject})
    listed = (authority.subject, target.serial_number) in entries or (authority.subject, target.serial_number) in direct_entries
    return {'authority_skid': skid(authority).hex(), 'signer_skid': skid(signer).hex(),
            'crl_number': number, 'signer_crl_number': direct_number,
            'sha256': hashlib.sha256(raw).hexdigest(), 'signer_crl_sha256': hashlib.sha256(signer_direct_crl).hexdigest(),
            'target_status': 'LISTED' if listed else 'NOT_LISTED_IN_THIS_REVIEWED_POINT',
            'complete_dcl_coverage_verified': False, 'commissioning_authorized': False}

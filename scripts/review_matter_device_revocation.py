#!/usr/bin/env python3
"""Targeted offline review for a supplied device chain, using authenticated review artifacts.
Not a complete attestation verifier; never enables commissioning.
"""
import argparse
import datetime as dt
import json
from pathlib import Path

from cryptography import x509
from cryptography.hazmat.primitives import serialization
from audit_matter_revocation_signers import VID, PID, akid, skid, verify, identifier
from review_matter_pai_status import load_snapshot, direct_evidence, serial_status


def read_der(path):
    with path.open("rb") as stream:
        raw=stream.read(8193)
    if not 1<=len(raw)<=8192:
        raise ValueError("invalid certificate size")
    cert=x509.load_der_x509_certificate(raw)
    if cert.public_bytes(serialization.Encoding.DER)!=raw:
        raise ValueError("noncanonical certificate DER")
    return cert


def require_role(cert,role):
    bc=cert.extensions.get_extension_for_class(x509.BasicConstraints)
    ku=cert.extensions.get_extension_for_class(x509.KeyUsage)
    if not bc.critical or not ku.critical:
        raise ValueError("missing critical role constraints")
    if role=="PAA":
        if not bc.value.ca or bc.value.path_length not in (None,1) or not ku.value.key_cert_sign or not ku.value.crl_sign:
            raise ValueError("unsupported PAA role")
    elif role=="PAI":
        if not bc.value.ca or bc.value.path_length!=0 or not ku.value.key_cert_sign or not ku.value.crl_sign:
            raise ValueError("unsupported PAI role")
    elif role=="DAC":
        if bc.value.ca or not ku.value.digital_signature or ku.value.key_cert_sign or ku.value.crl_sign:
            raise ValueError("unsupported DAC role")
    else:
        raise ValueError("unknown role")
    known={x509.ExtensionOID.BASIC_CONSTRAINTS,x509.ExtensionOID.KEY_USAGE,
           x509.ExtensionOID.SUBJECT_KEY_IDENTIFIER,x509.ExtensionOID.AUTHORITY_KEY_IDENTIFIER,
           x509.ExtensionOID.CRL_DISTRIBUTION_POINTS}
    if any(ext.critical and ext.oid not in known for ext in cert.extensions):
        raise ValueError("unsupported critical certificate extension")
    if len(skid(cert))!=20:
        raise ValueError("invalid SKID length")


def review_device(dac,pai,paa_dir,points_dir,crl_dir,now=None):
    now=now or dt.datetime.now(dt.timezone.utc)
    roots,rows,attempted,source_digest=load_snapshot(paa_dir,points_dir,crl_dir,now)
    root=roots.get(akid(pai))
    if root is None:
        raise ValueError("PAI issuer absent from reviewed PAA snapshot")
    for cert,role in ((root,"PAA"),(pai,"PAI"),(dac,"DAC")):
        require_role(cert,role)
    verify(pai,root,now)
    verify(dac,pai,now)
    vid=identifier(dac,VID,"Mvid:")
    pid=identifier(dac,PID,"Mpid:")
    if vid is None or pid is None or not 1<=vid<=65535 or not 0<=pid<=65535:
        raise ValueError("invalid DAC VID/PID")
    if identifier(pai,VID,"Mvid:")!=vid or identifier(root,VID,"Mvid:") not in (None,vid):
        raise ValueError("VID mismatch in device chain")
    if identifier(pai,PID,"Mpid:") not in (None,pid) or identifier(root,PID,"Mpid:") is not None:
        raise ValueError("PID mismatch in device chain")
    paa_required,paa_verified=direct_evidence(root,True,rows,attempted,roots,crl_dir,now)
    pai_required,pai_verified=direct_evidence(pai,False,rows,attempted,roots,crl_dir,now)
    pai_status=serial_status(pai,paa_required,paa_verified)
    dac_status=serial_status(dac,pai_required,pai_verified)
    return {
        "source_points_sha256":source_digest,
        "observed_at":now.isoformat(),
        "vid":vid,"pid":pid,
        "pai_status":pai_status,"dac_status":dac_status,
        "paa_points_required":len(paa_required),"paa_points_verified":len(paa_verified),
        "pai_points_required":len(pai_required),"pai_points_verified":len(pai_verified),
        "other_issuers_do_not_determine_this_review":True,
        "preliminary_device_certificate_chain_verified":True,
        "direct_crl_coverage_for_this_chain":pai_status=="NOT_LISTED_IN_REVIEWED_DIRECT_CRLS" and dac_status=="NOT_LISTED_IN_REVIEWED_DIRECT_CRLS",
        "device_attestation_verified":False,"commissioning_authorized":False,
    }


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    for name in ("dac","pai","paa_dir","points_dir","crl_dir"):
        parser.add_argument(name,type=Path)
    args=parser.parse_args()
    report=review_device(read_der(args.dac),read_der(args.pai),args.paa_dir,args.points_dir,args.crl_dir)
    print(json.dumps(report,indent=2))

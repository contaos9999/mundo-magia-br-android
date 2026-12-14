#!/usr/bin/env python3
"""Bounded production CRL review. Signed HTTP CRLs are untrusted until validated.
No credentials, redirect, proxy, private address, or commissioning approval.
"""
import argparse
import datetime as dt
import hashlib
import http.client
import ipaddress
import json
import re
from pathlib import Path
import socket
import sys
import time
from urllib.parse import urlsplit
from collections import Counter, defaultdict

from cryptography import x509
from matter_crl_tls import crl_tls_context
from matter_crl_validation import CrlFreshnessError, validate_direct_crl
from audit_matter_revocation_signers import decode_certificate

# Host inventory reviewed from production DCL artifact 15479084665.
HOSTS = {
    "tuya-matter-crl.cdn5th.com", "crl.matter.webpki.net", "public.wisekey.com",
    "crl.dscmatter.com", "crl.one.digicert.com", "www.gstatic.com", "pki.strongkey.com",
    "crl.snowballtech.com", "certs.prod.security.irobotapi.com", "crl.matter.edgelock2go.com",
    "download.schneider-electric.com", "crl.midea.com", "matter-pki.coolkit.cc",
    "dp.3.go.nexusgroup.com", "eds.st.com", "www.amebaiot.com.cn", "dp.go.nexusgroup.com",
    "c.mat-i.ssl.com",
}
MAX_BYTES=4*1024*1024

def destination(url):
    if len(url)>2048 or any(ord(ch)<33 or ord(ch)>126 for ch in url):
        raise ValueError("invalid URL")
    u=urlsplit(url)
    if (u.scheme not in ("http","https") or u.hostname not in HOSTS or u.username or u.password
            or u.fragment or u.port not in (None,443 if u.scheme=="https" else 80)
            or not u.path.startswith("/") or u.path.startswith("//")):
        raise ValueError("unreviewed CRL endpoint")
    return u

def fetch(url):
    u=destination(url)
    port=443 if u.scheme=="https" else 80
    addresses=socket.getaddrinfo(u.hostname,port,type=socket.SOCK_STREAM)
    if not addresses or any(not ipaddress.ip_address(x[4][0]).is_global for x in addresses):
        raise ValueError("nonpublic CRL endpoint")
    # Connect to one of the vetted literal addresses, avoiding a second DNS lookup.
    family, kind, proto, _, address=addresses[0]
    sock=socket.socket(family,kind,proto)
    sock.settimeout(12)
    conn=http.client.HTTPConnection(u.hostname,port,timeout=12)
    try:
        sock.connect(address)
        if u.scheme=="https":
            sock=crl_tls_context().wrap_socket(sock,server_hostname=u.hostname)
        conn.sock=sock
        conn.request("GET",u.path+("?" + u.query if u.query else ""),
                     headers={"Accept":"application/pkix-crl,application/octet-stream","Accept-Encoding":"identity",
                              "User-Agent":"MundoMagia-CRL-review/1","Connection":"close"})
        response=conn.getresponse()
        if response.status!=200:
            raise ValueError("HTTP status "+str(response.status))
        if response.getheader("Content-Encoding","identity").lower()!="identity":
            raise ValueError("unexpected content encoding")
        raw=response.read(MAX_BYTES+1)
        if not 1<=len(raw)<=MAX_BYTES:
            raise ValueError("CRL size outside bound")
        return raw
    finally:
        conn.close()
        sock.close()

def select(rows,audit):
    # All PAA points, then one direct verified PAI point per reviewed host.
    # A pilot only: remaining points are explicitly unverified.
    selected=[i for i,p in enumerate(rows) if p["isPAA"]]
    hosts=set()
    for i,p in enumerate(rows):
        if i in selected or audit[i]["state"]!="SIGNER_CHAIN_VERIFIED" or audit[i].get("delegated"):
            continue
        try:
            host=destination(p["dataURL"]).hostname
        except ValueError:
            continue
        if host not in hosts:
            selected.append(i)
            hosts.add(host)
    return selected[:64]

def all_points(rows):
    # Interleave hosts; do not let the largest manufacturer monopolize the budget.
    first=[i for i,p in enumerate(rows) if p["isPAA"]]
    by_host=defaultdict(list)
    for i,p in enumerate(rows):
        if not p["isPAA"]:
            by_host[urlsplit(p["dataURL"]).hostname or ""].append(i)
    groups=list(by_host.values())
    return first+[group[j] for j in range(max(map(len,groups),default=0)) for group in groups if j<len(group)]

def select_issuers(rows,issuer_skids):
    # At most the PAA and PAI of a single device. URLs come only from the
    # reviewed DCL inventory, never from device-provided distribution strings.
    if not 1<=len(issuer_skids)<=2 or any(not isinstance(s,str) or re.fullmatch(r"[0-9a-fA-F]{40}",s) is None for s in issuer_skids):
        raise ValueError("expected one or two 20-byte issuer SKIDs")
    wanted={s.upper() for s in issuer_skids}
    return [i for i in all_points(rows) if rows[i]["issuerSubjectKeyID"].replace(":","").upper() in wanted]


def reason(exc):
    # Emit only fixed validation messages and HTTP numeric status; never raw endpoint content.
    safe={"delegated or unresolved signer","new digest metadata requires explicit supported verification",
          "host temporarily suspended after rate-limit or service failure","invalid URL","unreviewed CRL endpoint","nonpublic CRL endpoint","unexpected content encoding",
          "CRL size outside bound","CRL authority mismatch","multiple distribution points not bound",
          "Invalid CRL input","Noncanonical CRL","CRL issuer mismatch","CRL signer outside validity",
          "Signer not authorized for CRL","CRL authority key mismatch","CRL missing freshness or expired",
          "CRL nextUpdate missing","CRL invalid update interval","CRL thisUpdate in future","CRL nextUpdate expired",
          "Unsupported CRL signature algorithm","Delta CRL requires full RFC5280 processing",
          "Restricted CRL scope not implemented","CRL distribution point mismatch",
          "Unknown critical CRL extension","Invalid revoked certificate entry","Indirect or unsupported critical entry",
          "Unexpected removal in complete CRL","invalid certificate envelope","noncanonical certificate DER"}
    msg=str(exc)
    if msg in safe or (msg.startswith("HTTP status ") and msg[12:].isdigit()):
        return msg
    if isinstance(exc,x509.ExtensionNotFound):
        return "missing extension "+exc.oid.dotted_string
    return type(exc).__name__

def review(points_dir, out, download=fetch, now=None, full=False, budget_seconds=2700, issuer_skids=None):
    if full and issuer_skids is not None:
        raise ValueError("choose full or targeted review, not both")
    fixed_now=now
    now=now or dt.datetime.now(dt.timezone.utc)
    raw=(points_dir/"revocation-points.json").read_bytes()
    manifest=json.loads((points_dir/"signer-audit.json").read_text())
    if hashlib.sha256(raw).hexdigest()!=manifest["points_sha256"]:
        raise ValueError("signer audit snapshot mismatch")
    if not dt.timedelta(0)<=now-dt.datetime.fromisoformat(manifest["observed_at"])<=dt.timedelta(hours=24):
        raise ValueError("stale signer audit")
    rows=json.loads(raw)
    audit=manifest["points"]
    if len(audit)!=len(rows) or any(row["index"]!=i or row["url_sha256"]!=hashlib.sha256(rows[i]["dataURL"].encode()).hexdigest() for i,row in enumerate(audit)):
        raise ValueError("signer audit row mismatch")
    out.mkdir(parents=True,exist_ok=False)
    results=[]
    started=time.monotonic()
    last_request={}
    suspended_hosts=set()
    issuer_counts=Counter(p["issuerSubjectKeyID"].replace(":","").upper() for p in rows)
    selected=select_issuers(rows,issuer_skids) if issuer_skids is not None else (all_points(rows) if full else select(rows,audit))
    for i in selected:
        if time.monotonic()-started>=budget_seconds:
            break
        p,a=rows[i],audit[i]
        result={"index":i,"issuer_skid":p["issuerSubjectKeyID"],"url_sha256":a["url_sha256"],
                "download_started":False,"download_completed":False}
        try:
            if a["state"]!="SIGNER_CHAIN_VERIFIED" or a.get("delegated"):
                raise ValueError("delegated or unresolved signer")
            if p["dataDigest"] or str(p["dataFileSize"])!="0" or p["dataDigestType"]!=0:
                raise ValueError("new digest metadata requires explicit supported verification")
            signer=decode_certificate(p["crlSignerCertificate"])
            if download is fetch:
                host=destination(p["dataURL"]).hostname
                if host in suspended_hosts:
                    raise ValueError("host temporarily suspended after rate-limit or service failure")
                remaining=1.0-(time.monotonic()-last_request.get(host,0))
                if remaining>0:
                    time.sleep(remaining)
                if time.monotonic()-started>=budget_seconds:
                    break
                last_request[host]=time.monotonic()
            result["download_started"]=True
            raw=download(p["dataURL"])
            result["download_completed"]=True
            checked_at=fixed_now or dt.datetime.now(dt.timezone.utc)
            proof=validate_direct_crl(raw,signer,checked_at,p["dataURL"],target_scope="PAI" if p["isPAA"] else "DAC")
            if proof["issuer_skid"]!=a["authority_skid"]:
                raise ValueError("CRL authority mismatch")
            # Multiple distribution points need explicit partition matching even for a direct CRL.
            same=issuer_counts[p["issuerSubjectKeyID"].replace(":","").upper()]
            if same>1:
                crl=x509.load_der_x509_crl(raw)
                idp=crl.extensions.get_extension_for_class(x509.IssuingDistributionPoint).value
                if list(idp.full_name or [])!=[x509.UniformResourceIdentifier(p["dataURL"])]:
                    raise ValueError("multiple distribution points not bound")
            file=f"{i}.crl"
            (out/file).write_bytes(raw)
            result.update(proof,file=file,state="DIRECT_CRL_VERIFIED_FOR_REVIEW")
        except Exception as exc:
            why=reason(exc)
            if download is fetch and why in ("HTTP status 429","HTTP status 503"):
                suspended_hosts.add(destination(p["dataURL"]).hostname)
            result.update(state="UNRESOLVED",reason=why)
            if isinstance(exc,CrlFreshnessError):
                result["signed_freshness_diagnostic"]=exc.evidence
        results.append(result)
    counts=dict(Counter(r["state"] for r in results))
    report={"points_total":len(rows),"attempted":len(results),"not_attempted":len(rows)-len(results),
            "counts":counts,"points":results,"observed_at":now.isoformat(),
            "mode":"targeted-issuers" if issuer_skids is not None else ("all-points" if full else "pilot"),
            "selected_total":len(selected),"selected_not_attempted":len(selected)-len(results),
            "downloads_started":sum(r["download_started"] for r in results),
            "downloads_completed":sum(r["download_completed"] for r in results),
            "source_points_sha256":manifest["points_sha256"],
            "budget_seconds":budget_seconds,"elapsed_seconds":round(time.monotonic()-started,2),
            "full_revocation_policy_verified":False,"commissioning_authorized":False}
    (out/"pilot.json").write_text(json.dumps(report,indent=2)+"\n")
    print("Production CRL pilot:",counts,"not attempted:",report["not_attempted"])

if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("points",type=Path)
    parser.add_argument("output",type=Path)
    modes=parser.add_mutually_exclusive_group()
    modes.add_argument("--all-points",action="store_true")
    modes.add_argument("--issuer-skid",action="append",help="Exact PAA or PAI SKID, 40 hex digits; at most twice")
    args=parser.parse_args()
    review(args.points,args.output,full=args.all_points,issuer_skids=args.issuer_skid)

#!/usr/bin/env python3
"""Bounded production CRL review. Signed HTTP CRLs are untrusted until validated.
No credentials, redirect, proxy, private address, or commissioning approval.
"""
import datetime as dt
import hashlib
import http.client
import ipaddress
import json
from pathlib import Path
import socket
import ssl
import sys
import time
from urllib.parse import urlsplit
from collections import Counter

from cryptography import x509
from matter_crl_validation import validate_direct_crl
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
            sock=ssl.create_default_context().wrap_socket(sock,server_hostname=u.hostname)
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

def review(points_dir, out, download=fetch, now=None):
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
    for i in select(rows,audit):
        p,a=rows[i],audit[i]
        result={"index":i,"issuer_skid":p["issuerSubjectKeyID"],"url_sha256":a["url_sha256"]}
        try:
            if a["state"]!="SIGNER_CHAIN_VERIFIED" or a.get("delegated"):
                raise ValueError("delegated or unresolved signer")
            if p["dataDigest"] or str(p["dataFileSize"])!="0" or p["dataDigestType"]!=0:
                raise ValueError("new digest metadata requires explicit supported verification")
            signer=decode_certificate(p["crlSignerCertificate"])
            raw=download(p["dataURL"])
            proof=validate_direct_crl(raw,signer,now,p["dataURL"])
            if proof["issuer_skid"]!=a["authority_skid"]:
                raise ValueError("CRL authority mismatch")
            # Multiple distribution points need explicit partition matching even for a direct CRL.
            same=sum(r["issuerSubjectKeyID"].upper()==p["issuerSubjectKeyID"].upper() for r in rows)
            if same>1:
                crl=x509.load_der_x509_crl(raw)
                idp=crl.extensions.get_extension_for_class(x509.IssuingDistributionPoint).value
                if list(idp.full_name or [])!=[x509.UniformResourceIdentifier(p["dataURL"])]:
                    raise ValueError("multiple distribution points not bound")
            file=f"{i}.crl"
            (out/file).write_bytes(raw)
            result.update(proof,file=file,state="DIRECT_CRL_VERIFIED_FOR_REVIEW")
        except Exception as exc:
            result.update(state="UNRESOLVED",reason=type(exc).__name__)
        results.append(result)
        if download is fetch:
            time.sleep(0.5)
    counts=dict(Counter(r["state"] for r in results))
    report={"points_total":len(rows),"attempted":len(results),"not_attempted":len(rows)-len(results),
            "counts":counts,"points":results,"observed_at":now.isoformat(),
            "full_revocation_policy_verified":False,"commissioning_authorized":False}
    (out/"pilot.json").write_text(json.dumps(report,indent=2)+"\n")
    print("Production CRL pilot:",counts,"not attempted:",report["not_attempted"])

if __name__=="__main__":
    review(*(Path(x) for x in sys.argv[1:]))

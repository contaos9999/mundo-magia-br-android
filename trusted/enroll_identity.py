#!/usr/bin/env python3
"""Protected P02/P03 proof. Never sign material or publish a check here."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import urllib.request
import urllib.error

ROOT = Path(__file__).resolve().parent
sys.path.insert(0, str(ROOT))
from probe_p02_app_auth import authenticate, APP_ID
from publish_private_media_check import api, jwt, NoRedirect
from private_media_receipt import canonical, fingerprint, require

PUBLIC = ROOT.parent / "trust/mmbr-ed25519-public.pem"

def run(args, data=None):
    return subprocess.run(args, input=data, capture_output=True, check=True).stdout

def verify(pub, message, signature, directory):
    require(len(signature) == 64, "Incorrect signature size")
    d = Path(directory)
    (d/"message").write_bytes(message)
    (d/"signature").write_bytes(signature)
    result = subprocess.run(["openssl","pkeyutl","-verify","-pubin","-rawin",
        "-inkey",str(pub),"-in",str(d/"message"),"-sigfile",str(d/"signature")],
        capture_output=True)
    return result.returncode == 0

def challenge(stage):
    return canonical({"domain":"MMBR-P03-ENROLLMENT-NOT-MATERIAL-RECEIPT",
        "repository":os.environ["GITHUB_REPOSITORY"], "ref":os.environ["GITHUB_REF"],
        "sha":os.environ["GITHUB_SHA"], "run":os.environ["GITHUB_RUN_ID"],
        "attempt":os.environ["GITHUB_RUN_ATTEMPT"],"stage":stage})

def boot():
    return hashlib.sha256(Path("/proc/sys/kernel/random/boot_id").read_bytes()).hexdigest()

def write_key(path, value):
    require(0 < len(value) <= 16384, "Missing or oversized protected private key")
    fd=os.open(path,os.O_WRONLY|os.O_CREAT|os.O_EXCL,0o600)
    with os.fdopen(fd,"w",encoding="ascii") as f:
        f.write(value.rstrip()+"\n")

def authenticate_and_revoke(key):
    issued = []
    def request(path, token, payload=None):
        stages = {"/app": "app_registration", "/installation/repositories?per_page=2": "repository_inventory"}
        label = stages.get(path)
        if path.endswith("/access_tokens"):
            label = "issue_installation_token"
        elif path.endswith("/installation"):
            label = "repository_installation"
        elif label is None:
            label = "repository_identity"
        print("P02 request stage:", label, flush=True)
        response = api(path, token, payload)
        if label == "issue_installation_token":
            value = response.get("token") if isinstance(response, dict) else None
            require(isinstance(value, str) and bool(value), "Missing installation token")
            issued.append(value)
        print("P02 API response received:", label, flush=True)
        return response
    try:
        result = authenticate(jwt(APP_ID, key),request)
        require(result["authenticated"] is True,"App authentication failed")
        print("P02 live exact App/installation/repository permission scope PASS; no official check")
        print("P02 App visibility evidence:", result["app_visibility"])
        if result["app_visibility"] == "not_reported":
            print("P02 App privacy requires separate administrative evidence; not inferred from missing API field")
    finally:
        for token in issued:
            req=urllib.request.Request("https://api.github.com/installation/token",method="DELETE",
                headers={"Authorization":"Bearer "+token,"Accept":"application/vnd.github+json","X-GitHub-Api-Version":"2022-11-28"})
            with urllib.request.build_opener(NoRedirect()).open(req,timeout=15) as resp:
                require(resp.status==204,"Installation token revocation failed")
            print("P02 temporary installation token revoked")

def main():
    require(os.environ.get("GITHUB_REPOSITORY")=="contaos9999/mundo-magia-br-android","wrong repository")
    require(os.environ.get("GITHUB_REF")=="refs/heads/security/mmbr-receipt-signer","wrong ref")
    require(os.environ.get("GITHUB_EVENT_NAME")=="push","wrong event")
    require(PUBLIC.is_file() and not PUBLIC.is_symlink(),"Reviewed producer public key missing")
    pem=PUBLIC.read_bytes()
    fp=fingerprint(pem)
    stage=sys.argv[1]
    if stage=="preflight":
        print("Reviewed Ed25519 public identity:",fp)
        return
    require(stage in ("first","second"),"Invalid stage")
    canary=os.environ.pop("MMBR_P01_CANARY","")
    require(len(canary)>=32,"Protected Environment canary absent")
    app=os.environ.pop("MMBR_APP_PRIVATE_KEY","")
    ed=os.environ.pop("MMBR_ED25519_PRIVATE_KEY","")
    if stage=="second":
        require(not app,"App private key unnecessarily scoped to second job")
    with tempfile.TemporaryDirectory() as tmp:
        d=Path(tmp); key=d/"ed.pem"
        write_key(key,ed)
        derived=run(["openssl","pkey","-in",str(key),"-pubout"])
        require(fingerprint(derived)==fp,"Private key does not match independently reviewed public identity")
        print("P03 protected private key matches reviewed public identity", flush=True)
        if stage=="first":
            ak=d/"app.pem"; write_key(ak,app)
            authenticate_and_revoke(ak)
            ak.unlink()
        else:
            prior_boot=os.environ["FIRST_BOOT"]
            require(re.fullmatch("[a-f0-9]{64}",prior_boot) and prior_boot!=boot(),"Runner not distinct")
            require(os.environ["FIRST_FINGERPRINT"]==fp,"Persistent identity changed")
            prior=base64.b64decode(os.environ["FIRST_PROOF"],validate=True)
            require(verify(PUBLIC,challenge("first"),prior,d),"First proof invalid")
        msg=challenge(stage)
        (d/"to-sign").write_bytes(msg)
        sig=run(["openssl","pkeyutl","-sign","-rawin","-inkey",str(key),"-in",str(d/"to-sign")])
        require(verify(PUBLIC,msg,sig,d),"Signature verification failed")
        require(not verify(PUBLIC,msg+b"tamper",sig,d),"Tampered challenge accepted")
        if stage=="first":
            with open(os.environ["GITHUB_OUTPUT"],"a") as out:
                out.write("proof="+base64.b64encode(sig).decode("ascii")+"\nboot="+boot()+"\nfingerprint="+fp+"\n")
            print("P03 first enrolled identity proof PASS:",fp)
        else:
            print("P03 same enrolled identity verified on distinct hosted runner; distinct challenge PASS:",fp)
    print("No media, material receipt, official check or production APK signed.")

if __name__=="__main__":
    try:
        main()
    except Exception as error:
        # Never print subprocess output or exception strings containing credentials.
        known_fields = {"id","slug","owner","login","public","app_id","repository_selection","permissions","token","total_count","repositories","full_name","private","authenticated","app_visibility","GITHUB_OUTPUT","FIRST_BOOT","FIRST_FINGERPRINT","FIRST_PROOF"}
        detail = error.args[0] if isinstance(error, KeyError) and len(error.args) == 1 and isinstance(error.args[0],str) and error.args[0] in known_fields else "redacted"
        print("Protected identity gate failed:",type(error).__name__,detail,file=sys.stderr)
        sys.exit(1)

"""Independent native Matter bridge using the pinned upstream CHIP controller executable.
No arbitrary command, cloud SDK, Home Assistant, or simulated success in production.
"""
import hashlib
import hmac
import json
import os
import re
import sqlite3
import subprocess
import tempfile
import threading
import secrets
import time
from contextlib import closing
from pathlib import Path

CHIP_REVISION = "06523c22640ceb8b89f9a11ff2325a4481a178a3"
CANDIDATE_CHIP_REVISION = "3bcdd56ba54fb88b2afb4bfef575014671df7aa7"
LIGHT_TYPES = {0x0100, 0x0101, 0x010C, 0x010D}
class Rejected(Exception):
    pass

def private_path(path, directory=False):
    p=Path(path)
    if not p.is_absolute() or p.is_symlink() or p.stat().st_mode & 0o077 or p.stat().st_uid!=os.getuid():
        raise Rejected("Private file or directory required")
    if (directory and not p.is_dir()) or (not directory and not p.is_file()):
        raise Rejected("Invalid path")
    return p

def secret_hash(secret):
    if not isinstance(secret,str) or not re.fullmatch(r"[0-9a-f]{64}",secret):
        raise Rejected("Invalid token")
    return hashlib.sha256(secret.encode()).hexdigest()

def read_value(log, endpoint, cluster, label):
    # Output formats from upstream CHIP DataModelLogger and certification examples.
    # A single endpoint, cluster and attribute report is required, not just a success string.
    text=re.sub(r"\x1b\[[0-9;]*m","",log)
    report=re.compile(r"Endpoint:\s*(\d+)\s+Cluster:\s*0x([0-9a-fA-F_]+)\s+Attribute:?\s*0x([0-9a-fA-F_]+)")
    matches=list(report.finditer(text))
    if len(matches)!=1:
        raise Rejected("Missing or ambiguous report")
    m=matches[0]
    if int(m[1])!=endpoint or int(m[2].replace("_",""),16)!=cluster or int(m[3].replace("_",""),16)!=0:
        raise Rejected("Unexpected attribute path")
    body=text[m.end():]
    if label=="DeviceType":
        lines=re.findall(r"^[^\r\n]*\bDeviceType:[^\r\n]*$",body,re.M)
        values=[]
        for line in lines:
            value=re.search(r"\bDeviceType:[ \t]*(\d+)(?:[ \t]+\([A-Za-z0-9 /_-]{1,80}\))?[ \t]*$",line)
            if not value:
                raise Rejected("Invalid device type field")
            values.append(value[1])
        if not values or any(int(v) not in LIGHT_TYPES for v in values):
            raise Rejected("Not a supported light endpoint")
        return True
    values=re.findall(r"\b"+label+r":\s*(TRUE|FALSE|\d+)\s*$",body,re.M)
    if len(values)!=1:
        raise Rejected("Missing or ambiguous attribute value")
    if label=="OnOff":
        if values[0] not in ("TRUE","FALSE"):
            raise Rejected("Invalid on/off value")
        return values[0]=="TRUE"
    level=int(values[0])
    if not 1<=level<=254:
        raise Rejected("Unsupported level")
    return level

class ChipTool:
    def __init__(self,binary,sha,storage):
        self.binary=Path(binary)
        self.sha=sha
        self.storage=private_path(storage,True)
        self.verify_binary()
    def verify_binary(self):
        p=self.binary
        if not p.is_absolute() or p.is_symlink() or not p.is_file() or p.stat().st_mode & 0o022 or not re.fullmatch(r"[0-9a-f]{64}",self.sha):
            raise Rejected("Untrusted controller binary")
        with p.open("rb") as stream:
            digest=hashlib.sha256()
            for chunk in iter(lambda:stream.read(1024*1024),b""):
                digest.update(chunk)
            if not hmac.compare_digest(digest.hexdigest(),self.sha):
                raise Rejected("Controller digest mismatch")
    def invoke(self,args):
        self.verify_binary()
        # Never invoke a shell. No pairing code, Wi-Fi password or secret in runtime commands.
        with tempfile.TemporaryFile() as out:
            command=[str(self.binary),*map(str,args),"--storage-directory",str(self.storage)]
            try:
                result=subprocess.run(command,stdout=out,stderr=subprocess.STDOUT,timeout=25,check=False,
                    env={**os.environ,"HOME":str(self.storage)},cwd=self.storage)
            except (OSError,subprocess.TimeoutExpired):
                raise Rejected("Native controller unavailable") from None
            out.seek(0);raw=out.read(1_048_577)
            if result.returncode!=0 or len(raw)>1_048_576:
                raise Rejected("Native command unconfirmed")
            return raw.decode("utf-8",errors="strict")
    def light(self,node,ep):
        return read_value(self.invoke(["descriptor","read","device-type-list",node,ep]),ep,0x1D,"DeviceType")
    def on(self,node,ep):
        return read_value(self.invoke(["onoff","read","on-off",node,ep]),ep,6,"OnOff")
    def level(self,node,ep):
        return read_value(self.invoke(["levelcontrol","read","current-level",node,ep]),ep,8,"CurrentLevel")
    def set(self,node,ep,action,level):
        if action=="level":
            self.invoke(["levelcontrol","move-to-level",level,0,0,0,node,ep])
        elif action in ("on","off"):
            self.invoke(["onoff",action,node,ep])
        else:
            raise Rejected("Unsupported command")

class Controller:
    def __init__(self, config_path, *, expected_revision=CHIP_REVISION):
        if expected_revision not in (CHIP_REVISION, CANDIDATE_CHIP_REVISION):
            raise Rejected("Unsupported SDK revision")
        self.expected_revision = expected_revision
        self.config=private_path(config_path)
        self.lock=threading.Lock()
        self.leases={}
    def load(self,token):
        config=json.loads(private_path(self.config).read_text())
        if set(config)!={"schema","revision","binary","binarySha256","fabricDirectory","tokenSha256","lights","enabled"} or config["schema"]!=1 or config["revision"]!=self.expected_revision or config["enabled"] is not True:
            raise Rejected("Controller not authorized")
        if not hmac.compare_digest(secret_hash(token),config["tokenSha256"]):
            raise Rejected("Unauthorized")
        lights=config["lights"]
        if not isinstance(lights,list) or not 1<=len(lights)<=32:
            raise Rejected("Invalid allowlist")
        ids=set()
        for item in lights:
            if set(item)!={"id","node","endpoint","dimming"} or not isinstance(item["id"],str) or not re.fullmatch(r"[a-z0-9_-]{1,32}",item["id"]) or item["id"] in ids:
                raise Rejected("Invalid light identity")
            if type(item["node"]) is not int or not 1<=item["node"]<=0xFFFFFFEFFFFFFFFF or type(item["endpoint"]) is not int or not 1<=item["endpoint"]<=65534 or type(item["dimming"]) is not bool:
                raise Rejected("Invalid node or endpoint")
            ids.add(item["id"])
        return config
    def reserve(self,storage,request):
        if not isinstance(request,str) or not re.fullmatch(r"[0-9a-f]{64}",request):
            raise Rejected("Invalid request ID")
        p=private_path(storage,True)/"requests.sqlite"
        if p.exists():private_path(p)
        with closing(sqlite3.connect(p,timeout=5,isolation_level="IMMEDIATE")) as db, db:
            os.chmod(p,0o600)
            db.execute("CREATE TABLE IF NOT EXISTS requests (id TEXT PRIMARY KEY)")
            db.execute("BEGIN IMMEDIATE")
            if db.execute("SELECT COUNT(*) FROM requests").fetchone()[0]>=100000:
                raise Rejected("Request ledger full")
            try:db.execute("INSERT INTO requests VALUES (?)",(secret_hash(request),))
            except sqlite3.IntegrityError:raise Rejected("Replay rejected") from None
    def handle(self,op,token,body):
        with self.lock:
            config=self.load(token)
            now=time.monotonic()
            self.leases={k:v for k,v in self.leases.items() if v["expires"]>now}
            port=ChipTool(config["binary"],config["binarySha256"],config["fabricDirectory"])
            if op=="set":
                if set(body)!={"id","request","action","level","lease"}:
                    raise Rejected("Missing dispatch lease")
                lease=self.leases.pop(body["lease"],None)
                if lease is None or lease["expires"]<=time.monotonic() or lease["config"]!=config or lease["token"]!=secret_hash(token) or lease["body"]!={k:v for k,v in body.items() if k!="lease"}:
                    raise Rejected("Expired or mismatched dispatch lease")
                item=next((x for x in config["lights"] if x["id"]==body["id"]),None)
                if item is None:raise Rejected("Light not authorized")
                self.reserve(config["fabricDirectory"],body["request"])
                if self.load(token)!=config or lease["expires"]<=time.monotonic():
                    raise Rejected("Authorization changed or expired")
                node,ep=item["node"],item["endpoint"]
                action,level=body["action"],body["level"]
                port.set(node,ep,action,level)
                if self.load(token)!=config:
                    raise Rejected("Authorization revoked; state unconfirmed")
                after=port.on(node,ep)
                observed=port.level(node,ep) if item["dimming"] and after else None
                confirmed=(after and observed==level) if action=="level" else after==(action=="on")
                return {"id":item["id"],"on":after,"level":observed,"confirmed":confirmed}
            if op=="list" and not body:
                rows=[]
                for item in config["lights"]:
                    try:
                        port.light(item["node"],item["endpoint"])
                        rows.append({"id":item["id"],"dimming":item["dimming"]})
                    except Rejected:
                        continue
                return {"lights":rows}
            if op not in ("read","prepare") or set(body) != ({"id"} if op=="read" else {"id","request","action","level"}):
                raise Rejected("Invalid request")
            item=next((x for x in config["lights"] if x["id"]==body["id"]),None)
            if item is None:
                raise Rejected("Light not authorized")
            node,ep=item["node"],item["endpoint"]
            port.light(node,ep)
            before=port.on(node,ep)
            if op=="read":
                return {"id":item["id"],"on":before,"level":port.level(node,ep) if item["dimming"] and before else None,"confirmed":True}
            action,level=body["action"],body["level"]
            if action not in ("on","off","level") or (action=="level" and (not item["dimming"] or not before or type(level) is not int or not 1<=level<=254)) or (action!="level" and level is not None):
                raise Rejected("Command not allowed")
            secret_hash(body["request"])
            if self.load(token)!=config or len(self.leases)>=64:
                raise Rejected("Authorization changed or lease limit reached")
            lease=secrets.token_hex(32)
            self.leases[lease]={"expires":time.monotonic()+5,"config":config,"token":secret_hash(token),"body":dict(body)}
            return {"lease":lease,"expiresInSeconds":5}

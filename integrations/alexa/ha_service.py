"""Real HTTPS Home Assistant light adapter with RFC 7662 authorization and persistent reservations.
No default credentials, public ingress, account linking or cloud deployment is provided.
Configuration is supplied by the operator outside the source tree.
"""
from __future__ import annotations
import base64
import hashlib
import json
import math
import os
import re
import sqlite3
import ssl
import stat
import time
import urllib.error
import urllib.parse
import urllib.request
from contextlib import closing
from pathlib import Path
from smart_home import AccessDenied, Unavailable, handle

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self,*args,**kwargs):
        return None

def https_url(value, *, base=False):
    if not isinstance(value,str) or len(value)>2048 or any(c.isspace() or ord(c)<32 for c in value):
        raise ValueError("URL")
    u=urllib.parse.urlsplit(value)
    if u.scheme!="https" or not u.hostname or u.username or u.password or u.query or u.fragment:
        raise ValueError("HTTPS origin required")
    if base and u.path not in ("","/"):
        raise ValueError("HA base URL required")
    if not base and not u.path.startswith("/"):
        raise ValueError("introspection path required")
    if u.port is not None and not 1<=u.port<=65535:
        raise ValueError("port")
    return value.rstrip("/") if base else value

def secret(value):
    if not isinstance(value,str) or not 1<=len(value)<=8192 or any(ord(c)<33 or ord(c)>126 for c in value):
        raise ValueError("invalid secret")
    return value

def private_file(path):
    p=Path(path)
    if p.is_symlink() or not p.is_file() or stat.S_IMODE(p.stat().st_mode)&0o077:
        raise ValueError("private regular file required (0600)")
    return p

class HttpsJson:
    def __init__(self, ca_file=None):
        ctx=ssl.create_default_context(cafile=ca_file)
        self.opener=urllib.request.build_opener(urllib.request.ProxyHandler({}),NoRedirect(),urllib.request.HTTPSHandler(context=ctx))
    def request(self, url, *, method="GET", headers=None, body=None):
        req=urllib.request.Request(url,data=body,headers={"Accept":"application/json",**(headers or {})},method=method)
        with self.opener.open(req,timeout=5) as res:
            if not 200<=res.status<300: raise Unavailable()
            raw=res.read(65537)
            if len(raw)>65536: raise Unavailable()
            return json.loads(raw)

class ReservationStore:
    """At-most-once reservation across restarts and concurrent workers. Never evict old IDs."""
    def __init__(self, path):
        p=Path(path)
        if not p.parent.is_dir() or stat.S_IMODE(p.parent.stat().st_mode)&0o077:
            raise ValueError("private ledger directory (0700) required")
        if p.is_symlink(): raise ValueError("symlink")
        if not p.exists():
            try:
                fd=os.open(p,os.O_CREAT|os.O_EXCL|os.O_WRONLY,0o600)
                os.close(fd)
            except FileExistsError: pass
        self.path=private_file(p)
        with closing(sqlite3.connect(self.path,timeout=3)) as db, db:
            db.execute("PRAGMA synchronous=FULL")
            db.execute("CREATE TABLE IF NOT EXISTS reservations (digest TEXT PRIMARY KEY)")
    def reserve(self,subject,endpoint,message_id):
        digest=hashlib.sha256(json.dumps([subject,endpoint,message_id],separators=(",",":")).encode()).hexdigest()
        with closing(sqlite3.connect(self.path,timeout=3)) as db, db:
            db.execute("PRAGMA synchronous=FULL")
            db.execute("BEGIN IMMEDIATE")
            # Fail closed if storage quota is reached; no silent replay window.
            if db.execute("SELECT count(*) FROM reservations").fetchone()[0]>=100000:
                return False
            cursor=db.execute("INSERT OR IGNORE INTO reservations VALUES (?)",(digest,))
            return cursor.rowcount==1

class HomeAssistantLightService:
    def __init__(self, read_config, ledger_path, *, http=None, clock=time.time):
        self.read_config = read_config
        self.store=ReservationStore(ledger_path)
        self.clock=clock
        self.http=http or HttpsJson()
        self.subject=None
        self.token=None
        self.config=self._load()
    @classmethod
    def from_private_file(cls, config_path, ledger_path, **options):
        path = private_file(config_path)

        def read_config():
            current = private_file(path)
            if current.stat().st_size > 131072:
                raise ValueError("config size")
            return json.loads(current.read_text())

        return cls(read_config, ledger_path, **options)

    def _load(self):
        c = self.read_config()
        for k in ("issuer","audience","client_id","client_secret","ha_token"):
            secret(c[k])
        https_url(c["introspection_url"])
        https_url(c["ha_base"],base=True)
        if not isinstance(c["subjects"],dict) or len(c["subjects"])>100: raise ValueError("subjects")
        for subject, devices in c["subjects"].items():
            secret(subject)
            if not isinstance(devices,dict) or len(devices)>100: raise ValueError("devices")
            for endpoint,item in devices.items():
                if not re.fullmatch(r"[a-zA-Z0-9_-]{1,128}",endpoint): raise ValueError("endpoint")
                if not re.fullmatch(r"light\.[a-z0-9_]{1,80}",item["entity"]): raise ValueError("light only")
                if not isinstance(item["name"],str) or not 1<=len(item["name"])<=80: raise ValueError("name")
        return c
    def _authenticate(self, token):
        c=self._load()
        secret(token)
        basic=base64.b64encode((urllib.parse.quote_plus(c["client_id"])+":"+urllib.parse.quote_plus(c["client_secret"])).encode()).decode()
        body=urllib.parse.urlencode({"token":token,"token_type_hint":"access_token"}).encode()
        j=self.http.request(c["introspection_url"],method="POST",headers={"Authorization":"Basic "+basic,"Content-Type":"application/x-www-form-urlencoded"},body=body)
        aud=j.get("aud")
        scopes=j.get("scope")
        sub=j.get("sub")
        if j.get("active") is not True or j.get("iss")!=c["issuer"] or not (aud==c["audience"] or isinstance(aud,list) and c["audience"] in aud):
            raise AccessDenied()
        expires = j.get("exp")
        if type(expires) not in (int, float) or not math.isfinite(expires) or not self.clock() < expires or not isinstance(scopes, str) or "mmb:lights" not in scopes.split():
            raise AccessDenied()
        if not isinstance(sub,str) or sub not in c["subjects"]: raise AccessDenied()
        self.config=c
        return sub
    def authorize(self,token):
        self.subject=None;self.token=None
        self.subject=self._authenticate(token)
        self.token=token
        return self.subject
    def _recheck(self,subject):
        if self.token is None or subject!=self.subject or self._authenticate(self.token)!=subject:
            raise AccessDenied()
        return self.config["subjects"][subject]
    def lights(self,subject):
        return [(key,item["name"]) for key,item in self._recheck(subject).items()]
    def _entity(self,subject,endpoint):
        item=self._recheck(subject).get(endpoint)
        if item is None: raise AccessDenied()
        return item["entity"]
    def _ha(self,path,body=None):
        c=self.config
        return self.http.request(https_url(c["ha_base"],base=True)+path,method="GET" if body is None else "POST",
            headers={"Authorization":"Bearer "+c["ha_token"],"Content-Type":"application/json"},
            body=None if body is None else json.dumps(body,separators=(",",":")).encode())
    def read(self,subject,endpoint):
        entity=self._entity(subject,endpoint)
        j=self._ha("/api/states/"+entity)
        if not isinstance(j,dict) or j.get("entity_id")!=entity: return None
        return {"on":True,"off":False}.get(j.get("state"))
    def reserve(self,subject,endpoint,message_id):
        self._entity(subject,endpoint)
        return self.store.reserve(subject,endpoint,message_id)
    def set_power(self,subject,endpoint,on):
        entity=self._entity(subject,endpoint)
        if type(on) is not bool: return False
        result=self._ha("/api/services/light/"+("turn_on" if on else "turn_off"),{"entity_id":entity})
        # HA service response is not a state confirmation; handler performs independent readback.
        return isinstance(result,list)

def handle_configured(event,config_path,ledger_path):
    try:
        service=HomeAssistantLightService.from_private_file(config_path,ledger_path)
    except Exception:
        service=None
    return handle(event,service)

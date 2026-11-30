"""Private temporary virtual-duel rooms. Standard-library HTTPS; no accounts, chat or hardware."""
import argparse
import hashlib
import hmac
import json
import secrets
import ssl
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

class Rejected(Exception):
    pass

def digest(value):
    if not isinstance(value, str) or len(value) != 64 or any(c not in "0123456789abcdef" for c in value):
        raise Rejected()
    return hashlib.sha256(value.encode()).digest()

def token():
    return secrets.token_hex(32)

class Rooms:
    def __init__(self, owner_key, clock=time.monotonic):
        self.owner = digest(owner_key)
        self.clock = clock
        self.lock = threading.RLock()
        self.rooms = {}
    def handle(self, op, bearer, body):
        with self.lock:
            now = self.clock()
            self.rooms = {k:v for k,v in self.rooms.items() if v["expires"] > now}
            auth = digest(bearer)
            if op == "create":
                if body or not hmac.compare_digest(auth, self.owner) or len(self.rooms) >= 64:
                    raise Rejected()
                room, invite, host = token(), token(), token()
                self.rooms[room] = {"expires":now+300,"invite":digest(invite),"host":digest(host),"guest":None,
                    "life":[100,100],"shield":[False,False],"turn":0,"outcome":None,"events":set()}
                return {"room":room,"invite":invite,"token":host,"role":0}
            room = body.get("room")
            if not isinstance(room,str) or room not in self.rooms:
                raise Rejected()
            state = self.rooms[room]
            if op == "join":
                if set(body)!={"room"} or state["invite"] is None or not hmac.compare_digest(auth,state["invite"]):
                    raise Rejected()
                guest = token()
                state["invite"] = None
                state["guest"] = digest(guest)
                return {"room":room,"token":guest,"role":1}
            role = 0 if hmac.compare_digest(auth,state["host"]) else 1 if state["guest"] is not None and hmac.compare_digest(auth,state["guest"]) else -1
            if role < 0:
                raise Rejected()
            if op == "leave" and set(body)=={"room"}:
                del self.rooms[room]
                return {"closed":True}
            if op == "move":
                if set(body)!={"room","turn","event","move"} or state["guest"] is None or state["outcome"] is not None:
                    raise Rejected()
                turn, event, move = body["turn"],body["event"],body["move"]
                digest(event)
                if type(turn) is not int or turn!=state["turn"] or turn%2!=role or event in state["events"] or move not in ("ATTACK","DEFEND","REST"):
                    raise Rejected()
                state["events"].add(event)
                other=1-role
                if move=="ATTACK":
                    state["life"][other]=max(0,state["life"][other]-(8 if state["shield"][other] else 20))
                    state["shield"][other]=False
                elif move=="DEFEND":
                    state["shield"][role]=True
                else:
                    state["life"][role]=min(100,state["life"][role]+10)
                state["turn"]+=1
                a,b=state["life"]
                if a==0: state["outcome"]="SECOND_WINS"
                elif b==0: state["outcome"]="FIRST_WINS"
                elif state["turn"]>=20: state["outcome"]="FIRST_WINS" if a>b else "SECOND_WINS" if b>a else "DRAW"
            elif op!="state" or set(body)!={"room"}:
                raise Rejected()
            return {"room":room,"role":role,"joined":state["guest"] is not None,"turn":state["turn"],
                "life":list(state["life"]),"shield":list(state["shield"]),"outcome":state["outcome"]}

class Handler(BaseHTTPRequestHandler):
    protocol_version="HTTP/1.0"
    def log_message(self,*args):
        pass
    def setup(self):
        self.request.settimeout(5)
        super().setup()
    def reply(self,status,data):
        raw=json.dumps(data,separators=(",",":")).encode()
        self.send_response(status)
        self.send_header("Content-Type","application/json")
        self.send_header("Cache-Control","no-store")
        self.send_header("Connection","close")
        self.close_connection=True
        self.send_header("Content-Length",str(len(raw)))
        self.end_headers()
        self.wfile.write(raw)
        self.wfile.flush()
    def do_POST(self):
        try:
            op=self.path.removeprefix("/v1/")
            if self.path!="/v1/"+op or op not in ("create","join","state","move","leave"):
                raise Rejected()
            auth=self.headers.get("Authorization","")
            if not auth.startswith("Bearer ") or self.headers.get("Transfer-Encoding") or len(self.headers.get_all("Content-Length",[]))!=1:
                raise Rejected()
            size=int(self.headers["Content-Length"])
            if not 2<=size<=1024 or self.headers.get_content_type()!="application/json":
                raise Rejected()
            body=json.loads(self.rfile.read(size))
            if not isinstance(body,dict):
                raise Rejected()
            response=self.server.rooms.handle(op,auth[7:],body)
            self.reply(200,response)
        except (Rejected,ValueError,TypeError,KeyError):
            self.reply(403,{"error":"rejected"})
        except (OSError,TimeoutError):
            self.close_connection=True

class Server(ThreadingHTTPServer):
    daemon_threads=True
    def __init__(self,address,rooms,context):
        self.rooms=rooms
        self.context=context
        self.slots=threading.BoundedSemaphore(16)
        super().__init__(address,Handler)
    def process_request(self,request,address):
        if not self.slots.acquire(blocking=False):
            self.shutdown_request(request)
            return
        try: super().process_request(request,address)
        except BaseException:
            self.slots.release()
            raise
    def process_request_thread(self,request,address):
        try:
            request.settimeout(5)
            with self.context.wrap_socket(request,server_side=True) as secure:
                super().process_request_thread(secure,address)
        except (OSError,ssl.SSLError):
            self.shutdown_request(request)
        finally:
            self.slots.release()

def serve():
    p=argparse.ArgumentParser()
    p.add_argument("--host",default="127.0.0.1")
    p.add_argument("--port",type=int,default=8443)
    p.add_argument("--cert",required=True)
    p.add_argument("--key",required=True)
    p.add_argument("--owner-key-file",required=True)
    args=p.parse_args()
    key=Path(args.owner_key_file)
    if key.stat().st_mode & 0o077:
        raise SystemExit("owner key file must be private")
    rooms=Rooms(key.read_text().strip())
    tls=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version=ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(args.cert,args.key)
    with Server((args.host,args.port),rooms,tls) as server:
        server.serve_forever()
if __name__=="__main__":
    serve()

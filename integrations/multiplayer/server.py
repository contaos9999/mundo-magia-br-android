"""Private virtual-duel rooms and an optional private league on standard-library HTTPS."""
import argparse
import hashlib
import hmac
import json
import secrets
import socket
import ssl
import sqlite3
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from ranking import League, LeagueRejected

class Rejected(Exception):
    pass

def digest(value):
    if not isinstance(value, str) or len(value) != 64 or any(c not in "0123456789abcdef" for c in value):
        raise Rejected()
    return hashlib.sha256(value.encode()).digest()

def token():
    return secrets.token_hex(32)

class Rooms:
    def __init__(self, owner_key, clock=time.monotonic, league=None):
        self.owner = digest(owner_key)
        self.league = league
        self.clock = clock
        self.lock = threading.RLock()
        self.rooms = {}
    def member(self, body):
        if "rankingKey" not in body:
            return None
        if self.league is None:
            raise Rejected()
        return self.league.authenticate(digest(body["rankingKey"]))

    def handle(self, op, bearer, body):
        with self.lock:
            now = self.clock()
            self.rooms = {k:v for k,v in self.rooms.items() if v["expires"] > now}
            auth = digest(bearer)
            if op == "ranking":
                if body or self.league is None:
                    raise Rejected()
                return self.league.standing(auth)
            if op == "create":
                if set(body) - {"rankingKey"} or not hmac.compare_digest(auth, self.owner) or len(self.rooms) >= 64:
                    raise Rejected()
                member = self.member(body)
                room, invite, host = token(), token(), token()
                self.rooms[room] = {"expires":now+300,"invite":digest(invite),"host":digest(host),"guest":None,
                    "life":[100,100],"shield":[False,False],"turn":0,"outcome":None,"events":set(),
                    "host_member":member,"guest_member":None}
                return {"room":room,"invite":invite,"token":host,"role":0}
            room = body.get("room")
            if not isinstance(room,str) or room not in self.rooms:
                raise Rejected()
            state = self.rooms[room]
            if op == "join":
                if set(body) - {"room", "rankingKey"} or state["invite"] is None or not hmac.compare_digest(auth,state["invite"]):
                    raise Rejected()
                member = self.member(body)
                host_member = state["host_member"]
                if (host_member is None) != (member is None):
                    raise Rejected()
                if member is not None:
                    if host_member[0] == member[0]:
                        raise Rejected()
                    self.league.validate(host_member, member)
                guest = token()
                state["invite"] = None
                state["guest"] = digest(guest)
                state["guest_member"] = member
                return {"room":room,"token":guest,"role":1}
            role = 0 if hmac.compare_digest(auth,state["host"]) else 1 if state["guest"] is not None and hmac.compare_digest(auth,state["guest"]) else -1
            if role < 0:
                raise Rejected()
            if op == "leave" and set(body)=={"room"}:
                del self.rooms[room]
                return {"closed":True}
            if state["host_member"] is not None:
                current_members = [m for m in (state["host_member"], state["guest_member"]) if m is not None]
                self.league.validate(*current_members)
            if op == "move":
                if set(body)!={"room","turn","event","move"} or state["guest"] is None or state["outcome"] is not None:
                    raise Rejected()
                turn, event, move = body["turn"],body["event"],body["move"]
                digest(event)
                if type(turn) is not int or turn!=state["turn"] or turn%2!=role or event in state["events"] or move not in ("ATTACK","DEFEND","REST"):
                    raise Rejected()
                life = state["life"].copy()
                shield = state["shield"].copy()
                other = 1 - role
                if move == "ATTACK":
                    life[other] = max(0, life[other] - (8 if shield[other] else 20))
                    shield[other] = False
                elif move == "DEFEND":
                    shield[role] = True
                else:
                    life[role] = min(100, life[role] + 10)
                first, second = life
                next_turn = turn + 1
                outcome = None
                if first == 0:
                    outcome = "SECOND_WINS"
                elif second == 0:
                    outcome = "FIRST_WINS"
                elif next_turn == 20:
                    outcome = "FIRST_WINS" if first > second else "SECOND_WINS" if second > first else "DRAW"
                if outcome is not None and state["host_member"] is not None:
                    self.league.record(room, state["host_member"], state["guest_member"], outcome)
                state["events"].add(event)
                state.update(life=life, shield=shield, turn=next_turn, outcome=outcome)
            elif op!="state" or set(body)!={"room"}:
                raise Rejected()
            return {"room":room,"role":role,"joined":state["guest"] is not None,"turn":state["turn"],
                "life":list(state["life"]),"shield":list(state["shield"]),"outcome":state["outcome"]}

class Handler(BaseHTTPRequestHandler):
    protocol_version="HTTP/1.0"
    def log_message(self,*args):
        pass
    def version_string(self):
        return "mmb"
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
            if self.path!="/v1/"+op or op not in ("create","join","state","move","leave","ranking"):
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
        except (Rejected,LeagueRejected,ValueError,TypeError,KeyError,RecursionError):
            self.reply(403,{"error":"rejected"})
        except sqlite3.Error:
            self.reply(503, {"error": "unavailable"})
        except (OSError,TimeoutError):
            self.close_connection=True

def end_connection(connection):
    try: socket.socket.shutdown(connection,socket.SHUT_RDWR)
    except OSError: pass

class Server(ThreadingHTTPServer):
    daemon_threads=True
    # Whole life of one connection. The socket timeout alone starts again at every byte received,
    # so sixteen slow clients could hold all the slots for as long as they wanted.
    lifetime=15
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
            with self.context.wrap_socket(request,server_side=True,do_handshake_on_connect=False) as secure:
                # The plain shutdown wakes whoever is waiting without touching the TLS state of the other thread.
                limit=threading.Timer(self.lifetime,end_connection,(secure,))
                limit.daemon=True
                limit.start()
                try:
                    secure.do_handshake()
                    super().process_request_thread(secure,address)
                finally:
                    limit.cancel()
        except (OSError,ssl.SSLError):
            self.shutdown_request(request)
        finally:
            self.slots.release()
    def handle_error(self,request,client_address):
        pass

def serve():
    p=argparse.ArgumentParser()
    p.add_argument("--host",default="127.0.0.1")
    p.add_argument("--port",type=int,default=8443)
    p.add_argument("--cert",required=True)
    p.add_argument("--key",required=True)
    p.add_argument("--owner-key-file",required=True)
    p.add_argument("--league-directory")
    args=p.parse_args()
    key=Path(args.owner_key_file)
    if key.stat().st_mode & 0o077:
        raise SystemExit("owner key file must be private")
    league = League(args.league_directory) if args.league_directory else None
    rooms = Rooms(key.read_text().strip(), league=league)
    tls=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    tls.minimum_version=ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(args.cert,args.key)
    with Server((args.host,args.port),rooms,tls) as server:
        server.serve_forever()
if __name__=="__main__":
    serve()

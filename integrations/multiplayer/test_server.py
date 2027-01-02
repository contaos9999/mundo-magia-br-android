import unittest,ssl,socket,tempfile,subprocess,threading,time,json,urllib.request,urllib.error
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from unittest.mock import patch
from ranking import League, LeagueRejected
from server import Rooms,Rejected,Server,token,digest
def drip(port,cert,stage):
    """Connects and sends one byte at a time; returns how long the server put up with it."""
    began=time.monotonic()
    raw=socket.create_connection(("127.0.0.1",port),timeout=5)
    try:
        line=raw if stage=="handshake" else ssl.create_default_context(cafile=cert).wrap_socket(raw,server_hostname="localhost")
        data=b"\x16\x03\x01\x02\x00"+b"\x01"*400 if stage=="handshake" else b"POST /v1/list HTTP/1.1\r\nX-Slow: "+b"a"*400
        with line:
            line.settimeout(.1)
            for n in range(len(data)):
                line.sendall(data[n:n+1])
                try:
                    if line.recv(1)==b"":break
                except TimeoutError:pass
    except OSError:pass
    finally:raw.close()
    return time.monotonic()-began

class PrivateRoomTest(unittest.TestCase):
    def test_auth_invite_turn_replay_expiration_and_leave(self):
        now=[1]
        owner=token()
        rooms=Rooms(owner,lambda:now[0])
        with self.assertRaises(Rejected): rooms.handle("create",token(),{})
        host=rooms.handle("create",owner,{})
        room=host["room"]; body={"room":room}
        guest=rooms.handle("join",host["invite"],body)
        with self.assertRaises(Rejected): rooms.handle("join",host["invite"],body)
        with self.assertRaises(Rejected): rooms.handle("state",token(),body)
        move={**body,"turn":0,"event":token(),"move":"ATTACK"}
        with self.assertRaises(Rejected): rooms.handle("move",guest["token"],move)
        state=rooms.handle("move",host["token"],move)
        self.assertEqual([100,80],state["life"])
        with self.assertRaises(Rejected): rooms.handle("move",host["token"],move)
        self.assertEqual(state["life"],rooms.handle("state",guest["token"],body)["life"])
        rooms.handle("leave",guest["token"],body)
        with self.assertRaises(Rejected): rooms.handle("state",host["token"],body)
        host=rooms.handle("create",owner,{})
        now[0]+=301
        with self.assertRaises(Rejected): rooms.handle("state",host["token"],{"room":host["room"]})
    def test_rank_is_authoritative_persistent_and_revocable(self):
        with tempfile.TemporaryDirectory() as directory:
            roster = Path(directory) / "players.json"
            owner, first, second, bystander = (token() for _ in range(4))

            def configure(**players):
                roster.write_text(json.dumps({name: digest(credential).hex() for name, credential in players.items()}))
                roster.chmod(0o600)

            configure(first=first, second=second, bystander=bystander)
            rooms = Rooms(owner, league=League(directory))
            self.assertEqual({"played": 0, "points": 0, "position": None}, rooms.handle("ranking", first, {}))
            host = rooms.handle("create", owner, {"rankingKey": first})
            room = {"room": host["room"]}
            with self.assertRaises(Rejected):
                rooms.handle("join", host["invite"], {**room, "rankingKey": first})
            with self.assertRaises(Rejected):
                rooms.handle("join", host["invite"], room)
            guest = rooms.handle("join", host["invite"], {**room, "rankingKey": second})
            with self.assertRaises(Rejected):
                rooms.handle("ranking", first, {"player": "second"})
            with self.assertRaises(LeagueRejected):
                rooms.handle("ranking", guest["token"], {})
            for turn in range(9):
                bearer = host["token"] if turn % 2 == 0 else guest["token"]
                move = {**room, "turn": turn, "event": token(), "move": "ATTACK" if turn % 2 == 0 else "DEFEND"}
                result = rooms.handle("move", bearer, move)
                with self.assertRaises(Rejected):
                    rooms.handle("move", bearer, move)
            # A defender absorbs all but the first strike; continue to the score limit.
            for turn in range(9, 20):
                bearer = host["token"] if turn % 2 == 0 else guest["token"]
                move = {**room, "turn": turn, "event": token(), "move": "REST" if turn % 2 == 0 else "DEFEND"}
                result = rooms.handle("move", bearer, move)
            self.assertEqual("FIRST_WINS", result["outcome"])
            rooms.handle("leave", guest["token"], room)
            restarted = Rooms(owner, league=League(directory))
            self.assertEqual({"played": 1, "points": 3, "position": 1}, restarted.handle("ranking", first, {}))
            self.assertEqual({"played": 1, "points": 0, "position": 2}, restarted.handle("ranking", second, {}))
            self.assertEqual({"played": 0, "points": 0, "position": None}, restarted.handle("ranking", bystander, {}))

            next_host = restarted.handle("create", owner, {"rankingKey": first})
            next_room = {"room": next_host["room"]}
            replacement = token()
            configure(first=replacement, second=second, bystander=bystander)
            with self.assertRaises(LeagueRejected):
                restarted.handle("state", next_host["token"], next_room)
            with self.assertRaises(LeagueRejected):
                restarted.handle("ranking", first, {})
            self.assertEqual(3, restarted.handle("ranking", replacement, {})["points"])
            self.assertEqual({"closed": True}, restarted.handle("leave", next_host["token"], next_room))

            league = League(directory)
            with self.assertRaises(LeagueRejected):
                league.erase_revoked_member("first")
            configure(second=second, bystander=bystander)
            league.erase_revoked_member("first")
            self.assertEqual({"played": 1, "points": 0, "position": 1}, restarted.handle("ranking", second, {}))
            configure(first=replacement, second=second, bystander=bystander)
            self.assertEqual({"played": 0, "points": 0, "position": None}, restarted.handle("ranking", replacement, {}))

    def test_real_tls_two_authenticated_clients(self):
        with tempfile.TemporaryDirectory() as tmp:
            key=Path(tmp)/"key";cert=Path(tmp)/"cert"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1","-subj","/CN=localhost","-addext","subjectAltName=DNS:localhost","-keyout",str(key),"-out",str(cert)],check=True,capture_output=True)
            ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key)
            owner=token();server=Server(("127.0.0.1",0),Rooms(owner),ctx)
            worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
            try:
                client=ssl.create_default_context(cafile=str(cert))
                def post(op,bearer,body,context=client):
                    req=urllib.request.Request(f"https://localhost:{server.server_port}/v1/{op}",data=json.dumps(body).encode(),headers={"Content-Type":"application/json","Authorization":"Bearer "+bearer})
                    with urllib.request.urlopen(req,context=context,timeout=3) as reply:
                        self.assertEqual("close",reply.headers.get("Connection"))
                        return json.load(reply)
                host=post("create",owner,{})
                room = {"room": host["room"]}
                other = post("create", owner, {})
                with self.assertRaises(urllib.error.HTTPError):
                    post("join", host["invite"], {"room": other["room"]})

                def race(op, bearer, payload):
                    start = threading.Barrier(2)
                    def attempt():
                        start.wait(timeout=3)
                        try:
                            return post(op, bearer, payload)
                        except urllib.error.HTTPError as error:
                            with error:
                                self.assertEqual(403, error.code)
                            return None
                    with ThreadPoolExecutor(2) as clients:
                        attempts = [clients.submit(attempt), clients.submit(attempt)]
                        results = [future.result(timeout=5) for future in attempts]
                    self.assertEqual(1, sum(result is not None for result in results))
                    return next(result for result in results if result is not None)

                guest = race("join", host["invite"], room)
                with self.assertRaises(urllib.error.HTTPError):
                    post("state", guest["token"], {"room": other["room"]})
                body = {**room, "event": token(), "turn": 0, "move": "ATTACK"}
                self.assertEqual([100, 80], race("move", host["token"], body)["life"])
                self.assertEqual(1,post("state",guest["token"],{"room":host["room"]})["turn"])
                with self.assertRaises(urllib.error.HTTPError):post("move",host["token"],body)
                with self.assertRaises(urllib.error.URLError):post("state",guest["token"],{"room":host["room"]},ssl.create_default_context())
            finally:server.shutdown();server.server_close();worker.join(3)

    def test_slow_clients_cannot_hold_the_rooms(self):
        with tempfile.TemporaryDirectory() as tmp:
            key=Path(tmp)/"key";cert=Path(tmp)/"cert"
            subprocess.run(["openssl","req","-x509","-newkey","rsa:2048","-nodes","-days","1","-subj","/CN=localhost","-addext","subjectAltName=DNS:localhost","-keyout",str(key),"-out",str(cert)],check=True,capture_output=True)
            ctx=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);ctx.load_cert_chain(cert,key)
            owner=token();server=Server(("127.0.0.1",0),Rooms(owner),ctx);server.lifetime=1
            worker=threading.Thread(target=server.serve_forever,daemon=True);worker.start()
            client=ssl.create_default_context(cafile=str(cert))
            def create():
                req=urllib.request.Request(f"https://localhost:{server.server_port}/v1/create",data=b"{}",headers={"Content-Type":"application/json","Authorization":"Bearer "+owner})
                with urllib.request.urlopen(req,context=client,timeout=3) as reply:
                    self.assertNotIn("Python",reply.headers.get("Server"))
                    return json.load(reply)
            try:
                with ThreadPoolExecutor(16) as clients:
                    kept=list(clients.map(lambda n:drip(server.server_port,str(cert),"handshake" if n%2 else "request"),range(16)))
                self.assertLess(max(kept),4)
                # All the places are free again.
                for _ in range(50):
                    if server.slots._value==16:break
                    time.sleep(.05)
                self.assertEqual(16,server.slots._value)
                self.assertIn("room",create())
                with patch("server.json.loads",side_effect=RecursionError),self.assertRaises(urllib.error.HTTPError) as refused:create()
                with refused.exception as answer:self.assertEqual(403,answer.code)
            finally:server.shutdown();server.server_close();worker.join(3)
if __name__=="__main__":unittest.main()

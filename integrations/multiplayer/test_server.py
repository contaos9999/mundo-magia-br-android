import unittest,ssl,tempfile,subprocess,threading,json,urllib.request,urllib.error
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from server import Rooms,Rejected,Server,token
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
if __name__=="__main__":unittest.main()

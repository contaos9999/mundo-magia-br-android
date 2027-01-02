"""Run only inside an authorized network; no remote commissioning endpoint."""
import argparse
import json
import os
import socket
import ssl
import threading
from http.server import HTTPServer,BaseHTTPRequestHandler
from controller import Controller,Rejected

class Handler(BaseHTTPRequestHandler):
    def setup(self):
        self.request.settimeout(5)
        super().setup()
    def log_message(self,*args):
        pass
    def version_string(self):
        return "mmb"
    def do_POST(self):
        try:
            if self.path not in ("/v1/list","/v1/read","/v1/prepare","/v1/set") or self.headers.get("Transfer-Encoding") or len(self.headers.get_all("Content-Length",[]))!=1:
                raise Rejected()
            auth=self.headers.get("Authorization","")
            if not auth.startswith("Bearer ") or self.headers.get_content_type()!="application/json":
                raise Rejected()
            n=int(self.headers["Content-Length"])
            if not 2<=n<=1024:
                raise Rejected()
            raw=self.rfile.read(n)
            # Everything arrived: from here on the time belongs to the native commands.
            self.server.arrived()
            body=json.loads(raw)
            if not isinstance(body,dict):raise Rejected()
            payload=self.server.controller.handle(self.path[4:],auth[7:],body)
            code=200
        except (Rejected,ValueError,KeyError,TypeError,OSError,RecursionError):
            payload={"error":"rejected-or-unconfirmed"};code=403
        raw=json.dumps(payload).encode()
        try:
            self.send_response(code);self.send_header("Content-Type","application/json");self.send_header("Cache-Control","no-store")
            self.send_header("Content-Length",str(len(raw)));self.end_headers();self.wfile.write(raw)
        except OSError:pass

def end_connection(connection):
    try:socket.socket.shutdown(connection,socket.SHUT_RDWR)
    except OSError:pass

class Server(HTTPServer):
    # Handshake and request together. One client is served at a time and the socket timeout alone
    # starts again at every byte received, so a slow client could keep the house waiting.
    patience=10
    def __init__(self,address,controller,tls):
        self.controller=controller;self.tls=tls;self.limit=None
        super().__init__(address,Handler)
    def get_request(self):
        raw,addr=super().get_request()
        raw.settimeout(5)
        try:secure=self.tls.wrap_socket(raw,server_side=True,do_handshake_on_connect=False)
        except OSError:raw.close();raise
        self.limit=threading.Timer(self.patience,end_connection,(secure,))
        self.limit.daemon=True;self.limit.start()
        try:secure.do_handshake()
        except OSError:self.arrived();secure.close();raise
        return secure,addr
    def arrived(self):
        if self.limit is not None:self.limit.cancel();self.limit=None
    def shutdown_request(self,request):
        self.arrived();super().shutdown_request(request)
    def handle_error(self,request,client_address):
        pass
def main():
    os.umask(0o077)
    p=argparse.ArgumentParser()
    p.add_argument("--config",required=True);p.add_argument("--cert",required=True);p.add_argument("--key",required=True)
    p.add_argument("--host",default="127.0.0.1");p.add_argument("--port",type=int,default=8443)
    args=p.parse_args()
    tls=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER);tls.minimum_version=ssl.TLSVersion.TLSv1_2
    tls.load_cert_chain(args.cert,args.key)
    with Server((args.host,args.port),Controller(args.config),tls) as server:
        server.serve_forever()
if __name__=="__main__":main()

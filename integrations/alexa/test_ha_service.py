import concurrent.futures
import json
import os
import tempfile
import unittest
from pathlib import Path
from ha_service import HomeAssistantLightService, ReservationStore
from smart_home import handle
from test_smart_home import request

class HttpFixture:
    def __init__(self):
        self.on=False;self.writes=0;self.active=True;self.scope="mmb:lights";self.sub="parent";self.aud="skill";self.exp=1000
    def request(self,url,*,method="GET",headers=None,body=None):
        if url=="https://issuer.example/introspect":
            return {"active":self.active,"iss":"https://issuer.example","aud":self.aud,"sub":self.sub,"scope":self.scope,"exp":self.exp}
        assert headers["Authorization"]=="Bearer ha-secret"
        if url=="https://ha.example/api/states/light.room":
            return {"entity_id":"light.room","state":"on" if self.on else "off"}
        assert method=="POST" and json.loads(body)=={"entity_id":"light.room"}
        assert url in ("https://ha.example/api/services/light/turn_on","https://ha.example/api/services/light/turn_off")
        self.writes+=1;self.on=url.endswith("turn_on");return []

class ProviderTest(unittest.TestCase):
    def setUp(self):
        self.temp=tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.config=Path(self.temp.name)/"config.json"
        self.ledger=Path(self.temp.name)/"ledger.db"
        self.data={"issuer":"https://issuer.example","audience":"skill","client_id":"app","client_secret":"secret",
          "introspection_url":"https://issuer.example/introspect","ha_base":"https://ha.example","ha_token":"ha-secret",
          "subjects":{"parent":{"fixture-light":{"entity":"light.room","name":"Sala"}}}}
        self.write()
        self.http=HttpFixture()
    def write(self):
        self.config.write_text(json.dumps(self.data))
        self.config.chmod(0o600)
    def provider(self):
        return HomeAssistantLightService.from_private_file(self.config,self.ledger,http=self.http,clock=lambda:100)
    def test_authorization_readback_and_replay_after_restart(self):
        event=request("Alexa.PowerController","TurnOn")
        self.assertEqual(handle(event,self.provider())["context"]["properties"][0]["value"],"ON")
        self.assertEqual(handle(event,self.provider())["event"]["payload"]["type"],"ENDPOINT_UNREACHABLE")
        self.assertEqual(self.http.writes,1)
    def test_revocation_scope_expiry_and_cross_subject(self):
        for attr,value in (("active",False),("scope","other"),("sub","other"),("aud","other"),("exp",99)):
            old=getattr(self.http,attr);setattr(self.http,attr,value)
            self.assertEqual(handle(request("Alexa.PowerController","TurnOn"),self.provider())["event"]["payload"]["type"],"INVALID_AUTHORIZATION_CREDENTIAL")
            setattr(self.http,attr,old)
        svc=self.provider();svc.authorize("fixture-token")
        self.data["subjects"]["parent"]={};self.write()
        with self.assertRaises(Exception): svc.set_power("parent","fixture-light",True)
        self.assertEqual(self.http.writes,0)
    def test_concurrent_reservation_only_one_wins(self):
        store=ReservationStore(self.ledger)
        with concurrent.futures.ThreadPoolExecutor(max_workers=8) as pool:
            results=list(pool.map(lambda _:store.reserve("p","e","same"),range(24)))
        self.assertEqual(sum(results),1)
    def test_no_switch_or_insecure_config(self):
        self.data["subjects"]["parent"]["fixture-light"]["entity"]="switch.critical";self.write()
        with self.assertRaises(ValueError):self.provider()
        self.data["subjects"]["parent"]["fixture-light"]["entity"]="light.room"
        self.data["ha_base"]="http://ha.example";self.write()
        with self.assertRaises(ValueError):self.provider()
        self.config.chmod(0o644)
        with self.assertRaises(ValueError):self.provider()

if __name__=="__main__":unittest.main()

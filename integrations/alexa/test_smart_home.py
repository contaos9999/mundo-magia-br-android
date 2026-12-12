import unittest
from smart_home import handle, AccessDenied

class Fixture:
    """Fixture only: no persistent reservation, authorization server or real light."""
    def __init__(self): self.value=False;self.calls=0;self.used=set();self.available=True
    def authorize(self, token):
        if token!="fixture-token": raise AccessDenied()
        return "fixture-parent"
    def lights(self, subject): return [("fixture-light","Luz de teste")]
    def read(self, subject, endpoint): return self.value if self.available else None
    def reserve(self,subject,endpoint,message_id):
        key=(subject,endpoint,message_id)
        if key in self.used: return False
        self.used.add(key);return True
    def set_power(self,subject,endpoint,on): self.calls+=1;self.value=on;return True

def request(ns,name,token="fixture-token",endpoint="fixture-light",mid="request-1"):
    return {"directive":{"header":{"namespace":ns,"name":name,"payloadVersion":"3","messageId":mid,"correlationToken":"fixture-correlation"},
        "endpoint":{"endpointId":endpoint,"scope":{"type":"BearerToken","token":token}},"payload":{"scope":{"type":"BearerToken","token":token}}}}

class AlexaContractTest(unittest.TestCase):
    def test_discovery_and_report(self):
        svc=Fixture()
        result=handle(request("Alexa.Discovery","Discover"),svc)
        self.assertEqual(result["event"]["payload"]["endpoints"][0]["endpointId"],"fixture-light")
        state=handle(request("Alexa","ReportState"),svc)
        self.assertEqual(state["context"]["properties"][0]["value"],"OFF")
    def test_auth_scope_replay_and_readback(self):
        svc=Fixture()
        for token,endpoint,error in [("bad","fixture-light","INVALID_AUTHORIZATION_CREDENTIAL"),("fixture-token","other","NO_SUCH_ENDPOINT")]:
            self.assertEqual(handle(request("Alexa.PowerController","TurnOn",token,endpoint),svc)["event"]["payload"]["type"],error)
        self.assertEqual(svc.calls,0)
        event=request("Alexa.PowerController","TurnOn")
        self.assertEqual(handle(event,svc)["context"]["properties"][0]["value"],"ON")
        self.assertEqual(handle(event,svc)["event"]["payload"]["type"],"ENDPOINT_UNREACHABLE")
        self.assertEqual(svc.calls,1)
        svc.available=False
        self.assertEqual(handle(request("Alexa.PowerController","TurnOff",mid="next"),svc)["event"]["payload"]["type"],"ENDPOINT_UNREACHABLE")
        self.assertEqual(svc.calls,1)
    def test_no_provider_fails_closed(self):
        self.assertEqual(handle(request("Alexa.PowerController","TurnOn"),None)["event"]["payload"]["type"],"ENDPOINT_UNREACHABLE")

if __name__=="__main__": unittest.main()

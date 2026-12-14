"""Alexa Smart Home v3 protocol handler. No cloud deployment or implicit authorization.
The service implementation MUST validate OAuth tokens, enforce subject-scoped device access,
and implement durable, atomic command reservations. No default or fake live provider.
"""
from datetime import datetime, timezone
from uuid import uuid4
from typing import Protocol

class AccessDenied(Exception): pass
class Unavailable(Exception): pass

class LightService(Protocol):
    def authorize(self, token: str) -> str: ...
    def lights(self, subject: str) -> list[tuple[str,str]]: ...
    def read(self, subject: str, endpoint: str) -> bool | None: ...
    def reserve(self, subject: str, endpoint: str, message_id: str) -> bool: ...
    def set_power(self, subject: str, endpoint: str, on: bool) -> bool: ...

def header(namespace, name, correlation=None):
    value={"namespace":namespace,"name":name,"payloadVersion":"3","messageId":str(uuid4())}
    if correlation: value["correlationToken"]=correlation
    return value

def response(h, payload, endpoint=None, properties=None):
    event={"header":h,"payload":payload}
    if endpoint: event["endpoint"]={"endpointId":endpoint}
    result={"event":event}
    if properties is not None: result["context"]={"properties":properties}
    return result

def error(kind, correlation=None, endpoint=None):
    return response(header("Alexa","ErrorResponse",correlation),{"type":kind,"message":"Request not confirmed."},endpoint)

def properties(value):
    return [{"namespace":"Alexa.PowerController","name":"powerState","value":"ON" if value else "OFF",
             "timeOfSample":datetime.now(timezone.utc).isoformat(timespec="milliseconds").replace("+00:00","Z"),"uncertaintyInMilliseconds":1000}]

def capability(name):
    return {"type":"AlexaInterface","interface":name,"version":"3"}

def descriptor(endpoint,name):
    return {"endpointId":endpoint,"manufacturerName":"Mundo Magia BR","friendlyName":name,
            "description":"Iluminação autorizada","displayCategories":["LIGHT"],"cookie":{},
            "capabilities":[capability("Alexa"),{**capability("Alexa.PowerController"),
            "properties":{"supported":[{"name":"powerState"}],"proactivelyReported":False,"retrievable":True}}]}

def handle(event, service:LightService|None):
    correlation=None
    endpoint=None
    try:
        d=event["directive"];h=d["header"];ns=h["namespace"];name=h["name"];mid=h["messageId"]
        if h["payloadVersion"]!="3" or not isinstance(mid,str) or not 1<=len(mid)<=128: return error("INVALID_DIRECTIVE")
        correlation=h.get("correlationToken")
        discovery=(ns,name)==("Alexa.Discovery","Discover")
        if discovery:
            scope=d["payload"]["scope"]
        else:
            ep=d["endpoint"];endpoint=ep["endpointId"];scope=ep["scope"]
            if not isinstance(endpoint,str) or not 1<=len(endpoint)<=128 or not isinstance(correlation,str) or not correlation:
                return error("INVALID_DIRECTIVE")
        if scope["type"]!="BearerToken" or not isinstance(scope["token"],str) or not 1<=len(scope["token"])<=8192:
            return error("INVALID_AUTHORIZATION_CREDENTIAL",correlation,endpoint)
        if service is None: return error("ENDPOINT_UNREACHABLE",correlation,endpoint)
        subject=service.authorize(scope["token"])
        if not isinstance(subject,str) or not subject: raise AccessDenied()
        devices=service.lights(subject)
        if len(devices)>100 or len({i for i,_ in devices})!=len(devices): raise Unavailable()
        if discovery:
            return response(header("Alexa.Discovery","Discover.Response"),{"endpoints":[descriptor(i,n) for i,n in devices]})
        if endpoint not in {i for i,_ in devices}: return error("NO_SUCH_ENDPOINT",correlation,endpoint)
        if (ns,name)==("Alexa","ReportState"):
            current=service.read(subject,endpoint)
            if type(current) is not bool: raise Unavailable()
            return response(header("Alexa","StateReport",correlation),{},endpoint,properties(current))
        if ns!="Alexa.PowerController" or name not in ("TurnOn","TurnOff"):
            return error("INVALID_DIRECTIVE",correlation,endpoint)
        wanted=name=="TurnOn"
        # Reserve before dispatch; duplicate/uncertain writes are never replayed.
        if not service.reserve(subject,endpoint,mid):
            return error("ENDPOINT_UNREACHABLE",correlation,endpoint)
        current=service.read(subject,endpoint)
        if type(current) is not bool: raise Unavailable()
        if current!=wanted and service.set_power(subject,endpoint,wanted) is not True: raise Unavailable()
        confirmed=service.read(subject,endpoint)
        if confirmed is not wanted: raise Unavailable()
        return response(header("Alexa","Response",correlation),{},endpoint,properties(confirmed))
    except AccessDenied:
        return error("INVALID_AUTHORIZATION_CREDENTIAL",correlation,endpoint)
    except (KeyError,TypeError,ValueError):
        return error("INVALID_DIRECTIVE",correlation,endpoint)
    except Exception:
        return error("ENDPOINT_UNREACHABLE",correlation,endpoint)

"""Byte/log fixtures only. Real approved recordings and APKs are never fixtures."""
import copy
import io
import json
import tempfile
import unittest
import zipfile
from pathlib import Path
import import_authorized_narration_delta as intake
from run_catalogue62_private_lab import parse,PAIR

class GuardTest(unittest.TestCase):
    def setUp(self):
        self.key=intake.sha(b"text fixture")
        self.raw=b"OggS-fixture-only-not-audio"
        self.current={self.key:{"text":"text fixture","ids":["guide:test"]}}
        self.meta={"authorization":"fixture-not-real-approval","locale":"pt-BR","clips":{self.key:{"text":"text fixture","sha256":intake.sha(self.raw),"reviewed":True,"rightsConfirmed":True,"origin":"fixture"}}}
    def pack(self,meta=None,extra=False,raw=None):
        b=io.BytesIO()
        with zipfile.ZipFile(b,"w") as z:
            z.writestr("approval.json",json.dumps(self.meta if meta is None else meta))
            z.writestr("editorial/"+self.key+".ogg",self.raw if raw is None else raw)
            if extra:z.writestr("other.ogg",b"bad")
        return zipfile.ZipFile(b)
    def accept(self,z,approval=None,forbidden=None):
        return intake.authorized(z,self.current,[self.key],approval or self.meta["authorization"],forbidden or set(),inspect=lambda _:0.5)
    def test_valid_contract_fixture(self):
        self.assertEqual(self.accept(self.pack())[self.key][0],self.raw)
    def test_refuses_wrong_authorization(self):
        with self.assertRaises(ValueError):self.accept(self.pack(),"wrong")
    def test_refuses_unreviewed_or_unlicensed_or_wrong_text(self):
        for key,value in (("reviewed",False),("rightsConfirmed",False),("text","other")):
            bad=copy.deepcopy(self.meta);bad["clips"][self.key][key]=value
            with self.assertRaises(ValueError):self.accept(self.pack(bad))
    def test_refuses_extra_duplicate_or_tampered(self):
        for z,forbidden in ((self.pack(extra=True),None),(self.pack(),{intake.sha(self.raw)}),(self.pack(raw=b"OggS-bad"),None)):
            with self.assertRaises(ValueError):self.accept(z,forbidden=forbidden)
    def test_refuses_incomplete_output(self):
        with tempfile.TemporaryDirectory() as p:
            out=Path(p)/"out"
            with self.assertRaises(ValueError):intake.assemble(None,{},self.current,[],{},out,"fixture","fixture")
            self.assertFalse(out.exists())
    def test_refuses_changed_inventory(self):
        with tempfile.TemporaryDirectory() as p:
            path=Path(p)/"source.tsv";path.write_bytes(b"invalid")
            with self.assertRaises(ValueError):intake.inventory(path)

class ReceiptTest(unittest.TestCase):
    ids={"id_"+chr(97+i//26)+chr(97+i%26) for i in range(62)}
    def logs(self,request=60):
        return "\n".join(f"spell_id={i} request_ms={request} media_progress_ms={request+20} completed=true" for i in sorted(self.ids))+"\n"+PAIR
    def test_proxy_pass_never_claims_acoustic_onset_or_certificate(self):
        r=parse(self.logs(),self.ids,"OK (1 test)")
        self.assertTrue(r["private_instrumentation_pass"]);self.assertFalse(r["acoustic_onset_claim"]);self.assertFalse(r["certified"])
    def test_refuses_duplicates_missing_expiration_or_test_failure(self):
        good=self.logs();line=good.splitlines()[0]
        for log,out in ((good+"\n"+line,"OK (1 test)"),(good.replace(line,""),"OK (1 test)"),(good.replace(PAIR,""),"OK (1 test)"),(good,"FAILURES!!!")):
            self.assertFalse(parse(log,self.ids,out)["private_instrumentation_pass"])
    def test_refuses_latency_above_target(self):
        self.assertFalse(parse(self.logs(201),self.ids,"OK (1 test)")["private_instrumentation_pass"])
if __name__=="__main__":unittest.main()

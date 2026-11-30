"""CI-only native CHIP + Linux light. Test PAA and fixed setup code are prohibited in production."""
import hashlib,json,os,sys,tempfile,secrets
from pathlib import Path
from controller import Controller,ChipTool,read_value,CHIP_REVISION,secret_hash,Rejected
def main():
    binary=Path(sys.argv[1]).resolve()
    fabric=Path(sys.argv[2]).resolve()
    with tempfile.TemporaryDirectory() as tmp:
        path=Path(tmp)/"config.json";token=secrets.token_hex(32)
        data={"schema":1,"revision":CHIP_REVISION,"enabled":True,"binary":str(binary),"binarySha256":hashlib.sha256(binary.read_bytes()).hexdigest(),"fabricDirectory":str(fabric),"tokenSha256":secret_hash(token),"lights":[{"id":"lab-light","node":1,"endpoint":1,"dimming":True}]}
        path.write_text(json.dumps(data));path.chmod(0o600)
        controller=Controller(path)
        # Fail with the exact boundary instead of hiding discovery rejection as an empty list.
        # Print only known attribute fields from the ephemeral software device, never raw fabric logs.
        port=ChipTool(data["binary"],data["binarySha256"],fabric)
        descriptor=port.invoke(["descriptor","read","device-type-list",1,1])
        import re
        clean=re.sub(r"\x1b\[[0-9;]*m","",descriptor)
        for line in clean.splitlines():
            if re.search(r"Endpoint:\s*\d+\s+Cluster:|DeviceTypeList:|DeviceType:\s*\d+|Revision:\s*\d+",line):
                print(line[:200],flush=True)
        read_value(descriptor,1,0x1D,"DeviceType")
        assert controller.handle("list",token,{})=={"lights":[{"id":"lab-light","dimming":True}]}
        def action(name,level=None):
            request=secrets.token_hex(32);body={"id":"lab-light","request":request,"action":name,"level":level}
            lease=controller.handle("prepare",token,body)["lease"]
            result=controller.handle("set",token,{**body,"lease":lease})
            assert result["confirmed"] is True
            try:controller.handle("set",token,{**body,"lease":lease})
            except Rejected:pass
            else:raise AssertionError("Replay accepted")
            return result
        assert action("on")["on"] is True
        assert action("level",127)["level"]==127
        assert action("off")["on"] is False
        assert controller.handle("read",token,{"id":"lab-light"})["on"] is False
        print("Native CHIP software-light CASE readback ON, level, OFF and replay rejection passed")
if __name__=="__main__":main()

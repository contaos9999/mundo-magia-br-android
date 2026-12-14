import copy
import unittest
from ci_public_ksp_cache import key_for,REPO,REPO_ID

class Tests(unittest.TestCase):
    def test_exact_context(self):
        a,b,c,t="a"*40,"b"*40,"c"*40,"d"*40
        repo={"id":REPO_ID,"full_name":REPO}
        e={"action":"synchronize","repository":repo,"pull_request":{
            "number":27,"head":{"ref":"staging/candidate","sha":a,"repo":repo},
            "base":{"ref":"main","sha":b,"repo":repo},"labels":[]}}
        env={"GITHUB_EVENT_NAME":"pull_request","GITHUB_REPOSITORY":REPO,
             "GITHUB_REPOSITORY_ID":str(REPO_ID),"GITHUB_SHA":c,
             "RUNNER_OS":"Linux","RUNNER_ARCH":"X64"}
        def git(*args):
            if args==("rev-parse","HEAD"):return c
            if args==("rev-list","--parents","-n","1","HEAD"):return " ".join((c,b,a))
            if args[0]=="merge-base":return b
            return t
        def key(event=e,variables=env,read=git,pins="f"*64):
            return key_for(event,variables,pins,read)
        original=key()
        self.assertIsNotNone(original)
        self.assertNotEqual(original,key(pins="e"*64))
        for field,value in (("GITHUB_EVENT_NAME","push"),("GITHUB_REPOSITORY_ID","1"),
                            ("GITHUB_SHA","e"*40),("RUNNER_ARCH","ARM64")):
            self.assertIsNone(key(variables={**env,field:value}))
        for scenario in ("fork","base","repo","full","head","number","label"):
            bad=copy.deepcopy(e)
            pr=bad["pull_request"]
            if scenario=="fork":pr["head"]["repo"]={"id":1,"full_name":"foreign/repo"}
            elif scenario=="base":pr["base"]["sha"]="e"*40
            elif scenario=="repo":bad["repository"]={"id":1,"full_name":REPO}
            elif scenario=="full":pr["labels"]=[{"name":"ci:full"}]
            elif scenario=="head":pr["head"]["sha"]="e"*40
            elif scenario=="number":pr["number"]=True
            else:bad["action"]="labeled"
            self.assertIsNone(key(event=bad),scenario)
        def divergent(*args):
            return "e"*40 if args[0]=="merge-base" else git(*args)
        def wrong_tree(*args):
            return "e"*40 if args==("rev-parse",a+"^{tree}") else git(*args)
        self.assertIsNone(key(read=divergent))
        self.assertIsNone(key(read=wrong_tree))
        alternate=copy.deepcopy(e)
        alternate["pull_request"]["base"]["ref"]="feat/other-internal"
        self.assertEqual(original,key(event=alternate)) # same immutable identities, no phase restriction

if __name__=="__main__":unittest.main()

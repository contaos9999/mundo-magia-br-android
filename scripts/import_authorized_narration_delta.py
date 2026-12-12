#!/usr/bin/env python3
"""Offline-only intake of expressly approved editorial recordings. No synthesis.
Never upload the approved bundle or output to a public runner.
"""
import argparse
import base64
import hashlib
import json
import re
import subprocess
import tempfile
import zipfile
from pathlib import Path

F04_SHA="07724c9587d8afd1e708eb035a0ad4e9e6909d8140f2d371111a0e326a3fd297"
PRIVATE_SHA="826d0e9a739fbd41f42b28ffa0698001e1d6b93c63b750737e1ed5b7dfd9829b"
INVENTORY_SHA="1fce582585f2a5a22005edc1fb0d63268d0bc650ac31c9d460a7b5d83d9322a1"
KEY=re.compile(r"[0-9a-f]{64}")
def sha(data): return hashlib.sha256(data).hexdigest()
def need(ok,msg):
    if not ok: raise ValueError(msg)

def checked(path, expected):
    need(KEY.fullmatch(expected) and path.stat().st_size<=64*1024*1024,"archive bound or digest format")
    need(sha(path.read_bytes())==expected,"archive SHA256 mismatch")
    return zipfile.ZipFile(path)

def names(z):
    rows=z.infolist()
    n={i.filename for i in rows}
    need(len(n)==len(rows) and len(rows)<=512 and sum(i.file_size for i in rows)<=256*1024*1024,"invalid archive inventory")
    need(all(not i.is_dir() and not i.filename.startswith("/") and "\\" not in i.filename and ".." not in i.filename.split("/") and (i.external_attr>>16)&0o170000!=0o120000 for i in rows),"unsafe archive member")
    return n

def inventory(tsv):
    need(sha(tsv.read_bytes())==INVENTORY_SHA,"compiled inventory differs from authenticated run 48550192072")
    rows={}; ids=set()
    for line in tsv.read_text(encoding="utf-8").splitlines():
        ident,key,b64=line.split("\t")
        raw=base64.b64decode(b64,validate=True); text=raw.decode("utf-8")
        need(ident not in ids and KEY.fullmatch(key) and sha(raw)==key and 1<=len(text)<=500,"invalid compiled row")
        ids.add(ident)
        row=rows.setdefault(key,{"text":text,"ids":[]})
        need(row["text"]==text,"text mismatch")
        row["ids"].append(ident)
    need(len(ids)==275 and len(rows)==275,"unexpected candidate inventory")
    return rows

def previous(z):
    meta=json.loads(z.read("narration-provenance.json"))
    clips=meta["clips"]; inv=z.read("assets/narration/inventory.txt")
    keys=inv.decode("ascii").splitlines()
    expected={"assets/narration/inventory.txt"}|{"assets/narration/"+k+".ogg" for k in keys}
    need(names(z)==expected|{"narration-provenance.json","SHA256SUMS"} and len(keys)==len(set(keys))==len(clips)==255 and set(keys)==set(clips) and meta["entries"]==255,"historical inventory mismatch")
    sums={line[66:]:line[:64] for line in z.read("SHA256SUMS").decode("ascii").splitlines()}
    need(set(sums)==expected and all(sha(z.read(p))==h for p,h in sums.items()),"historical checksum mismatch")
    ids=set()
    for k,row in clips.items():
        need(KEY.fullmatch(k) and sha(row["text"].encode())==k and sha(z.read("assets/narration/"+k+".ogg"))==row["sha256"],"historical clip mismatch")
        for i in row["ids"]:
            need(i not in ids,"historical duplicate ID");ids.add(i)
    need(len(ids)==255,"historical ID count")
    return meta

def plan(old,current):
    common=sorted(old.keys()&current.keys()); missing=sorted(current.keys()-old.keys())
    need(len(common)==189 and len(missing)==86,"unexpected delta; inspect new candidate")
    need(all(old[k]["text"]==current[k]["text"] for k in common),"text digest collision")
    return common,missing

def verify_audio(raw):
    need(4<=len(raw)<=8*1024*1024 and raw.startswith(b"OggS"),"invalid OGG")
    with tempfile.TemporaryDirectory() as tmp:
        p=Path(tmp)/"clip.ogg";p.write_bytes(raw)
        d=json.loads(subprocess.check_output(["ffprobe","-v","error","-show_streams","-show_format","-of","json",str(p)],timeout=30))
        streams=d["streams"]
        need(len(streams)==1 and streams[0]["codec_type"]=="audio" and streams[0]["codec_name"] in {"vorbis","opus"} and streams[0]["channels"]==1 and int(streams[0]["sample_rate"]) in {22050,44100,48000},"unsupported editorial audio")
        duration=float(d["format"]["duration"])
        need(.1<=duration<=90,"invalid duration")
        subprocess.run(["ffmpeg","-v","error","-xerror","-i",str(p),"-f","null","-"],check=True,timeout=120)
        return duration

def authorized(z,current,missing,approval,forbidden,inspect=verify_audio):
    meta=json.loads(z.read("approval.json"))
    need(approval.strip() and meta.get("authorization")==approval and meta.get("locale")=="pt-BR","authorization mismatch")
    rows=meta.get("clips")
    need(isinstance(rows,dict) and set(rows)==set(missing),"approved delta must contain every missing key and no extra key")
    need(names(z)=={"approval.json"}|{"editorial/"+k+".ogg" for k in missing},"unexpected delta archive member")
    result={}; seen=set(forbidden)
    for k in missing:
        row=rows[k];raw=z.read("editorial/"+k+".ogg");h=sha(raw)
        need(row.get("text")==current[k]["text"] and row.get("sha256")==h and row.get("reviewed") is True and row.get("rightsConfirmed") is True and isinstance(row.get("origin"),str) and row["origin"].strip(),"editorial attestation incomplete")
        need(h not in seen,"duplicate or individual recording used as editorial")
        seen.add(h)
        result[k]=(raw,{"text":current[k]["text"],"ids":current[k]["ids"],"sha256":h,"durationSeconds":inspect(raw),"pronunciationReviewed":True,"origin":row["origin"],"authorization":approval})
    return result

def assemble(oldz,old,current,common,new,out,approval,approved_sha):
    need(not out.exists() and set(common)|set(new)==set(current) and not set(common)&set(new),"incomplete or existing output")
    with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
        root=Path(tmp)/"verified"; audio=root/"assets/narration";audio.mkdir(parents=True)
        clips={}
        for k in sorted(current):
            if k in new: raw,row=new[k]
            else:
                raw=oldz.read("assets/narration/"+k+".ogg");row=dict(old[k])
                need(sha(raw)==row["sha256"],"historical bytes changed")
                row.update(ids=current[k]["ids"],origin="verified-F04-original")
            (audio/(k+".ogg")).write_bytes(raw);clips[k]=row
        (audio/"inventory.txt").write_text("".join(k+"\n" for k in sorted(clips)),encoding="ascii")
        (root/"SHA256SUMS").write_text("".join(sha(p.read_bytes())+"  "+p.relative_to(root).as_posix()+"\n" for p in sorted(audio.iterdir())),encoding="ascii")
        (root/"narration-provenance.json").write_text(json.dumps({"locale":"pt-BR","humanReview":False,"entries":275,"uniqueFiles":275,"clips":clips,"sourceF04Sha256":F04_SHA,"authorizedEditorialSha256":approved_sha,"authorization":approval,"reused":189,"authorizedNew":86,"newAudioGenerated":False,"newIndividualSpellRecordings":0},ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
        root.rename(out)

def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--historical",type=Path,required=True);p.add_argument("--inventory",type=Path,required=True)
    p.add_argument("--report-only",action="store_true")
    p.add_argument("--approved-delta",type=Path);p.add_argument("--approved-sha256");p.add_argument("--authorization")
    p.add_argument("--private-spell-library",type=Path);p.add_argument("--out",type=Path)
    a=p.parse_args()
    current=inventory(a.inventory)
    with checked(a.historical,F04_SHA) as oldz:
        meta=previous(oldz);old=meta["clips"];common,missing=plan(old,current)
        if a.report_only:
            print(json.dumps({"reused":len(common),"missing":len(missing),"missingKeys":missing,"newAudioGenerated":False},indent=2));return
        need(all((a.approved_delta,a.approved_sha256,a.authorization,a.private_spell_library,a.out)),"explicit approved recordings, independent pinned SHA, titular authorization reference, private library and destination required")
        with checked(a.private_spell_library,PRIVATE_SHA) as private:
            spell=[n for n in names(private) if re.fullmatch(r"spell_audio/[a-z_]+\.ogg",n)]
            need(len(spell)==62,"private spell count")
            forbidden={sha(private.read(n)) for n in spell}|{r["sha256"] for r in old.values()}
        with checked(a.approved_delta,a.approved_sha256) as z:
            new=authorized(z,current,missing,a.authorization,forbidden)
        assemble(oldz,old,current,common,new,a.out,a.authorization,a.approved_sha256)
        print("Verified complete 275 editorial recordings; reused 189 exact bytes; imported 86; generated 0. No application PASS claimed.")
if __name__=="__main__": main()

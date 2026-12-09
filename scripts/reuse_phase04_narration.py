#!/usr/bin/env python3
"""F05: reuse immutable F04 audio bytes, never reuse an application PASS."""
import base64
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile
from reuse_verified_matter_artifact import api, checked_zip, safe_entries, require, REPO
from narration_delta import assemble, compiled_inventory, plan, CURRENT_ENTRIES
from build_offline_narration import run as codec_run

RUN = 48173682339
JOB = 147858089977
ARTIFACT = 16224491341
SOURCE = "4c94523ecfa26a39b291c2f0274d6fb4209f454f"
DIGEST = "07724c9587d8afd1e708eb035a0ad4e9e6909d8140f2d371111a0e326a3fd297"
GENERATOR = "d692ac1ad72740a441078794cd8a159689ea2a3e"

def verify(z, editorial=None):
    names = safe_entries(z)
    meta = json.loads(z.read("narration-provenance.json"))
    require(meta["locale"] == "pt-BR" and meta["humanReview"] is False and meta["entries"] == 255, "invalid original editorial provenance")
    clips = meta["clips"]
    inventory = z.read("assets/narration/inventory.txt").decode("ascii").splitlines()
    require(200 <= len(inventory) <= 255 and len(set(inventory)) == len(inventory) == meta["uniqueFiles"] == len(clips)
            and set(inventory) == set(clips), "inventory mismatch")
    expected = {"assets/narration/inventory.txt"} | {"assets/narration/"+k+".ogg" for k in inventory}
    require(names == expected | {"SHA256SUMS", "narration-provenance.json"}, "unexpected archive entries")
    actual = {}
    for key, row in clips.items():
        raw = row["text"].encode("utf-8")
        require(re.fullmatch("[0-9a-f]{64}", key) and hashlib.sha256(raw).hexdigest() == key
                and 1 <= len(row["text"]) <= 500 and row["pronunciationReviewed"] is False
                and .1 <= row["durationSeconds"] <= 90, "clip provenance mismatch")
        audio = z.read("assets/narration/"+key+".ogg")
        require(audio.startswith(b"OggS") and hashlib.sha256(audio).hexdigest() == row["sha256"], "clip checksum mismatch")
        for ident in row["ids"]:
            require(re.fullmatch("[a-zA-Z0-9_:-]+", ident) and ident not in actual, "duplicate or invalid editorial ID")
            actual[ident] = (key, raw)
    require(len(actual) == 255, "historical editorial ID inventory incomplete")
    if editorial is not None:
        current = {}
        for line in editorial.read_text(encoding="utf-8").splitlines():
            ident, key, data = line.split("\t")
            require(ident not in current, "duplicate compiled ID")
            current[ident] = (key, base64.b64decode(data, validate=True))
        require(len(current) == 255 and current == actual, "compiled editorial content changed; review impacted clips before regeneration")
    rows = z.read("SHA256SUMS").decode("ascii").splitlines()
    require(len(rows) == len(expected) and all(re.fullmatch("[0-9a-f]{64}  [a-zA-Z0-9_./-]+", row) for row in rows), "invalid checksum list")
    sums = {row[66:]:row[:64] for row in rows}
    require(set(sums) == expected and all(hashlib.sha256(z.read(p)).hexdigest() == d for p,d in sums.items()), "asset checksum mismatch")
    return {p:z.read(p) for p in names}

def generate_editorial(text):
    """Only explanatory/guide/story narration. Never substitutes private spell audio."""
    raw = text.encode("utf-8")
    with tempfile.TemporaryDirectory() as tmp:
        wav, ogg = Path(tmp)/"voice.wav", Path(tmp)/"voice.ogg"
        codec_run(["espeak-ng","-v","pt-br","-s","145","-a","75","--stdin","-w",str(wav)],input=raw)
        codec_run(["ffmpeg","-nostdin","-v","error","-y","-i",str(wav),"-map_metadata","-1",
                   "-ac","1","-ar","22050","-c:a","libvorbis","-q:a","3",str(ogg)])
        info=json.loads(codec_run(["ffprobe","-v","error","-show_format","-show_streams","-of","json",str(ogg)],capture_output=True).stdout)
        duration=float(info["format"]["duration"])
        streams=info["streams"]
        require(.1<=duration<=90 and len(streams)==1 and streams[0]["codec_name"]=="vorbis" and streams[0]["channels"]==1,
                "invalid new editorial clip")
        codec_run(["ffmpeg","-nostdin","-v","error","-xerror","-i",str(ogg),"-f","null","-"],stdout=subprocess.DEVNULL)
        payload=ogg.read_bytes()
        ipa=codec_run(["espeak-ng","-v","pt-br","-q","--ipa","--stdin"],input=raw,capture_output=True).stdout.decode("utf-8").strip()
        versions={name:codec_run(args,capture_output=True).stdout.decode("utf-8",errors="replace").splitlines()[0]
                  for name,args in (("espeak-ng",["espeak-ng","--version"]),("ffmpeg",["ffmpeg","-version"]))}
        return payload,{"durationSeconds":duration,"sha256":hashlib.sha256(payload).hexdigest(),
                        "pronunciationReviewed":False,"ipaMachine":ipa,"engine":versions}

def restore(editorial, out):
    require(os.environ.get("GITHUB_REPOSITORY") == REPO, "unexpected repository")
    count=len(editorial.read_text(encoding="utf-8").splitlines())
    require(count in (255,CURRENT_ENTRIES),"unexpected compiled editorial count")
    event_name=os.environ.get("GITHUB_EVENT_NAME")
    event=json.loads(Path(os.environ["GITHUB_EVENT_PATH"]).read_text())
    if event_name=="pull_request":
        pr=event["pull_request"]
        head,base=pr["head"],pr["base"]
        require(head["repo"]["full_name"]==base["repo"]["full_name"]==REPO,"external PR cannot restore historical assets")
        if count==255:
            require(head["ref"] in {"feat/mmbr-phase05-essential","feat/mmbr-phase06-home"}
                    and base["ref"]=="feat/mmbr-phase03-transport"
                    and "ci:full" not in {x["name"] for x in pr["labels"]},"unexpected phase scope")
    else:
        branch=os.environ.get("GITHUB_REF","")
        require(count==CURRENT_ENTRIES and event_name in {"push","workflow_dispatch"}
                and (branch=="refs/heads/main" or branch.startswith("refs/heads/ci/full/") or
                     (event_name=="workflow_dispatch" and branch.startswith("refs/heads/feat/mmbr-"))),
                "unexpected catalogue62 build scope")
        head={"sha":os.environ["GITHUB_SHA"]}
    current=compiled_inventory(editorial,CURRENT_ENTRIES) if count==CURRENT_ENTRIES else None
    require(not out.exists(), "destination must not exist")
    require(subprocess.check_output(["git","hash-object","scripts/build_offline_narration.py"], text=True).strip() == GENERATOR, "generator changed")
    run = api("/actions/runs/"+str(RUN))
    require(run["head_sha"] == SOURCE and run["head_repository"]["full_name"] == REPO
            and run["path"] == ".github/workflows/android.yml" and run["status"] == "completed"
            and run["conclusion"] == "success" and run["run_attempt"] == 1, "original campaign identity mismatch")
    job = api("/actions/jobs/"+str(JOB))
    require(job["run_id"] == RUN and job["name"] == "build" and job["conclusion"] == "success"
            and any(s["name"] == "Build and verify the app with canonical offline narration" and s["conclusion"] == "success" for s in job["steps"]), "original producer not approved")
    artifact = api("/actions/artifacts/"+str(ARTIFACT))
    require(artifact["name"] == "canonical-narration-assets" and artifact["workflow_run"]["id"] == RUN
            and artifact["workflow_run"]["head_sha"] == SOURCE and artifact["digest"] == "sha256:"+DIGEST
            and not artifact["expired"], "original asset identity mismatch")
    with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
        archive = Path(tmp)/"source.zip"
        api("/actions/artifacts/"+str(ARTIFACT)+"/zip", archive)
        with checked_zip(archive, DIGEST) as z:
            if current is None:
                data = verify(z, editorial)
                dest = Path(tmp)/"verified"
                dest.mkdir()
                for path, raw in data.items():
                    target = dest/path
                    target.parent.mkdir(parents=True, exist_ok=True)
                    target.write_bytes(raw)
                dest.rename(out)
                delta=None
            else:
                verify(z)
                historical=json.loads(z.read("narration-provenance.json"))
                delta=plan(historical["clips"],current)
                require(len(delta["added_ids"])==60 and len(delta["retired_ids"])==40
                        and all(i.startswith(("spell:","guide:")) for i in delta["added_ids"]+delta["retired_ids"]),
                        "unexpected catalogue delta")
                delta=assemble(historical,current,z.read,generate_editorial,out)
    receipt = {"source_run":RUN, "source_job":JOB, "source_head":SOURCE, "source_artifact":ARTIFACT,
               "sha256":DIGEST, "candidate_head":head["sha"], "candidate_checkout":subprocess.check_output(["git","rev-parse","HEAD"],text=True).strip(),
               "entries":count, "editorial_equal":delta is None,
               "new_audio_generated":bool(delta and delta["new_keys"]), "new_individual_spell_recordings":0,
               "reused_clips":len(delta["reused_keys"]) if delta else None,
               "new_editorial_clips":len(delta["new_keys"]) if delta else 0,
               "new_application_pass":False}
    (out/"asset-reuse-provenance.json").write_text(json.dumps(receipt,indent=2)+"\n")
    print(json.dumps(receipt,sort_keys=True))

if __name__ == "__main__":
    restore(Path(sys.argv[1]), Path(sys.argv[2]))

#!/usr/bin/env bash
set -euo pipefail
candidate=383d61dd773126b9ff81fd8cf39cac809eb69012
out="$PWD/f05-essential-evidence"
mkdir -p "$out"
[[ "$(git rev-parse HEAD^)" == "$candidate" ]]
[[ "$(git diff --name-only "$candidate" HEAD | sort)" == $'.github/workflows/home-assistant-native.yml\nscripts/run_f05_essential_proof.sh' ]]
printf 'candidate=%s\nevidenceCommit=%s\nrun=%s\nattempt=%s\n' "$candidate" "$(git rev-parse HEAD)" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" > "$out/provenance.txt"
sha256sum -c docs/MATRIZES_BASELINE_1_2.sha256
case "${1:-}" in
--jvm)
  bash scripts/run_gradle_checked.sh :core:domain:test --tests 'br.com.mundomagia.domain.EssentialContractsTest' :core:domain:exportNarration --no-daemon
  cp core/domain/build/test-results/test/TEST-*.xml "$out/"
  PYTHONPATH=scripts python3 - "$RUNNER_TEMP/mmb-voice" "$out" <<'PY'
import json, tempfile, sys, subprocess
from pathlib import Path
from reuse_phase04_narration import verify, RUN, JOB, ARTIFACT, SOURCE, DIGEST, GENERATOR, REPO
from reuse_verified_matter_artifact import api, checked_zip, require
dest,out=map(Path,sys.argv[1:])
require(not dest.exists(),"destination already exists")
require(subprocess.check_output(["git","hash-object","scripts/build_offline_narration.py"],text=True).strip()==GENERATOR,"generator changed")
run=api("/actions/runs/"+str(RUN))
job=api("/actions/jobs/"+str(JOB))
artifact=api("/actions/artifacts/"+str(ARTIFACT))
require(run["head_sha"]==SOURCE and run["head_repository"]["full_name"]==REPO and run["path"]==".github/workflows/android.yml" and run["conclusion"]=="success" and run["run_attempt"]==1,"original run mismatch")
require(job["run_id"]==RUN and job["name"]=="build" and job["conclusion"]=="success" and any(s["name"]=="Build and verify the app with canonical offline narration" and s["conclusion"]=="success" for s in job["steps"]),"original job mismatch")
require(artifact["workflow_run"]["id"]==RUN and artifact["workflow_run"]["head_sha"]==SOURCE and artifact["digest"]=="sha256:"+DIGEST and artifact["name"]=="canonical-narration-assets" and not artifact["expired"],"original artifact mismatch")
with tempfile.TemporaryDirectory() as tmp:
    archive=Path(tmp)/"narration.zip"
    api("/actions/artifacts/"+str(ARTIFACT)+"/zip",archive)
    with checked_zip(archive,DIGEST) as z:
        data=verify(z,Path("core/domain/build/narration/source.tsv"))
    dest.mkdir()
    for path,raw in data.items():
        target=dest/path
        target.parent.mkdir(parents=True,exist_ok=True)
        target.write_bytes(raw)
(out/"audio-reuse.json").write_text(json.dumps({"sourceRun":RUN,"sourceJob":JOB,"sourceArtifact":ARTIFACT,"sourceHead":SOURCE,"sha256":DIGEST,"editorialEqual":True,"newAudioGenerated":False,"newApplicationPass":False},indent=2))
PY
  (cd "$RUNNER_TEMP/mmb-voice" && sha256sum -c SHA256SUMS)
  # Source inventory is a review input, NOT an automated language PASS.
  python3 - "$out" <<'PY'
import hashlib,json,sys,base64
from pathlib import Path
out=Path(sys.argv[1])
a=Path("app/src/main/java/br/com/mundomagia/app")
d=Path("core/domain/src/main/kotlin/br/com/mundomagia/domain")
names=("MainActivity IndependentV1Panel ProfilePracticeSettingsPanel CataloguePracticePanel LocalBackupPanel LocalSpeechLab LocalSpeechPanel AccessibleControls PreferencesPanel GestureTrainingPanel VirtualSpellInputPanel TouchTrainingPad PersonalCataloguePanel ProfileScope LocalBackup WandBindingPanel ParentPinSetupPanel PersonalThresholdPanel PersonalSpellPanel SavedPersonalSpellPanel SchoolPanel AdaptiveAdventurePanel AdditionalAdventurePanel MiniGamesPanel CompanionPanel VirtualDuelPanel EssentialTheme").split()
core=("IndependentV1 CataloguePractice NarrationContent LocalTutor LocalConfiguration AudioSafetyPolicy ProfilePracticePreferences GestureSpellSession EssentialContracts SchoolBook SchoolStudyContent AdventureBook MiniGame IndependentExpansion PersonalCatalogue PersonalSpell Foundation").split()
paths=[a/(n+".kt") for n in names]+[d/(n+".kt") for n in core]+list(Path("app/src/main/res").glob("values*/**/*.xml"))
rows=[]
for p in sorted(paths):
    raw=p.read_bytes()
    rows.append({"path":str(p),"sha256":hashlib.sha256(raw).hexdigest(),"quotedSourceLines":[{"line":i,"text":line.strip()} for i,line in enumerate(raw.decode("utf-8").splitlines(),1) if '"' in line]})
texts=[]
for row in Path("core/domain/build/narration/source.tsv").read_text().splitlines():
    ident,key,encoded=row.split("\t")
    texts.append({"id":ident,"key":key,"text":base64.b64decode(encoded,validate=True).decode("utf-8")})
(out/"language-review-inventory.json").write_text(json.dumps({"sourceFiles":rows,"compiledEditorial":texts,"automaticLanguagePass":False},ensure_ascii=False,indent=2))
PY
  exit 0;;
--android) ;;
*) exit 2;;
esac
collect(){
  find app/build/outputs/androidTest-results/connected -name '*.xml' -exec cp {} "$out/" \; 2>/dev/null || true
}
trap collect EXIT
classes=br.com.mundomagia.app.EssentialContractMaterialTest,br.com.mundomagia.app.EssentialIdleMaterialTest,br.com.mundomagia.app.PackagedNarrationTest#versionedSpellAndGuidePromptsPlayActualPackagedAudioAndRejectIncompatibleDelivery,br.com.mundomagia.app.CatalogueLumosJourneyTest#lumosGuidePersistsOneRecognizedAttemptAndNeverCreditsButtonChoiceOrReplay,br.com.mundomagia.app.GestureGameJourneyTest#quizProgressRequiresMatchingGestureAndLiveContextWithMicrophoneDenied,br.com.mundomagia.app.MainNavigationTest#catalogueAndAccessiblePracticeWithMutedStaticSettingsNeverCreditExplicitChoice
bash scripts/run_gradle_checked.sh -PmmbNarrationDir="$RUNNER_TEMP/mmb-voice" "-Pandroid.testInstrumentationRunnerArguments.class=$classes" :app:connectedDebugAndroidTest --no-daemon
sha256sum app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >> "$out/provenance.txt"
adb shell getprop ro.build.version.sdk >> "$out/provenance.txt"
python3 scripts/verify_packaged_narration.py app/build/outputs/apk/debug/app-debug.apk "$RUNNER_TEMP/mmb-voice"
collect
python3 - "$out" <<'PY'
import pathlib,sys,xml.etree.ElementTree as ET
p=pathlib.Path(sys.argv[1]); found={}
expected={
"br.com.mundomagia.domain.EssentialContractsTest": {
"speechPromptRejectsUnavailableOldFutureAndTamperedEditorialDelivery","actualCataloguePracticeRefusesUnsupportedAndMissingCatalogueDelivery","actualGestureEventConsumerRejectsSchemaOriginStalenessAndReplay"},
"br.com.mundomagia.app.EssentialContractMaterialTest":{
"realAccessibleCatalogueConsumerRejectsMissingAndUnsupportedPresentation","speechConsumerRejectsUnavailableAndIncompatiblePromptBeforePlayback","realTrainingAndBackupConsumersRejectProfileContextBeforeMutation","essentialProductionPaletteMeetsContrastForCoreTextAndControls"},
"br.com.mundomagia.app.EssentialIdleMaterialTest":{"essentialIdleNavigationAndBackgroundOwnNoBleImuOrAudioAcquisition"},
"br.com.mundomagia.app.PackagedNarrationTest":{"versionedSpellAndGuidePromptsPlayActualPackagedAudioAndRejectIncompatibleDelivery"},
"br.com.mundomagia.app.CatalogueLumosJourneyTest":{"lumosGuidePersistsOneRecognizedAttemptAndNeverCreditsButtonChoiceOrReplay"},
"br.com.mundomagia.app.GestureGameJourneyTest":{"quizProgressRequiresMatchingGestureAndLiveContextWithMicrophoneDenied"},
"br.com.mundomagia.app.MainNavigationTest":{"catalogueAndAccessiblePracticeWithMutedStaticSettingsNeverCreditExplicitChoice"}}
for f in p.glob("*.xml"):
    for c in ET.parse(f).iter("testcase"):
        key=(c.get("classname"),c.get("name"))
        assert not any(c.find(t) is not None for t in ("failure","error","skipped")),key
        found[key]=found.get(key,0)+1
required={(clazz,method) for clazz,methods in expected.items() for method in methods}
assert set(found)==required and all(v==1 for v in found.values()),(required-set(found),set(found)-required,found)
print("PASS directed material methods",len(found))
PY

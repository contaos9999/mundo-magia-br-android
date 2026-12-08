#!/usr/bin/env bash
set -euo pipefail
out="$PWD/f04-contract-evidence"
mkdir -p "$out"
candidate=e4dbbbf727a4db33714145018cfbab8bc32bc555
[[ "$(git rev-parse HEAD^)" == "$candidate" ]]
[[ "$(git diff --name-only "$candidate" HEAD | sort)" == $'.github/workflows/home-assistant-native.yml\nscripts/run_f04_contract_proof.sh' ]]
printf 'candidate=%s\nevidenceCommit=%s\nrun=%s\nattempt=%s\n' "$candidate" "$(git rev-parse HEAD)" "$GITHUB_RUN_ID" "$GITHUB_RUN_ATTEMPT" > "$out/provenance.txt"
sha256sum -c docs/MATRIZES_BASELINE_1_2.sha256
case "${1:-}" in
--jvm)
  bash scripts/run_gradle_checked.sh :core:domain:test --tests 'br.com.mundomagia.domain.LocalTutorTest' --tests 'br.com.mundomagia.domain.CataloguePracticeTest' --tests 'br.com.mundomagia.domain.MotionTrainingTest' --no-daemon
  cp core/domain/build/test-results/test/TEST-*.xml "$out/"
  exit 0 ;;
--android) ;;
*) exit 2 ;;
esac
bash scripts/run_gradle_checked.sh :app:connectedDebugAndroidTest '-Pandroid.testInstrumentationRunnerArguments.class=br.com.mundomagia.app.CatalogueLumosJourneyTest,br.com.mundomagia.app.TutorAccessibilityTest' --no-daemon
sha256sum app/build/outputs/apk/debug/app-debug.apk app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk >> "$out/provenance.txt"
adb shell getprop ro.build.version.sdk >> "$out/provenance.txt"
find app/build/outputs/androidTest-results/connected -name '*.xml' -exec cp {} "$out/" \;
python3 - "$out" <<'PY'
import pathlib, sys, xml.etree.ElementTree as ET
p=pathlib.Path(sys.argv[1])
expected={
 'br.com.mundomagia.domain.LocalTutorTest': 'versionedGestureCandidateIsRejectedByAuthorizedTutorWhenUnsupportedOrUnavailable',
 'br.com.mundomagia.domain.CataloguePracticeTest': 'versionedGestureCandidateCannotAdvanceGuideOrCreateCompletedTraceWhenUnsupported',
 'br.com.mundomagia.app.CatalogueLumosJourneyTest': 'lumosGuidePersistsOneRecognizedAttemptAndNeverCreditsButtonChoiceOrReplay',
 'br.com.mundomagia.app.TutorAccessibilityTest': 'm26TutorConsumesPolicyWithoutFalseEvaluationOrPhysicalAction'
}
found={}
for f in p.glob('*.xml'):
 for c in ET.parse(f).iter('testcase'):
  k=(c.get('classname'),c.get('name'))
  assert not any(c.find(t) is not None for t in ('failure','error','skipped')),k
  found[k]=found.get(k,0)+1
for clazz,method in expected.items():
 assert found.get((clazz,method))==1,(clazz,method,found)
print("PASS: both contract consumers and actual Android journeys; methods",len(found))
PY

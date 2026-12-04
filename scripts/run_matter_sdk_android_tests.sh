#!/usr/bin/env bash
# Invoked as one Bash command by the emulator action (which uses /bin/sh).
set -euo pipefail
bash scripts/run_gradle_checked.sh -PmmbMatterAndroidSdkDir="$RUNNER_TEMP/mmb-matter" -PmmbNarrationDir="$RUNNER_TEMP/mmb-voice" \
  -Pandroid.testInstrumentationRunnerArguments.class=br.com.mundomagia.app.EmbeddedMatterSdkTest,br.com.mundomagia.app.NativeMatterLightTest,br.com.mundomagia.app.MatterProductionTrustTest,br.com.mundomagia.app.PackagedNarrationTest \
  :app:connectedDebugAndroidTest --no-daemon
cp -r app/build/outputs/androidTest-results/connected/ "$RUNNER_TEMP/mmb-standard-sdk-tests"
MMB_NARRATION_DIR="$RUNNER_TEMP/mmb-voice" bash scripts/run_matter_virtual_android.sh "$RUNNER_TEMP/mmb-matter" "$RUNNER_TEMP/mmb-virtual-light/chip-lighting-app" "$RUNNER_TEMP/mmb-virtual-light/chip-cert" "$RUNNER_TEMP/mmb-matter-virtual-native"

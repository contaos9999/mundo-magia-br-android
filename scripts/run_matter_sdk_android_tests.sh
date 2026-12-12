#!/usr/bin/env bash
# Invoked as one Bash command by the emulator action (which uses /bin/sh).
set -euo pipefail
classes=br.com.mundomagia.app.EmbeddedMatterSdkTest,br.com.mundomagia.app.NativeMatterLightTest,br.com.mundomagia.app.MatterProductionTrustTest
narration=()
if [[ -f "$RUNNER_TEMP/mmb-voice/SHA256SUMS" ]]; then
  narration=(-PmmbNarrationDir="$RUNNER_TEMP/mmb-voice")
  classes+=,br.com.mundomagia.app.PackagedNarrationTest
fi
bash scripts/run_gradle_checked.sh -PmmbMatterAndroidSdkDir="$RUNNER_TEMP/mmb-matter" "${narration[@]}" \
  -Pandroid.testInstrumentationRunnerArguments.class="$classes" :app:connectedDebugAndroidTest --no-daemon
cp -r app/build/outputs/androidTest-results/connected/ "$RUNNER_TEMP/mmb-standard-sdk-tests"
if ((${#narration[@]})); then export MMB_NARRATION_DIR="$RUNNER_TEMP/mmb-voice"; fi
bash scripts/run_matter_virtual_android.sh "$RUNNER_TEMP/mmb-matter" "$RUNNER_TEMP/mmb-virtual-light/chip-lighting-app" "$RUNNER_TEMP/mmb-virtual-light/chip-cert" "$RUNNER_TEMP/mmb-matter-virtual-native"

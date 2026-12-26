package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OpenCasterSupplementalPreviewTest {
    @get:Rule val compose = createComposeRule()

    @Test fun disabledRevokedAndUntrustedAudioNeverCreatesConfirmation() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val context = instrumentation.targetContext
            val authority = ProtectedSessionAuthority { 1000L }
            val lab = LocalSpeechLab(context, authority)
            try {
                val media = OpenCasterMediaPack.Media(
                    "zz_spell_assets/957/957/assets/sfx_lumos_cast_01.mp3", "a".repeat(64),
                    File(context.cacheDir, "not-in-authenticated-catalog.mp3"),
                    OpenCasterMediaPack.Kind.SPELL_SOUND, "lumos")
                val old = authority.securityContext()
                assertFalse(lab.previewSupplementalMedia(media, old))
                lab.applyPreferences(LocalPreferences(true, Sensitivity.STRICT, false))
                authority.revokeAll()
                assertFalse(lab.previewSupplementalMedia(media, old))
                assertFalse(lab.previewSupplementalMedia(media, authority.securityContext()))
                assertFalse(lab.supplementalPreviewActive)
                assertFalse(lab.gestureConfirmationBusy)
                assertNull(lab.lastSpellPlayback)
                assertNull(lab.optionalVisualCue)
            } finally { lab.close() }
        }
    }

    @Test fun reducedMotionDismissesCueWithoutStartingVideo() {
        val authority = ProtectedSessionAuthority { 1000L }
        authority.bindProfile("media-test-profile")
        val cue = mutableStateOf<OptionalSpellVisualCue?>(OptionalSpellVisualCue(
            "lumos", authority.securityContext(), 7L, stillLive = { true }))
        var dismissed: Long? = null
        compose.setContent {
            MaterialTheme {
                androidx.compose.material3.Text("MMBR_TEST_HOST")
                OpenCasterAutomaticFeedback(
                    cue.value, authority, false,
                    onDismiss = {
                        dismissed = it
                        cue.value = null
                    },
                    onEmergencyStop = {
                        error("Unexpected emergency stop")
                    }
                )
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(7L, dismissed) }
        assertEquals(1, compose.onAllNodesWithText("MMBR_TEST_HOST").fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodesWithText("Dispensar vídeo").fetchSemanticsNodes().isEmpty())
    }

    @Test fun practiceRejectionRespectsReducedMotionWithoutConfirming() {
        val authority = ProtectedSessionAuthority { 1000L }
        authority.bindProfile("mishap-test-profile")
        val security = authority.securityContext()
        val cue = mutableStateOf<Int?>(1)
        var dismissed: Int? = null
        compose.setContent {
            MaterialTheme {
                androidx.compose.material3.Text("MMBR_TEST_HOST")
                OpenCasterPracticeMishapFeedback(cue.value, security, authority, false, { true }) {
                    dismissed = it
                    cue.value = null
                }
            }
        }
        compose.waitForIdle()
        compose.runOnIdle { assertEquals(1, dismissed) }
        assertEquals(1, compose.onAllNodesWithText("MMBR_TEST_HOST").fetchSemanticsNodes().size)
        assertTrue(compose.onAllNodesWithText("Dispensar vídeo da tentativa").fetchSemanticsNodes().isEmpty())
    }
}

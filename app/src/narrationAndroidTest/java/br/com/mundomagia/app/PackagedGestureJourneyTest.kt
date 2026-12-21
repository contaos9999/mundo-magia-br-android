package br.com.mundomagia.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.SystemClock
import android.view.WindowManager
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real packaged playback plus an independent MediaPlayer stimulus; no external TV hardware. */
@RunWith(AndroidJUnit4::class)
class PackagedGestureJourneyTest {
    @get:Rule val compose = createComposeRule()
    private val journey = GestureGameJourneySupport(compose)
    private fun click(text:String) {
        journey.awaitActivityFocus()
        compose.waitUntil(22000) {
            runCatching { compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().size==1 }.getOrDefault(false)
        }
        journey.awaitActivityFocus()
        compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()
    }

    @Test fun packagedAndIndependentPlaybackCannotAdvanceOrReviveQuizWithoutGesture() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val permission = Manifest.permission.RECORD_AUDIO
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        assertFalse(info.requestedPermissions.orEmpty().contains(permission))
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(permission))

        val profile = ProfileRow("gesture-audio-quiz", "Aprendiz", "RIGHT")
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(profile.id))
        val speech = LocalSpeechLab(context, authority)
        fun stop() { epoch.intValue = authority.revokeAll() }
        val db = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        val external = MediaPlayer()
        val clip = NarrationContent.texts().values.filter { it.length in 1..500 }.maxBy { it.length }
        val externalClip = NarrationContent.key(NarrationContent.spell(checkNotNull(SpellBook.byId("lumos"))))

        fun waitForSpeech(expected: Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5000
            while (SystemClock.elapsedRealtime() < deadline) {
                val matched = compose.runOnIdle {
                    if (expected) speech.speaking && speech.status.startsWith("Narração pré-gravada offline")
                    else !speech.speaking
                }
                if (matched) return
                SystemClock.sleep(25)
            }
            fail("Narração local não atingiu o estado esperado: " + expected + "; status=" + compose.runOnIdle { speech.status })
        }

        fun startNarration() {
            compose.runOnIdle { speech.speakAuthorized(clip, authority.securityContext()) }
            waitForSpeech(true)
        }

        try {
            runBlocking { db.dao().createProfile(profile) }
            compose.setContent {
                MaterialTheme {
                    MagicNoticeScope(profile.id) {
                        MagicNoticeViewport {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                OpenCasterAutomaticFeedback(speech.optionalVisualCue, authority, false,
                                    speech::dismissOptionalVisual, onEmergencyStop = ::stop)
                                MiniGamesPanel(db, profile, speech, epoch.intValue, ::stop, .85, true, authority)
                            }
                        }
                    }
                }
            }
            compose.runOnIdle {
                val activity=ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).single { it.packageName==context.packageName }
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                speech.applyPreferences(LocalPreferences(sound = true, reducedMotion = true))
            }
            journey.acknowledge("Progresso local carregado.")
            click("Quiz")
            journey.acknowledge("Desafio selecionado.")

            // Real playback from a separate player repeatedly emits a spell name.
            external.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            context.assets.openFd("narration/" + externalClip + ".ogg").use {
                external.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            external.isLooping = true
            external.prepare()
            external.start()
            startNarration()
            assertTrue(external.isPlaying)
            assertEquals(0, journey.progress(db, profile.id))
            compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()

            // Valid pending gesture is invalidated before finalization, while real audio is present.
            click("Responder com gesto na tela")
            startNarration()
            journey.stroke(up = true, requireFocusedWindow = true)
            assertTrue(external.isPlaying)
            assertEquals(0, journey.progress(db, profile.id))
            compose.runOnIdle { stop() }
            compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
            journey.acknowledge("Sessão encerrada.")
            waitForSpeech(false)
            assertEquals(0, journey.progress(db, profile.id))

            // A new authorized gesture alone advances the actual Room-backed quiz once.
            click("Responder com gesto na tela")
            startNarration()
            journey.stroke(up = true, requireFocusedWindow = true)
            assertTrue(external.isPlaying)
            assertTrue(compose.runOnIdle { speech.speaking })
            click("Finalizar sequência")
            journey.acknowledgeUntil("Resposta aceita.", "Gesto reconhecido.")
            compose.waitUntil(5_000) {
                runCatching { compose.onAllNodes(hasText("Rodadas concluídas: 1/3")).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
            }
            assertEquals(1, journey.progress(db, profile.id))
            compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
            assertTrue(external.isPlaying)
            assertEquals(1, journey.progress(db, profile.id))
        } finally {
            try { compose.runOnIdle {
                speech.close()
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filter { it.packageName==context.packageName }.forEach {
                        it.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
            } }
            finally { external.release(); db.close() }
        }
    }
}

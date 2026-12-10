package br.com.mundomagia.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.LocalPreferences
import br.com.mundomagia.domain.MiniGameKind
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GestureGameJourneyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun quizProgressRequiresMatchingGestureAndLiveContextWithMicrophoneDenied() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(PackageManager.PERMISSION_DENIED, context.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        val profile = ProfileRow("gesture-quiz", "Aprendiz", "RIGHT")
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(profile.id))
        val speech = LocalSpeechLab(context, authority)
        fun stop() { epoch.intValue = authority.revokeAll() }

        val db = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        try {
            runBlocking { db.dao().createProfile(profile) }
            compose.setContent {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        MiniGamesPanel(db, profile, speech, epoch.intValue, ::stop, .85, true, authority)
                    }
                }
            }
            compose.runOnIdle { speech.applyPreferences(LocalPreferences(sound = false)) }
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Progresso local carregado."))
                    .fetchSemanticsNodes().isNotEmpty()
            }
            click("Quiz")

            click("Responder com gesto na tela")
            stroke(up = true, short = true)
            compose.onNodeWithText("Movimento recusado. Inicie uma nova tentativa.")
                .performScrollTo().assertIsDisplayed()
            assertEquals(0, progress(db, profile.id))

            // A valid downward stroke identifies Nox, which is the wrong quiz answer.
            click("Responder com gesto na tela")
            stroke(up = false)
            click("Finalizar sequência")
            compose.onNodeWithText("Tente novamente; nenhum ponto retirado.").performScrollTo().assertIsDisplayed()
            assertEquals(0, progress(db, profile.id))

            // Central revocation while an otherwise valid stroke awaits finalization.
            click("Responder com gesto na tela")
            stroke(up = true)
            compose.runOnIdle { stop() }
            compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
            assertEquals(0, progress(db, profile.id))

            click("Responder com gesto na tela")
            stroke(up = true)
            click("Finalizar sequência")
            compose.waitUntil(5_000) {
                compose.onAllNodes(hasText("Rodadas concluídas: 1/3")).fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("Rodadas concluídas: 1/3").performScrollTo().assertIsDisplayed()
            assertEquals(1, progress(db, profile.id))
        } finally {
            compose.runOnIdle { speech.close() }
            db.close()
        }
    }

    private val journey = GestureGameJourneySupport(compose)
    private fun click(text: String) = journey.click(text)
    private fun stroke(up: Boolean, short: Boolean = false) = journey.stroke(up, short)
    private fun progress(db: LocalDatabase, profile: String): Int = journey.progress(db, profile)
}

/** Shared real touchscreen injection and Room readback for the two quiz journeys. */
internal class GestureGameJourneySupport(private val compose: ComposeContentTestRule) {
    fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    fun stroke(up: Boolean, short: Boolean = false, description:String="Área de treino simulado") {
        val pad = compose.onNodeWithContentDescription(description)
            .performScrollTo().fetchSemanticsNode()
        val origin = pad.positionOnScreen
        val high = origin + Offset(pad.size.width / 2f, pad.size.height * .15f)
        val low = origin + Offset(pad.size.width / 2f, pad.size.height * .85f)
        val first = if (up) low else high
        val last = if (up) high else low
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val down = SystemClock.uptimeMillis()
        val finger = MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER }
        fun send(action: Int, position: Offset) {
            val coordinates = MotionEvent.PointerCoords().apply {
                x = position.x
                y = position.y
                pressure = if (action == MotionEvent.ACTION_UP) 0f else 1f
                size = 1f
            }
            val event = MotionEvent.obtain(
                down, SystemClock.uptimeMillis(), action, 1, arrayOf(finger), arrayOf(coordinates),
                0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0,
            )
            try {
                instrumentation.sendPointerSync(event)
            } finally {
                event.recycle()
            }
        }
        // Compose's test gestures use a virtual clock. Real uptime is part of this contract.
        val steps = if (short) 3 else 24
        send(MotionEvent.ACTION_DOWN, first)
        for (i in 1..steps) {
            SystemClock.sleep(25)
            send(MotionEvent.ACTION_MOVE, first + (last - first) * (i.toFloat() / steps))
        }
        send(MotionEvent.ACTION_UP, last)
    }

    fun progress(db: LocalDatabase, profile: String): Int = runBlocking {
        db.dao().miniGames(profile).singleOrNull { it.kind == MiniGameKind.SPELL_QUIZ.name }?.rounds ?: 0
    }
}

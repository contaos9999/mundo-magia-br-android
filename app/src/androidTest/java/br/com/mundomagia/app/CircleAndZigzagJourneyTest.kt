package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** The owner's report: circle and zigzag drawn with a finger were always refused. */
@RunWith(AndroidJUnit4::class)
class CircleAndZigzagJourneyTest {
    @get:Rule val compose = createComposeRule()

    @Test fun naturalCircleAndZigzagCastASavedSpellAndAMissKeepsWhatWasDone() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile("p"))
        val speech = LocalSpeechLab(context, authority)
        val spell = PersonalSpell("meu", "p", "Brilho Dourado", LabGesture.CIRCLE, LabGesture.ZIGZAG, PersonalEffect.STAR)
        val spells = listOf(spell)
        val journey = GestureGameJourneySupport(compose)
        try {
            compose.setContent {
                MaterialTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        SavedPersonalSpellPanel("p", spells, speech, epoch.intValue, { epoch.intValue = authority.revokeAll() },
                            authority, fixedSpellId = "meu")
                    }
                }
            }
            journey.click("Iniciar prática pessoal")
            // Clockwise from the top, as most people draw it; the guide starts on the right and turns the other way.
            val circle = (0..40).map { val a = -PI / 2 + 2 * PI * it / 40; Offset((cos(a) * .3).toFloat(), (sin(a) * .3).toFloat()) }
            journey.draw("Área de treino simulado. Gesto círculo", circle)
            compose.onNodeWithText("Movimentos: 1/2").assertExists()

            val pad = "Área de treino simulado. Gesto zigue-zague"
            journey.draw(pad, (0..20).map { Offset(-.3f + .03f * it, 0f) })
            compose.onNodeWithText("Esse foi outro movimento. Siga a linha dourada.").assertExists()
            compose.onNodeWithText("Movimentos: 1/2").assertExists()

            val corners = listOf(Offset(-.4f, .12f), Offset(-.2f, -.12f), Offset(0f, .12f), Offset(.2f, -.12f), Offset(.4f, .12f))
            journey.draw(pad, corners.zipWithNext().flatMap { (a, b) -> (0..9).map { a + (b - a) * (it / 10f) } } + corners.last())
            compose.onNodeWithText("Movimentos: 2/2").assertExists()
            journey.click("Finalizar sequência pessoal")
            journey.acknowledge("Feitiço pessoal reconhecido.")
        } finally {
            compose.runOnIdle { speech.close() }
        }
    }
}

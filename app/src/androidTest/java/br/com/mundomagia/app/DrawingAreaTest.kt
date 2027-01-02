package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.LabGesture
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A drawing never moves the page, and a duel is not lost by accident. */
@RunWith(AndroidJUnit4::class)
class DrawingAreaTest {
    @get:Rule val compose = screenRule()
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val scroll = ScrollState(0)
    private var enabled by mutableStateOf(true)
    private var hint by mutableStateOf<String?>(null)
    private var got = -1
    private var down = 0L

    private fun send(action: Int, at: Offset) {
        if (action == MotionEvent.ACTION_DOWN) down = SystemClock.uptimeMillis()
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, at.x, at.y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        inst.sendPointerSync(event); event.recycle()
    }
    private fun pad() = compose.onNodeWithContentDescription("Área de treino simulado. Gesto baixo").fetchSemanticsNode()
    private fun line(from: Offset, to: Offset, parts: Int = 16) = (0..parts).map { from + (to - from) * (it / parts.toFloat()) }

    /** Draws with a real finger; the places are in parts of the height of the frame, from its centre. Returns what the recognizer received. */
    private fun draw(name: String, form: List<Offset>, before: () -> Unit = {}): Int {
        compose.runOnUiThread { scroll.dispatchRawDelta(-10_000f); scroll.dispatchRawDelta(100f); got = -1 }
        compose.waitForIdle(); before()
        val node = pad(); val side = node.size.height.toFloat()
        val centre = node.positionOnScreen + Offset(node.size.width / 2f, side / 2f)
        val places = form.map { centre + it * side }
        send(MotionEvent.ACTION_DOWN, places.first())
        SystemClock.sleep(40)
        val start = scroll.value
        places.drop(1).forEach { SystemClock.sleep(16); send(MotionEvent.ACTION_MOVE, it) }
        assertEquals("$name: a página ficou parada durante o desenho", start, scroll.value)
        send(MotionEvent.ACTION_UP, places.last())
        compose.waitForIdle(); SystemClock.sleep(300); compose.waitForIdle()
        assertEquals("$name: a página ficou parada depois do desenho", start, scroll.value)
        return got
    }

    @Test fun thePageStaysStillWhileTheFingerDraws() {
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalPageScroll provides scroll) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                Spacer(Modifier.height(260.dp))
                TouchTrainingPad(LabGesture.DOWN, enabled, {}, { got = it.size }, motionAllowed = false)
                GestureHint(hint)
                Spacer(Modifier.height(2400.dp))
            }
        } } }
        compose.waitForIdle()
        val falling = line(Offset(0f, -.34f), Offset(0f, .34f))
        val zigzag = line(Offset(-.4f, .12f), Offset(-.2f, -.12f), 6) + line(Offset(-.2f, -.12f), Offset(0f, .12f), 6) +
            line(Offset(0f, .12f), Offset(.2f, -.12f), 6) + line(Offset(.2f, -.12f), Offset(.4f, .12f), 6)
        assertTrue(draw("baixo", falling) >= 5)
        assertTrue(draw("cima", falling.reversed()) >= 5)
        assertTrue(draw("zigue-zague", zigzag) >= 5)
        assertTrue("Começar logo acima também vale", draw("baixo de fora", line(Offset(0f, -.56f), Offset(0f, .34f))) >= 5)
        assertTrue("Começar logo abaixo também vale", draw("cima de fora", line(Offset(0f, .53f), Offset(0f, -.34f))) >= 5)
        assertTrue(draw("página deslizando", falling.reversed()) {
            val node = pad(); val at = node.positionOnScreen + Offset(40f, node.size.height * 1.4f)
            send(MotionEvent.ACTION_DOWN, at)
            for (i in 1..5) { SystemClock.sleep(16); send(MotionEvent.ACTION_MOVE, at - Offset(0f, 14f * i)) }
            send(MotionEvent.ACTION_UP, at - Offset(0f, 75f)); SystemClock.sleep(60)
        } >= 5)
        compose.runOnIdle { enabled = false }
        assertEquals("Com o som tocando nada é lido", -1, draw("esperando o som", falling))
        assertEquals(-1, draw("esperando o som, para cima", falling.reversed()))
        compose.runOnIdle { enabled = true }; compose.waitForIdle()
        val place = pad().positionOnScreen
        compose.runOnIdle { hint = "Quase! Siga as setas e tente de novo, bem devagar." }; compose.waitForIdle()
        assertEquals("A dica não empurra o quadro", place, pad().positionOnScreen)
    }

    @Test fun theDemonstrationLeavesTheFingerToThePage() {
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalPageScroll provides scroll) {
            Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
                TouchTrainingPad(LabGesture.UP, false, {}, { got = it.size }, motionAllowed = false, demonstration = true)
                Spacer(Modifier.height(2400.dp))
            }
        } } }
        compose.onNodeWithContentDescription("Área de treino simulado", substring = true).assertDoesNotExist()
        compose.onNodeWithContentDescription("Demonstração. Gesto cima").performTouchInput { swipeUp() }
        compose.runOnIdle { assertTrue(scroll.value > 0); assertEquals(-1, got) }
    }

    @Test fun backAsksBeforeEndingADuelAndTheScreenStaysOn() {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), LocalDatabase::class.java).build()
        val profile = ProfileRow("duelista", "Lia Teste", "")
        runBlocking { db.dao().createProfile(profile) }
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        authority.bindProfile(profile.id)
        val epoch = mutableIntStateOf(authority.generation())
        lateinit var activity: ComponentActivity; lateinit var view: View
        try {
            compose.setContent { MaterialTheme {
                activity = LocalActivity.current as ComponentActivity; view = LocalView.current
                Column(Modifier.verticalScroll(rememberedScroll())) {
                    VirtualDuelPanel(db, profile, listOf(profile), true, { epoch.intValue = authority.revokeAll() }, epoch.intValue, activity, authority)
                }
            } }
            fun exists(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
            fun back() = compose.runOnUiThread { activity.onBackPressedDispatcher.onBackPressed() }
            compose.runOnIdle { assertFalse(view.keepScreenOn) }
            compose.onNodeWithText("Iniciar duelo").performScrollTo().performClick()
            compose.waitUntil(20_000) { exists("Encerrar duelo") }
            compose.runOnIdle { assertTrue("A tela fica acesa no duelo", view.keepScreenOn) }
            back()
            compose.waitUntil(20_000) { exists("Quer sair do duelo?") }
            compose.onNodeWithText("Continuar jogando").performClick()
            compose.waitUntil(20_000) { !exists("Quer sair do duelo?") }
            assertTrue("O duelo continua", exists("Encerrar duelo"))
            back()
            compose.waitUntil(20_000) { exists("Sim, sair") }
            compose.onNodeWithText("Sim, sair").performClick()
            compose.waitUntil(20_000) { exists("Iniciar duelo") }
            compose.runOnIdle { assertFalse(view.keepScreenOn) }
        } finally { compose.runOnIdle { authority.revokeAll() }; db.close() }
    }

    @Composable private fun rememberedScroll() = androidx.compose.foundation.rememberScrollState()
}

package br.com.mundomagia.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import android.graphics.Rect
import android.view.WindowManager
import android.os.PowerManager
import android.app.KeyguardManager
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.ComposeContentTestRule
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
    @get:Rule val compose = screenRule()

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
                    MagicNoticeScope(profile.id) {
                        MagicNoticeViewport {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                // Same real presentation consumer as MainActivity, in reduced-motion mode.
                                OpenCasterAutomaticFeedback(speech.optionalVisualCue, authority, false,
                                    speech::dismissOptionalVisual, onEmergencyStop = ::stop)
                                MiniGamesPanel(db, profile, speech, epoch.intValue, ::stop, .85, true, authority)
                            }
                        }
                    }
                }
            }
            compose.runOnIdle {
                // A test-window-only flag; no system settings or persistent preferences are changed.
                val activity=ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED).single { it.packageName==context.packageName }
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                speech.applyPreferences(LocalPreferences(sound = false, reducedMotion = true))
            }
            click("Quiz")

            click("Responder com gesto na tela")
            stroke(up = true, short = true)
            // A miss is a hint on the page and keeps the attempt open: no window, no restart.
            compose.onNodeWithText("Quase!", substring = true).assertExists()
            assertEquals(0, progress(db, profile.id))

            // A valid downward stroke identifies Nox, which is the wrong quiz answer.
            stroke(up = false)
            click("Finalizar sequência")
            journey.onThePage("Gesto reconhecido.")
            compose.onNodeWithText("Quase! Tente outra. Você não perde pontos.").performScrollTo().assertIsDisplayed()
            assertEquals(0, progress(db, profile.id))

            // Central revocation while an otherwise valid stroke awaits finalization.
            click("Responder com gesto na tela")
            stroke(up = true)
            compose.runOnIdle { stop() }
            compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
            journey.acknowledge("Parou por aqui.")
            assertEquals(0, progress(db, profile.id))

            click("Responder com gesto na tela")
            stroke(up = true)
            click("Finalizar sequência")
            // The next question replaces this one at once, so the round itself is the confirmation.
            compose.waitUntil(15_000) {
                runCatching { compose.onAllNodes(hasText("Rodadas concluídas: 1/3")).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
            }
            compose.onNodeWithText("Rodadas concluídas: 1/3").performScrollTo().assertIsDisplayed()
            assertEquals(1, progress(db, profile.id))
        } finally {
            compose.runOnIdle {
                speech.close()
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                    .filter { it.packageName==context.packageName }.forEach {
                        it.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    }
            }
            db.close()
        }
    }

    private val journey = GestureGameJourneySupport(compose)
    private fun click(text: String) {
        journey.awaitActivityFocus()
        // Wait for the genuine confirmation gate to release; do not dismiss
        // or mutate the speech/visual state merely to advance the test.
        compose.waitUntil(22000){
            runCatching{compose.onAllNodes(hasText(text) and isEnabled()).fetchSemanticsNodes().size==1}.getOrDefault(false)
        }
        journey.awaitActivityFocus()
        compose.onNodeWithText(text).performScrollTo().assertIsEnabled().performClick()
    }
    private fun stroke(up: Boolean, short: Boolean = false) =
        journey.stroke(up, short, requireFocusedWindow = true)
    private fun progress(db: LocalDatabase, profile: String): Int = journey.progress(db, profile)
}

/** Shared real touchscreen injection and Room readback for the two quiz journeys. */
internal class GestureGameJourneySupport(private val compose: ComposeContentTestRule) {
    fun click(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()

    // Follow the actual modal contract: no touch injection through a result window.
    private fun nextNotice(messages: List<String>): String {
        var visible: String? = null
        // Sealing a copy with its password is slow on purpose; an emulator without hardware help takes over a minute.
        try { compose.waitUntil(180_000) {
            visible = messages.firstOrNull { message ->
                runCatching { compose.onAllNodes(hasText(message)).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
            }
            visible != null
        } } catch (e: Throwable) {
            val shown = runCatching { compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
                .flatMap { it.config[SemanticsProperties.Text] }.map { it.text } }.getOrDefault(emptyList())
            throw AssertionError("Aviso ausente: $messages; na tela: $shown", e)
        }
        val message = checkNotNull(visible)
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.onNodeWithText(magicNoticeKind(message).action).assertIsDisplayed().performClick()
        compose.waitForIdle()
        return message
    }

    fun acknowledge(vararg messages: String) {
        val pending = messages.toMutableList()
        while (pending.isNotEmpty()) pending.remove(nextNotice(pending))
    }

    /** A good result of a magic is written on the page; a window would cover the film. */
    fun onThePage(message: String) {
        compose.waitUntil(20_000) { runCatching { compose.onAllNodes(hasText(message)).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false) }
        compose.onNode(hasText(message) and hasAnyAncestor(isDialog())).assertDoesNotExist()
        compose.onNodeWithText(message).performScrollTo().assertIsDisplayed()
    }

    fun acknowledgeUntil(required: String, vararg optional: String) {
        val pending = (listOf(required) + optional).toMutableList()
        while (true) {
            val message = nextNotice(pending)
            if (message == required) return
            pending.remove(message)
        }
    }

    // Platform dialogs have a separate input window. Compose idleness alone
    // does not prove that Android has returned focus to the target Activity.
    fun awaitActivityFocus(): Rect {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val deadline=SystemClock.uptimeMillis()+10000L
        var frame:Rect?=null
        do {
            instrumentation.runOnMainSync {
                val activity=ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(Stage.RESUMED)
                    .singleOrNull{it.packageName==instrumentation.targetContext.packageName &&
                        it.window.decorView.hasWindowFocus() && it.window.decorView.isShown}
                frame=activity?.window?.decorView?.let{view->
                    Rect().also{view.getWindowVisibleDisplayFrame(it)}
                }?.takeIf{!it.isEmpty}
            }
            frame?.let{return it}
            SystemClock.sleep(50)
        }while(SystemClock.uptimeMillis()<deadline)
        var diagnostic=""
        instrumentation.runOnMainSync {
            val ctx=instrumentation.targetContext
            val pm=ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
            val km=ctx.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
            val activities=ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filter { it.packageName==ctx.packageName }
                .joinToString { "${it.javaClass.simpleName}:focus=${it.window.decorView.hasWindowFocus()},shown=${it.window.decorView.isShown}" }
            diagnostic="interactive=${pm.isInteractive},keyguard=${km.isKeyguardLocked},resumed=$activities"
        }
        error("A janela da Activity de teste não recuperou o foco; não injetar gestos. $diagnostic")
    }

    fun stroke(up: Boolean, short: Boolean = false, description:String="Área de treino simulado",
               requireFocusedWindow:Boolean=false) {
        if(requireFocusedWindow)awaitActivityFocus()
        val node=compose.onNodeWithContentDescription(description)
        node.performScrollTo()
        if(requireFocusedWindow)awaitActivityFocus()
        if(requireFocusedWindow)node.assertIsDisplayed()
        val pad = node.fetchSemanticsNode()
        val origin = pad.positionOnScreen
        var high = origin + Offset(pad.size.width / 2f, pad.size.height * .15f)
        var low = origin + Offset(pad.size.width / 2f, pad.size.height * .85f)
        if(requireFocusedWindow){
            val frame=awaitActivityFocus()
            val h=pad.size.height.toFloat()
            val margin=maxOf(4f,h*.02f)
            val visibleTop=maxOf(origin.y+margin,frame.top.toFloat()+margin)
            val visibleBottom=minOf(origin.y+h-margin,frame.bottom.toFloat()-margin)
            val span=h*.70f
            check(visibleBottom-visibleTop>=span){
                "Área visível insuficiente para preservar 70% do traçado: janela=$frame origem=$origin tamanho=${pad.size}"
            }
            val y=high.y.coerceIn(visibleTop,visibleBottom-span)
            high=Offset(high.x,y)
            low=Offset(low.x,y+span)
        }
        val first = if (up) low else high
        val last = if (up) high else low
        if(requireFocusedWindow){
            val frame=awaitActivityFocus()
            check(first.x.isFinite() && first.y.isFinite() && last.x.isFinite() && last.y.isFinite() &&
                frame.contains(first.x.toInt(),first.y.toInt()) &&
                frame.contains(last.x.toInt(),last.y.toInt())){
                "Área de treino fora da janela visível: início=$first fim=$last janela=$frame tamanho=${pad.size}"
            }
            android.util.Log.i("MMBR-V3T-Test","Gestos direcionados: janela=$frame início=$first fim=$last")
        }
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

    /** Draws a free form with real platform events; coordinates are fractions of the pad's shorter side from its centre. */
    fun draw(description: String, form: List<Offset>) {
        val node = compose.onNodeWithContentDescription(description)
        node.performScrollTo()
        // A story fills the screen in a window of its own: the window that has to be in front is the one with the pad.
        val view = (node.fetchSemanticsNode().root as ViewRootForTest).view
        compose.waitUntil(10_000) { view.hasWindowFocus() && view.isShown }
        compose.waitForIdle()
        val pad = node.fetchSemanticsNode()
        val center = pad.positionOnScreen + Offset(pad.size.width / 2f, pad.size.height / 2f)
        val side = minOf(pad.size.width, pad.size.height)
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, p: Offset) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, center.x + p.x * side, center.y + p.y * side, 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { InstrumentationRegistry.getInstrumentation().sendPointerSync(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN, form.first())
        form.drop(1).forEach { SystemClock.sleep(20); send(MotionEvent.ACTION_MOVE, it) }
        send(MotionEvent.ACTION_UP, form.last())
        compose.waitForIdle()
    }

    fun progress(db: LocalDatabase, profile: String): Int = runBlocking {
        db.dao().miniGames(profile).singleOrNull { it.kind == MiniGameKind.SPELL_QUIZ.name }?.rounds ?: 0
    }
}

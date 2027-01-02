package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

/** The wand in the games: hold, move, let go. The motion packets follow the documented protocol. */
@RunWith(AndroidJUnit4::class)
class WandPlayTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val profile = ProfileRow(UUID.randomUUID().toString(), "Aprendiz", "RIGHT")
    private val db = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
    private val wand = PretendWand()
    private val bindings = WandBindingVault(context)
    private val epoch = mutableIntStateOf(0)
    private lateinit var ble: BleLab
    private lateinit var binding: WandBinding
    private var index = 0
    private var serial = 0

    @Before fun prepare() {
        runBlocking { db.dao().createProfile(profile) }
        compose.runOnUiThread {
            epoch.intValue = authority.bindProfile(profile.id)
            ble = PretendWand.lab(authority, wand).also { it.open(PretendWand.choice(), false) }
        }
        compose.waitUntil(20_000) { ble.caster.subscribed }
        binding = checkNotNull(bindings.bind(wand.last.address(), profile.id) { true })
    }

    @After fun forget() {
        compose.runOnUiThread { ble.disconnect(); authority.revokeAll() }
        bindings.revoke(profile.id) { true }
        context.deleteSharedPreferences("physical_model_" + binding.modelScope)
        db.close()
    }

    private fun stop() { epoch.intValue = authority.revokeAll(); ble.endSession() }
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun waitText(text: String) = compose.waitUntil(30_000) { exists(hasText(text, substring = true)) }
    private fun tap(text: String) {
        val button = hasText(text) and hasClickAction() and isEnabled()
        compose.waitUntil(30_000) { exists(button) }
        compose.onNode(button).performScrollTo().performClick()
    }

    /** Ten packets of eight samples: at rest first, then the axis and the sense of each movement. */
    private fun samples(label: LabGesture?): List<IntArray> {
        serial++
        return List(80) { i ->
            val push = if (i < 8) 0 else 3000 + serial
            val s = intArrayOf(0, 0, 0, 0, 0, 2048)
            when (label) {
                LabGesture.UP -> s[0] = push
                LabGesture.DOWN -> s[0] = -push
                LabGesture.LEFT -> s[1] = push
                LabGesture.RIGHT -> s[1] = -push
                LabGesture.CIRCLE -> s[2] = push
                LabGesture.ZIGZAG -> s[2] = -push
                null -> { s[serial % 3] = push; s[3 + serial % 2] = push }
            }
            // No hand repeats itself exactly, and the lesson refuses the same reading twice.
            if (i >= 40) s[5] += serial * 5
            s
        }
    }
    private fun send(rows: List<IntArray>) = rows.chunked(8).forEachIndexed { at, batch ->
        val packet = ByteArray(4 + 12 * batch.size)
        packet[0] = 0x2c; packet[1] = index.toByte(); packet[2] = (index shr 8).toByte(); packet[3] = batch.size.toByte()
        batch.flatMap { it.toList() }.forEachIndexed { i, v -> packet[4 + 2 * i] = v.toByte(); packet[5 + 2 * i] = (v shr 8).toByte() }
        ble.caster.onNotification(wand.last, packet, SystemClock.elapsedRealtime() - 400 + at * 40)
        index = (index + batch.size) and 65535
    }
    private fun hold() {
        compose.runOnUiThread { wand.last.say(0x10, 15) }
        compose.waitUntil(30_000) { ble.caster.capturing && ble.caster.streaming && !ble.caster.occupied }
        SystemClock.sleep(450)
    }
    private fun make(label: LabGesture?) {
        hold()
        compose.runOnUiThread { send(samples(label)) }
        compose.runOnUiThread { wand.last.say(0x10, 0) }
        compose.waitUntil(30_000) { !ble.caster.capturing && !ble.caster.streaming }
    }
    private fun rest() {
        hold()
        compose.runOnUiThread { send(List(80) { intArrayOf(0, 0, 0, 0, 0, 2048) }) }
        compose.waitUntil(30_000) { !ble.caster.capturing && !ble.caster.streaming }
        compose.runOnUiThread { wand.last.say(0x10, 0) }
        compose.waitForIdle()
    }
    /** What a finished lesson leaves in the phone, without the thirty-six movements. */
    private fun teach() {
        fun capture() = IndexedImuCapture()
        fun fill(c: IndexedImuCapture, rows: List<IntArray>) = rows.chunked(8).forEachIndexed { at, b ->
            c.append(CasterReport.Imu(at * 8, b.map { ImuSample(it[0], it[1], it[2], it[3], it[4], it[5]) }), true, 1_000L + at * 40)
        }
        val still = checkNotNull(capture().also { fill(it, List(80) { intArrayOf(0, 0, 0, 0, 0, 2048) }) }.finishStationary())
        val templates = LabGesture.entries.associateWith { g -> checkNotNull(capture().also { fill(it, samples(g)) }.finish(still)) }
        assertTrue(PhysicalModelVault(context, binding.modelScope).save(PhysicalTemplateModel(1, templates, still)))
    }
    private fun show(onTeach: () -> Unit = {}, content: @Composable () -> Unit) = compose.setContent {
        MaterialTheme { CompositionLocalProvider(LocalWandPlay provides rememberWandPlay(ble.caster, profile.id, onTeach)) {
            Column(Modifier.verticalScroll(rememberScrollState())) { content() }
        } }
    }

    @Test fun theLessonTeachesTheWandAndItTrainsRightAfter() {
        val lesson = mutableStateOf(true)
        val attempts = mutableIntStateOf(0)
        show {
            if (lesson.value) { WandSession(ble.caster); WandLessonPanel(ble.caster, binding, {}, { lesson.value = false }) }
            else MovementTrainingPanel(db, profile, attempts.intValue, true, .85, authority, LabGesture.UP.id, {}) { attempts.intValue = db.dao().attempts(profile.id) }
        }
        waitText("Segure os quatro pontos da varinha.")
        rest()
        waitText("0 de 36 movimentos")
        val plan = WandLesson(PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 2048.0), 5.0))
        var done = 0
        while (true) {
            val step = plan.step ?: break
            make(step.label)
            plan.take(ImuFeature(List(96) { if (it == 0) done / 100.0 else 0.0 })); done++
            if (done < 36) waitText("$done de 36 movimentos")
        }
        waitText("A varinha aprendeu!")
        val model = checkNotNull(PhysicalModelVault(context, binding.modelScope).read())
        assertEquals(1, model.version)
        tap("Pronto")
        waitText("Movimento: cima")
    }

    @Test fun aLostConnectionContinuesTheLessonWhereItStopped() {
        show { key(ble.caster.connectionToken) { if (ble.caster.kind != null) { WandSession(ble.caster); WandLessonPanel(ble.caster, binding, {}, {}) } } }
        waitText("Segure os quatro pontos da varinha.")
        rest()
        waitText("0 de 36 movimentos")
        make(LabGesture.UP)
        waitText("1 de 36 movimentos")
        val before = ble.caster.connectionToken
        compose.runOnUiThread { ble.disconnect(); ble.open(PretendWand.choice(), false) }
        compose.waitUntil(20_000) { ble.caster.connectionToken != before && ble.caster.subscribed }
        waitText("Sua aula ficou guardada!")
        waitText("1 de 36 movimentos")
        rest()
        make(LabGesture.DOWN)
        waitText("2 de 36 movimentos")
    }

    @Test fun trainingStarsComeFromTheWandAndAWrongMovementIsOnlyAHint() {
        teach()
        val attempts = mutableIntStateOf(0)
        show { MovementTrainingPanel(db, profile, attempts.intValue, true, .85, authority, LabGesture.UP.id, {}) { attempts.intValue = db.dao().attempts(profile.id) } }
        waitText("Com a varinha: segure os quatro pontos")
        make(LabGesture.LEFT)
        waitText("Esse foi outro movimento.")
        make(null)
        waitText("A varinha não conhece esse movimento.")
        assertEquals(0, runBlocking { db.dao().attempts(profile.id) })
        val before = authority.generation()
        make(LabGesture.UP)
        waitText("Muito bem! Você fez o movimento.")
        val row = runBlocking { db.dao().recentPractice(profile.id) }.single()
        assertTrue(row.accepted && !row.simulated && row.gestureId == LabGesture.UP.id)
        assertEquals("Usar a varinha não encerra o jogo", before, authority.generation())
        assertNull("Um jogo nunca propõe acender lâmpadas", ble.caster.pendingSceneIntent)
    }

    @Test fun anAdventureIsPlayedFromTheFirstPathToTheSpellWithTheWand() {
        teach()
        val story = AdventureBook.stories.first()
        val speech = LocalSpeechLab(context, authority)
        try {
            show { AdditionalAdventurePanel(db, profile, speech, ::stop, epoch.intValue, .85, true, authority) }
            compose.runOnIdle { speech.applyPreferences(LocalPreferences(sound = false, reducedMotion = true)) }
            tap(story.title)
            waitText("Ou responda com a varinha")
            val first = story.node(runBlocking { db.dao().adventure(profile.id, story.id) }?.node ?: story.start)!!
            val at = first.choices.indexOfFirst { it.label == "Pelo caminho das pedras" }
            make(WandAnswer.of(first.choices.map { it.label })[at].single())
            waitText(story.node("bridge")!!.text)
            tap(SpellBook.byId("lumos")!!.name)
            for (gesture in CatalogueGuides.entries.getValue("lumos")) { waitText("Com a varinha: segure os quatro pontos"); make(gesture) }
            waitText(story.node("finish")!!.text)
            assertEquals("finish", runBlocking { db.dao().adventure(profile.id, story.id) }?.node)
        } finally { compose.runOnIdle { speech.close() } }
    }

    @Test fun aWandThatLearnedNothingOffersTheLessonAndAnotherOwnerPlaysWithTheFinger() {
        var asked = 0
        val owner = mutableStateOf(profile.id)
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalWandPlay provides rememberWandPlay(ble.caster, owner.value) { asked++ }) {
            Column(Modifier.verticalScroll(rememberScrollState())) { TouchTrainingPad(LabGesture.UP, true, {}, {}) }
        } } }
        tap("Ensinar a varinha")
        assertEquals(1, asked)
        compose.runOnIdle { owner.value = UUID.randomUUID().toString() }
        waitText("Esta varinha é de outra pessoa. Use o dedo.")
        compose.runOnIdle { assertFalse("Sem aprendizado nada é autorizado", ble.caster.authorized) }
    }

    @Test fun theSpellFillsTheScreenStopsEverythingAndLeavesByItself() {
        var closed = 0; var stopped = 0
        val open = mutableStateOf(true)
        compose.setContent { MaterialTheme { CompositionLocalProvider(LocalMagicMotion provides false) {
            if (open.value) SpellStage("lumos", true, "Continuar", { stopped++ }, { closed++; open.value = false }) {}
        } } }
        compose.onNodeWithText(SpellBook.byId("lumos")!!.name).assertIsDisplayed()
        compose.onNodeWithText("Parar tudo").assertIsDisplayed().performClick()
        compose.onNodeWithText("Continuar").assertIsDisplayed()
        assertEquals(1, stopped)
        compose.waitUntil(20_000) { closed == 1 }
    }
}

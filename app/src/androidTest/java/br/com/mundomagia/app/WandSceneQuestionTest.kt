package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.util.UUID
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** From the recognized spell to the question about the house, with a pretend wand and no real device. */
@RunWith(AndroidJUnit4::class)
class WandSceneQuestionTest {
    @get:Rule val compose = screenRule()
    private class Link : CasterGattLink {
        override val driver = DriverRegistry.builtIn.candidates().single { it.kind == CasterKind.WAND }
        override val hasBattery = false
        val writes = mutableListOf<ByteArray>()
        override fun address() = "02:00:00:00:00:77"
        override fun subscribe() = true
        override fun readBattery() = false
        override fun write(value: ByteArray): Boolean { writes.add(value.copyOf()); return true }
    }

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val definitions = context.getSharedPreferences("residential_scene_defs", Context.MODE_PRIVATE)
    private val bindings = WandBindingVault(context)
    private val profile = UUID.randomUUID().toString()
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val lab = CasterLab(authority, { true }, {})
    private val link = Link()
    // Nobody listens there: the house never answers, and nothing outside the phone is reached.
    private val scene = ResidentialScene("Hora de brincar", SceneProvider.HA, "https://10.0.2.2:9",
        listOf(ResidentialStep("light.mmb_question", true)), SceneWindow(0, 1439, "UTC"), "lumos", UUID.randomUUID().toString(), 1, profile)
    private var original: Set<String>? = null
    private lateinit var binding: WandBinding
    private var probedAt = 0L

    @Before fun prepare() {
        original = definitions.getStringSet("definitions", null)?.toSet()
        assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
        binding = checkNotNull(bindings.bind(link.address(), profile) { true })
        compose.runOnUiThread {
            authority.bindProfile(profile)
            lab.attach(link, 235)
            assertTrue(lab.grant(lab.connectionToken, authority.securityContext()))
            lab.subscribe(); lab.onSubscribed(link, true)
            lab.onNotification(link, byteArrayOf(0, 1, 2))
            probedAt = SystemClock.elapsedRealtime(); lab.ledProbe(); lab.onWritten(link, true); lab.setLedObserved(true)
        }
    }

    @After fun forget() {
        compose.runOnUiThread { lab.reset(); authority.revokeAll() }
        bindings.revoke(profile) { true }
        definitions.edit().apply { original?.let { putStringSet("definitions", it) } ?: remove("definitions") }.commit()
    }

    private fun show(speech: LocalSpeechLab? = null) {
        val epoch = mutableIntStateOf(0)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            ResidentialScenePanel(authority, epoch.intValue, lab::revoke, lab, binding, speech)
        } } }
    }
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()

    /** One "lumos" made of synthetic packets, through the same path of a real gesture. */
    private fun castLumos(onReceipt: (GestureAudioReceipt) -> Unit = {}) {
        val calibration = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 1000.0), 10.0)
        val base = SystemClock.elapsedRealtime() + 1_000
        val raw = List(36) { index -> ImuSample((index - 4).coerceAtLeast(0) * 100, 0, 0, 0, 0, 1000) }
        val capture = IndexedImuCapture()
        raw.chunked(12).forEachIndexed { index, packet -> capture.append(CasterReport.Imu(index * 12, packet), true, base + index * 120) }
        val feature = checkNotNull(capture.finishTimed(calibration))
        val model = PhysicalTemplateModel(1, LabGesture.entries.associateWith {
            if (it == LabGesture.UP) feature.feature else ImuFeature(List(96) { -.9 })
        }, calibration)
        val attempt = compose.runOnUiThread { checkNotNull(lab.openGestureSession(binding, model, null)) }
        // Two lights of the wand are at least 2.5 seconds apart; a fast phone would arrive before that.
        while (SystemClock.elapsedRealtime() <= maxOf(feature.lastPacketAt, probedAt + 2_600)) SystemClock.sleep(20)
        compose.runOnUiThread {
            assertEquals(LabGesture.UP, attempt.imu(feature, model, SystemClock.elapsedRealtime()))
            assertEquals("lumos", lab.finishOfficialGesture(attempt, binding, model.version, onReceipt))
        }
    }

    @Test fun theKeyIsWrittenBeforeTheSpellAndOneTapConfirms() {
        show()
        val key = hasText("Chave da casa (não fica guardada)") and hasSetTextAction()
        compose.waitUntil(20_000) { exists(key) }
        compose.onNode(key).performScrollTo().performTextInput("synthetic-question-key")
        castLumos()
        compose.waitUntil(10_000) { exists(hasText("Tem certeza?")) }
        // The answer light is still on its way to the wand: the tap waits for it instead of being refused.
        compose.runOnUiThread { assertTrue("a luz da resposta foi pedida", lab.busy) }
        compose.onNodeWithText("Sim, fazer a magia").performClick()
        compose.runOnUiThread { assertFalse(lab.sceneRunning) }
        compose.runOnUiThread { while (lab.busy) lab.onWritten(link, true) }
        compose.waitUntil(20_000) { exists(hasText("A cena não funcionou", substring = true)) }
        assertFalse(exists(hasText("Autorização recusada.")))
        // The key stays for the next spell, only while the page is open.
        compose.onNode(key).assert(SemanticsMatcher("com a chave") { it.config[androidx.compose.ui.semantics.SemanticsProperties.EditableText].text.isNotEmpty() })
    }

    /** The question used to end the film at once, so a spell tied to a scene of the house was never seen. */
    @Test fun theQuestionWaitsForTheFilmAndStillLeavesTimeToAnswer() {
        val speech = compose.runOnUiThread { LocalSpeechLab(context, authority, visualHostAvailable = true).also { it.applyPreferences(LocalPreferences(sound = false)) } }
        try {
            show(speech)
            val key = hasText("Chave da casa (não fica guardada)") and hasSetTextAction()
            compose.waitUntil(20_000) { exists(key) }
            compose.onNode(key).performScrollTo().performTextInput("synthetic-question-key")
            castLumos { speech.confirmGesture(it) }
            val cast = SystemClock.elapsedRealtime()
            compose.waitUntil(10_000) { speech.optionalVisualCue != null }
            // Nobody ends this film, so it gives way by itself before the question expires.
            while (SystemClock.elapsedRealtime() - cast < 5_000) {
                compose.waitForIdle()
                assertNotNull("O filme foi cortado", speech.optionalVisualCue)
                assertFalse(exists(hasText("Tem certeza?")))
                SystemClock.sleep(200)
            }
            // The screen of a test has its own clock, slower than the real one: it is moved to the moment the film gives way.
            compose.mainClock.advanceTimeBy(8_000)
            compose.waitUntil(6_000) { exists(hasText("Tem certeza?")) }
            assertNull(speech.optionalVisualCue)
            compose.onNodeWithText("Não").performClick()
        } finally { compose.runOnUiThread { speech.close() } }
    }

    @Test fun withoutTheKeyTheSpellAsksForItAndNoForgetsTheSpell() {
        show()
        castLumos()
        compose.waitUntil(10_000) { exists(hasText("Escreva a chave da casa e confirme.")) }
        assertFalse(exists(hasText("Tem certeza?")))
        compose.onNode(hasText("Conferir antes de usar")).assertIsNotEnabled()
        compose.onNode(hasText("Chave da casa (não fica guardada)") and hasSetTextAction()).performScrollTo().performTextInput("synthetic-question-key")
        compose.onNode(hasText("Conferir antes de usar")).performScrollTo().performClick()
        compose.waitUntil(10_000) { exists(hasText("Tem certeza?")) }
        compose.onNodeWithText("Não").performClick()
        compose.waitUntil(10_000) { !exists(hasText("Tem certeza?")) }
        compose.runOnUiThread { assertNull(lab.pendingSceneIntent) }
    }
}

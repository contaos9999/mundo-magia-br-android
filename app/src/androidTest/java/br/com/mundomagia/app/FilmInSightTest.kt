package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Nothing opens over a film, and what waited is shown after it. */
@RunWith(AndroidJUnit4::class)
class FilmInSightTest {
    @get:Rule val compose = screenRule()
    private fun exists(m: SemanticsMatcher) = runCatching { compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)
    private fun photo(name: String) {
        val folder = ApplicationProvider.getApplicationContext<Context>().getExternalFilesDir(null)
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()?.let { shot ->
            File(folder, "$name.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun theFilmOfTheSpellPlaysWithNoWindowOverIt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val profile = UUID.randomUUID().toString()
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.bindProfile(profile))
        val speech = compose.runOnUiThread { LocalSpeechLab(context, authority, visualHostAvailable = true).also { it.applyPreferences(LocalPreferences(sound = false)) } }
        val queue = mutableStateOf<MagicNoticeQueue?>(null)
        val stage = hasTestTag("spell-stage")
        val medal = "Nova conquista: primeira magia."
        fun stop() { epoch.intValue = authority.revokeAll() }
        try {
            compose.setContent { MaterialTheme { MagicNoticeScope(profile, motionAllowed = true) {
                queue.value = LocalMagicNoticeQueue.current
                OpenCasterAutomaticFeedback(speech.optionalVisualCue, authority, true, speech::dismissOptionalVisual, ::stop)
                MagicNoticeViewport { Column(Modifier.verticalScroll(rememberScrollState())) {
                    CataloguePracticePanel(checkNotNull(SpellBook.byId("lumos")), profile, speech, epoch.intValue, ::stop, .85, authority, true) { _, _, _ ->
                        // What a practice brings in the real app: a medal and a plain notice, both while the film plays.
                        checkNotNull(queue.value).offer(MagicNoticeEvent(-1, medal, MagicNoticeKind.ACHIEVEMENT))
                        checkNotNull(queue.value).offer(MagicNoticeEvent(-2, "Um recado qualquer", MagicNoticeKind.INFORMATION))
                        true
                    }
                } }
            } } }
            val journey = GestureGameJourneySupport(compose)
            journey.click("Começar")
            journey.stroke(up = true, description = "Área de treino simulado. Gesto cima", requireFocusedWindow = true)
            compose.waitUntil(15_000) { exists(stage) }
            compose.waitUntil(15_000) { checkNotNull(queue.value).count == 2 }
            val watched = SystemClock.elapsedRealtime()
            var seen = 0
            while (exists(stage)) {
                assertEquals("Uma janela abriu sobre o filme", 1, compose.onAllNodes(isDialog()).fetchSemanticsNodes().size)
                if (++seen == 4) photo("filme_sem_aviso")
                SystemClock.sleep(100)
                assertTrue("O filme não terminou", SystemClock.elapsedRealtime() - watched < 20_000)
            }
            assertTrue("O filme foi cortado", SystemClock.elapsedRealtime() - watched > 2_000)
            // The film is over: what waited comes now, once each, and the result of the practice is on the page.
            journey.acknowledge(medal, "Um recado qualquer")
            journey.onThePage(TRACE_KEPT)
            photo("depois_do_filme")
        } finally { compose.runOnUiThread { speech.close(); authority.revokeAll() } }
    }

    @Test fun onlyASafetyWarningMayCoverAFilmAndAStoryHoldsTheMedals() {
        var film by mutableStateOf(true); var story by mutableStateOf(false)
        lateinit var queue: MagicNoticeQueue
        compose.setContent { MaterialTheme { MagicNoticeScope("test") {
            queue = checkNotNull(LocalMagicNoticeQueue.current)
            if (film) MagicFilmHold()
            if (story) MagicSceneHold()
            MagicNoticeViewport { Text("Página") }
        } } }
        fun offer(id: Long, text: String, kind: MagicNoticeKind) = compose.runOnIdle { queue.offer(MagicNoticeEvent(id, text, kind)) }
        offer(1, "Medalha", MagicNoticeKind.ACHIEVEMENT); offer(2, "Problema", MagicNoticeKind.ERROR)
        compose.onNode(isDialog()).assertDoesNotExist()
        offer(3, "Segurança", MagicNoticeKind.CRITICAL)
        compose.onNodeWithText("Segurança").assertIsDisplayed()
        compose.onNodeWithText("Ciente do aviso").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle { film = false; story = true }
        compose.onNodeWithText("Problema").assertIsDisplayed()
        compose.onNodeWithText("Fechar").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle { story = false }
        compose.onNodeWithText("Medalha").assertIsDisplayed()
        compose.onNodeWithText("Continuar").performClick()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test fun whatGoesWellWithTheWandIsWrittenOnThePageAndAProblemStillOpensAWindow() {
        for (good in listOf("Sessão iniciada. Capture o primeiro movimento.", "Movimento reconhecido: cima.", "Identificação local: Lumos. Contou para as suas estrelas!")) assertTrue(good, wandWentWell(good))
        for (bad in listOf("", "Sessão recusada.", "Movimento recusado. Nenhum efeito.", "Sequência incompleta ou desconhecida.", "Não deu para começar. Tente de novo.")) assertFalse(bad, wandWentWell(bad))
    }
}

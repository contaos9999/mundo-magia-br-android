package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The adventures played by touch, with the saved progress read back from Room. */
@RunWith(AndroidJUnit4::class)
class AdventureJourneyTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val profile = ProfileRow(java.util.UUID.randomUUID().toString(), "Aprendiz", "RIGHT")
    private val db = Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()
        .also { runBlocking { it.dao().createProfile(profile) } }
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val epoch = mutableIntStateOf(authority.bindProfile(profile.id))
    private val journey = GestureGameJourneySupport(compose)
    private fun stop() { epoch.intValue = authority.revokeAll() }
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    // The limit only tells a stuck screen from a slow one: an emulator without a graphics card draws the stones many times slower than a phone.
    private fun waitText(text: String) = compose.waitUntil(90000) { exists(hasText(text)) }
    private fun tap(text: String) {
        val button = hasText(text) and hasClickAction() and isEnabled()
        compose.waitUntil(20000) { exists(button) }
        compose.onNode(button).performScrollTo().performClick()
    }
    private fun draw(gesture: LabGesture) {
        val pad = "Área de treino simulado. Gesto " + gesture.ptName()
        compose.waitUntil(20000) { exists(hasContentDescription(pad)) }
        journey.draw(pad, gesturePoints(gesture, Offset.Zero, .68f))
    }
    private fun cast(id: String) {
        tap(SpellBook.byId(id)!!.name)
        CatalogueGuides.entries.getValue(id).forEach(::draw)
    }
    private fun play(content: @Composable (LocalSpeechLab) -> Unit, steps: () -> Unit) {
        val speech = LocalSpeechLab(context, authority)
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content(speech) } } }
        compose.runOnIdle { speech.applyPreferences(LocalPreferences(sound = false, reducedMotion = true)) }
        try { steps() } finally { compose.runOnIdle { speech.close() }; db.close() }
    }

    @Test fun storyIsSolvedWithSpellsAndReadingAgainKeepsTheSavedEnding() {
        val story = AdventureBook.stories.first()
        fun saved() = runBlocking { db.dao().adventure(profile.id, story.id) }
        play({ AdditionalAdventurePanel(db, profile, it, ::stop, epoch.intValue, .85, true, authority) }) {
            tap(story.title)
            tap("Pelo caminho das pedras")
            waitText(story.node("bridge")!!.text)
            cast("nox")
            waitText("Assim fica mais escuro. Chame a luz!")
            assertEquals("bridge", saved()?.node)
            cast("lumos")
            waitText(story.node("finish")!!.text)
            assertEquals("finish", saved()?.node)
            tap("Pausar")
            tap("Continuar a história")
            tap("Reparo")
            tap("Fazer a magia sem desenhar")
            waitText(story.node("after")!!.text)
            tap("Atravessar até o castelo")
            waitText("Missão cumprida! Muito bem!")
            assertTrue(exists(hasText("Mais ", substring = true) and hasText(" para você!", substring = true)))
            assertEquals(listOf("story:garden-bridge:end"), runBlocking { db.dao().deeds(profile.id) }.map { it.deed }.filter { it.startsWith("story:") })
            val ending = saved()
            assertEquals("end", ending?.node)
            tap("Viver esta história de novo")
            tap("Pelo canteiro das flores")
            waitText(story.node("garden")!!.text)
            assertEquals(ending, saved())
            compose.onNodeWithText("Ver todas as histórias").assertIsDisplayed().performClick() // Always in sight, above what scrolls.
            waitText("1 de 2 finais")
        }
    }

    /** The next tap may come while the database is still busy with something else. */
    @Test fun aQuickTapRightAfterOpeningTheStoryStillWorks() {
        val story = AdventureBook.stories.first()
        play({ AdditionalAdventurePanel(db, profile, it, ::stop, epoch.intValue, .85, true, authority) }) {
            compose.waitUntil(20000) { exists(hasText(story.title) and hasClickAction()) }
            val held = CompletableDeferred<Unit>()
            val free = CompletableDeferred<Unit>()
            val busy = CoroutineScope(Dispatchers.IO).launch { db.withTransaction { held.complete(Unit); free.await() } }
            try {
                runBlocking { held.await() }
                tap(story.title)
                tap("Pelo caminho das pedras")
            } finally { free.complete(Unit) }
            runBlocking { busy.join() }
            waitText(story.node("bridge")!!.text)
            assertEquals("bridge", runBlocking { db.dao().adventure(profile.id, story.id) }?.node)
        }
    }

    @Test fun castleKeepsOldCreditsAndOnlyARightAnswerGivesTheNextOne() {
        val first = SchoolBook.allLessons.first()
        runBlocking { db.dao().recordSchoolCredit(SchoolCreditRow(profile.id, first.id, SchoolBook.rulesVersion, 7)) }
        val before = runBlocking { db.dao().schoolCredits(profile.id) }
        play({ SchoolPanel(db, profile, true, ::stop, it) }) {
            waitText("Lições concluídas: 1/28")
            // A place already visited opens for reading and gives nothing twice.
            tap(first.title)
            waitText(first.story)
            tap("Voltar ao mapa")
            assertEquals(before, runBlocking { db.dao().schoolCredits(profile.id) })
            val next = SchoolBook.progress(setOf(first.id)).nextLesson!!
            tap("Ir para: " + next.title)
            tap(next.options[(next.answer + 1) % 3])
            waitText("Ainda não. Tente outra resposta!")
            assertEquals(before, runBlocking { db.dao().schoolCredits(profile.id) })
            tap(next.options[next.answer])
            waitText("Muito bem! Sua nova medalha: " + next.medal + ".")
            val after = runBlocking { db.dao().schoolCredits(profile.id) }
            assertEquals(setOf(first.id, next.id), after.map { it.lessonId }.toSet())
            assertTrue(after.containsAll(before))
            tap("Voltar ao mapa")
            waitText("Lições concluídas: 2/28")
            // Closed places are shown, but do not open.
            compose.onNodeWithText("Abre depois do ano 3").performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun runesAreRepeatedInOrderAndPlayingAgainKeepsTheTrophy() {
        runBlocking { db.dao().saveMiniGame(MiniGameProgressRow(profile.id, MiniGameKind.SPELL_QUIZ.name, 3, false)) }
        fun rounds() = runBlocking { db.dao().miniGames(profile.id) }.associate { it.kind to it.rounds }
        play({ MiniGamesPanel(db, profile, it, epoch.intValue, ::stop, .85, true, authority) }) {
            waitText("Ganhe os outros dois primeiro")
            tap("Memória")
            waitText("Sua vez! Toque na mesma ordem.")
            tap("Accio")
            waitText("Quase! Olhe as pedras de novo.")
            repeat(3) { round ->
                val order = MiniGame(MiniGameKind.MEMORY, round).sequence()
                waitText("Memorize: " + order.joinToString(" · ") { SpellBook.byId(it)!!.name })
                waitText("Sua vez! Toque na mesma ordem.")
                order.forEach { tap(SpellBook.byId(it)!!.name) }
                compose.waitUntil(20000) { rounds()["MEMORY"] == round + 1 }
            }
            waitText("Você ganhou o troféu!")
            tap("Jogar de novo")
            waitText("Jogando de novo: 0/3")
            waitText("Sua vez! Toque na mesma ordem.")
            tap("Ver todos os jogos")
            waitText("Desafio mestre")
            assertFalse(exists(hasText("Ganhe os outros dois primeiro")))
            assertEquals(mapOf("SPELL_QUIZ" to 3, "MEMORY" to 3), rounds())
        }
    }

    @Test fun everyPlaceOfTheCastleHasItsOwnDrawing() {
        assertEquals(SchoolBook.allLessons.map { it.id }.toSet(), lessonPictures.keys)
        assertEquals(28, lessonPictures.values.toSet().size)
        assertEquals(SchoolBook.allLessons.size, (1..7).sumOf { SchoolBook.yearLessons(it).size })
        assertEquals(MiniGame.spells.toSet(), spellPictures.keys)
        db.close()
    }
}

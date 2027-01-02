package br.com.mundomagia.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.LocalPreferences
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test

/** The arrival, the castle as the menu, its two halls and its sound. */
class CastleTest {
    @get:Rule val compose = emptyScreenRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val store = LocalPreferencesStore(context)
    private lateinit var before: LocalPreferences

    @Before fun remember() { before = runBlocking { store.read() } }
    @After fun restore() { runBlocking { store.save(before) }; CastleGate.passed = true; CastleSoundChoice(context).save(true) }

    private fun open(gate: Boolean, still: Boolean = false, sound: Boolean = true): ActivityScenario<MainActivity> {
        runBlocking { store.save(LocalPreferences(sound = sound, reducedMotion = still)) }
        CastleGate.passed = !gate
        return ActivityScenario.launch(MainActivity::class.java)
    }
    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun wait(text: String) = compose.waitUntil(20_000) { shown(text) }
    private fun ActivityScenario<MainActivity>.photo(name: String) = onActivity { it.photo(name) }
    private fun touch(text: String) = compose.enter(text)

    @Test fun theGatesOpenOnceAndLeadToTheCastle() {
        open(gate = true).use { app ->
            wait("Entrar no castelo")
            compose.onNodeWithText("Mundo Magia BR").assertIsDisplayed()
            compose.waitForIdle()
            app.photo("castelo-1-portao.png")
            touch("Entrar no castelo")
            wait("Treinamento")
            assertTrue(CastleGate.passed)
            compose.onNodeWithText("O castelo").assertIsDisplayed()
            app.recreate()
            wait("Treinamento")
            assertFalse(shown("Entrar no castelo"))
        }
    }

    @Test fun theWalkCanBeSkippedByTouch() {
        open(gate = true).use {
            wait("Entrar no castelo")
            compose.waitForIdle()
            touch("Entrar no castelo")
            val skip = SemanticsMatcher("walk") { node -> node.config.getOrNull(SemanticsActions.OnClick)?.label == "Pular a entrada" }
            compose.waitUntil(5_000) { compose.onAllNodes(skip).fetchSemanticsNodes().isNotEmpty() || shown("Treinamento") }
            if (!shown("Treinamento")) compose.onNode(skip).performClick()
            compose.waitUntil(3_000) { shown("Treinamento") }
        }
    }

    @Test fun withLessMovementTheDoorOpensAtOnce() {
        open(gate = true, still = true).use {
            wait("Entrar no castelo")
            touch("Entrar no castelo")
            compose.waitForIdle()
            assertTrue(shown("Treinamento"))
        }
    }

    @Test fun everyDoorLeadsToItsPlaceAndBack() {
        open(gate = false).use { app ->
            wait("Treinamento")
            compose.waitForIdle()
            app.photo("castelo-2-menu.png")
            val places = mapOf("Efeitos" to "Caça aos símbolos", "Aventuras" to "Escola de magia", "Casa encantada" to "Quarto mágico",
                "Livro de feitiços" to "Abrir o livro", "Duelos" to "Arena local", "Treinamento" to "Prática gestual",
                "Varinha" to "Conectar a varinha", "Meu perfil" to "Companheiro mágico", "Ajustes" to "Televisões")
            assertEquals(castleDoors.size + castleButtons.size, places.size)
            for ((door, inside) in places) {
                // The list says the whole name of the place.
                touch(if (shown(door)) door else castleDoors.single { it.short == door }.title)
                wait(inside)
                compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed()
                touch("Voltar ao castelo")
                wait("Treinamento")
            }
        }
    }

    @Test fun duelsHoldTheMultiplayerAndTheTowerHoldsTelevisionsAndAbout() {
        open(gate = false).use { app ->
            wait("Treinamento")
            touch(if (shown("Duelos")) "Duelos" else "Duelos e Multiplayer"); wait("Duelo em rede")
            compose.waitForIdle()
            app.photo("castelo-3-duelos.png")
            touch("Duelo de treinamento"); wait("Voltar aos duelos")
            touch("Voltar aos duelos"); wait("Arena local")
            touch("Arena local"); wait("Voltar ao menu")
            touch("Voltar ao menu"); wait("Duelo em rede")
            touch("Voltar ao castelo"); wait("Treinamento")
            touch("Ajustes"); wait("Sobre")
            compose.waitForIdle()
            app.photo("castelo-4-ajustes.png")
            for (door in listOf("Televisões", "Sobre", "Configurações")) {
                touch(door); wait("Voltar aos ajustes")
                touch("Voltar aos ajustes"); wait("Sobre")
            }
        }
    }

    @Test fun theLibraryOpensTheBookAndTheCommonRoomWearsTheHouse() {
        val db = LocalDatabase.get(context)
        val id = java.util.UUID.randomUUID().toString()
        val chosen = ActiveProfileSelection(context)
        val previous = runBlocking { chosen.restore(db) }
        runBlocking { db.dao().createProfile(ProfileRow(id, "Nina Salão", "RIGHT", "ravenclaw")); chosen.save(id) }
        try {
            open(gate = false).use { app ->
                wait("Treinamento")
                touch("Livro de feitiços"); wait("Abrir o livro")
                compose.onNodeWithText("A biblioteca").assertIsDisplayed()
                compose.waitForIdle()
                app.photo("salas-1-biblioteca.png")
                touch("Abrir o livro"); wait("Voltar à biblioteca")
                touch("Voltar à biblioteca"); wait("Abrir o livro")
                touch("Voltar ao castelo"); wait("Treinamento")
                touch("Meu perfil"); wait("Salão da Corvinal")
                compose.onNodeWithText("Que bom te ver, Nina Salão!").assertIsDisplayed()
                compose.waitForIdle()
                app.photo("salas-2-corvinal.png")
                for (door in profileDoors) {
                    touch(door.title); wait("Voltar ao salão")
                    touch("Voltar ao salão"); wait("Salão da Corvinal")
                }
                touch("Voltar ao castelo"); wait("Treinamento")
            }
        } finally { chosen.save(previous); db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id=?", arrayOf<Any>(id)) }
    }

    /** With letters twice the size the hanging names become a list: nothing may be cut or out of reach. */
    @Test fun largeLettersKeepEveryDoorWithinReach() {
        // The screen is drawn inside an ordinary activity of the app.
        open(gate = false).use { app ->
            app.onActivity { activity ->
                activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                    setContent {
                        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                            MaterialTheme { androidx.compose.foundation.layout.Box { CastleMenu({}) {} } }
                        }
                    }
                })
            }
            for (door in castleDoors + castleButtons) {
                compose.waitUntil(10_000) { shown(door.title) }
                compose.onNode(hasText(door.title) and hasClickAction()).performScrollTo().assertIsDisplayed()
                    .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
            }
        }
    }

    @Test fun namesNeverCoverEachOther() {
        open(gate = false).use { app ->
            // The narrowest and lowest screen that still hangs the names over the picture, whatever the device is.
            app.onActivity { activity ->
                activity.setContentView(androidx.compose.ui.platform.ComposeView(activity).apply {
                    setContent {
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val fit = minOf(constraints.maxWidth / 332f, constraints.maxHeight / 602f)
                            CompositionLocalProvider(LocalDensity provides Density(fit, 1f)) {
                                MaterialTheme { Box(Modifier.size(331.dp, 601.dp).align(Alignment.Center)) { CastleMenu({}) {} } }
                            }
                        }
                    }
                })
            }
            compose.waitUntil(10_000) { shown("Duelos") }
            val boxes = castleDoors.map { compose.onNode(hasText(it.short) and hasClickAction()).assertHeightIsAtLeast(48.dp).fetchSemanticsNode().boundsInRoot }
            for (i in boxes.indices) for (j in 0 until i)
                assertFalse("${castleDoors[i].title} x ${castleDoors[j].title}", boxes[i].deflate(1f).overlaps(boxes[j].deflate(1f)))
        }
    }

    @Test fun pictureAlwaysCoversTheScreen() {
        for (area in listOf(Size(1440f, 3120f), Size(1080f, 1920f), Size(800f, 1280f), Size(300f, 1400f))) {
            val frame = pictureFrame(area)
            assertTrue("$area", frame.left <= .01f && frame.top <= .01f && frame.right >= area.width - .01f && frame.bottom >= area.height - .01f)
        }
        assertEquals(Offset(720f, 1560f), pictureFrame(Size(1440f, 3120f)).center)
    }

    @Test fun soundFollowsTheChoiceAndEndsWithTheScreen() {
        lateinit var sound: CastleSound
        val main = InstrumentationRegistry.getInstrumentation()
        open(gate = false, sound = false).use { app ->
            wait("Treinamento")
            compose.onNodeWithContentDescription("Trilha sonora").assertIsNotEnabled().assertIsOff()
            var ceiling = 0
            main.runOnMainSync {
                sound = CastleSound(context) { ceiling }
                sound.ambience(CastleAmbience.CASTLE)
                assertNull("Volume zero is silence", sound.playing)
                ceiling = 35
                sound.ambience(CastleAmbience.CASTLE)
                assertEquals(CastleAmbience.CASTLE, sound.playing)
                sound.play(CastleEffect.DOOR)
                sound.ambience(CastleAmbience.DUELS)
                assertEquals(CastleAmbience.DUELS, sound.playing)
                // A new music waits for the voice to end: asking for the speaker would silence the reading.
                sound.ambience(CastleAmbience.CASTLE, CastlePresence.UNDER_VOICE)
                assertNull(sound.playing)
                sound.ambience(CastleAmbience.CASTLE)
                assertEquals(CastleAmbience.CASTLE, sound.playing)
                sound.ambience(CastleAmbience.CASTLE, CastlePresence.UNDER_VOICE)
                assertEquals("The same music goes on, lower", CastleAmbience.CASTLE, sound.playing)
                sound.stop()
                assertTrue(sound.idle)
                // Straight after a silence of our own the music must come back.
                sound.ambience(CastleAmbience.CASTLE)
                assertEquals(CastleAmbience.CASTLE, sound.playing)
            }
            // The sound opens away from the screen and is really heard; the last request always wins.
            compose.waitUntil(60_000) { var heard = false; main.runOnMainSync { heard = sound.sounding }; heard }
            main.runOnMainSync {
                assertEquals(CastleAmbience.CASTLE, sound.playing)
                sound.stop()
                assertTrue(sound.idle)
                assertFalse(sound.sounding)
            }
            app.moveToState(Lifecycle.State.CREATED)
        }
        open(gate = false).use { app ->
            wait("Treinamento")
            compose.waitUntil(10_000) { var on = false; app.onActivity { on = it.castleSounding() }; on }
            compose.onNodeWithContentDescription("Trilha sonora").assertIsOn().performClick()
            compose.waitUntil(5_000) { var on = true; app.onActivity { on = it.castleSounding() }; !on }
            compose.onNodeWithContentDescription("Trilha sonora").assertIsOff().performClick()
            compose.waitUntil(5_000) { var on = false; app.onActivity { on = it.castleSounding() }; on }
            compose.onNodeWithContentDescription("Parada de emergência").performClick()
            app.onActivity { assertFalse(it.castleSounding()) }
            app.moveToState(Lifecycle.State.CREATED)
            app.onActivity { assertFalse(it.castleSounding()) }
        }
    }
}

package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.DuelFighter
import br.com.mundomagia.domain.DuelMove
import br.com.mundomagia.domain.DuelState
import br.com.mundomagia.domain.HouseCeremony
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Stage 4: the goblet only suggests a house, and the duel hall shows what the rules decided. */
@RunWith(AndroidJUnit4::class)
class HouseCeremonyScreenTest {
    @get:Rule val compose = screenRule()

    private fun shown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    private fun wait(text: String) = compose.waitUntil(20_000) { shown(text) }
    private fun touch(text: String) { wait(text); compose.onNodeWithText(text).performScrollTo().performClick() }
    private fun answer(house: String) = HouseCeremony.questions.forEach { q -> touch(q.answers.first { it.house == house }.text) }

    @Test fun theGobletAsksThinksAndTheWizardDecides() {
        val chosen = mutableListOf<String>()
        var closed = 0
        var stopped = 0
        compose.setContent { MaterialTheme { HouseCeremonyScreen(false, { stopped++ }, { chosen += it }) { closed++ } } }
        touch("Descobrir minha casa")
        answer("slytherin")
        wait("Esta é a minha casa")
        compose.onNodeWithText("Sonserina").assertIsDisplayed()
        compose.onNodeWithText("A casa de quem não desiste do que quer.").assertIsDisplayed()
        assertEquals("Nothing is chosen before the wizard says so", emptyList<String>(), chosen)
        touch("Perguntar de novo")
        answer("hufflepuff")
        wait("Esta é a minha casa")
        touch("Quero escolher eu mesmo")
        assertEquals(emptyList<String>(), chosen); assertEquals(1, closed)
        touch("Esta é a minha casa")
        assertEquals(listOf("hufflepuff"), chosen); assertEquals(2, closed)
        compose.onNodeWithContentDescription("Parada de emergência").performClick()
        assertEquals(1, stopped); assertEquals(3, closed)
    }

    @Test fun theHouseOfTheCeremonyGoesToTheNewProfile() {
        var saved: Triple<String, Boolean, String>? = null
        var heard = ""
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            ProfileEditor(null, true, { heard = it }, null) { name, left, house -> saved = Triple(name, left, house) }
        } } }
        compose.onNodeWithText("Apelido do perfil").performTextInput("Luna")
        touch("Continuar"); touch("Continuar")
        touch("Ir à cerimônia da casa")
        touch("Descobrir minha casa")
        answer("gryffindor")
        touch("Esta é a minha casa")
        compose.waitUntil(20_000) { !shown("Esta é a minha casa") }
        assertEquals("gryffindor", heard)
        touch("Criar perfil")
        assertEquals(Triple("Luna", false, "gryffindor"), saved)
    }

    @Test fun everyAnswerIsWithinReachWithLargeLetters() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MaterialTheme { HouseCeremonyScreen(false, {}, {}) {} }
            }
        }
        touch("Descobrir minha casa")
        for (question in HouseCeremony.questions) {
            wait(question.text)
            question.answers.forEach { compose.onNodeWithText(it.text).performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(48.dp) }
            touch(question.answers.first().text)
        }
        touch("Esta é a minha casa")
    }

    @Test fun theDuelHallTellsTheStoryOfEachMove() {
        val cues = mutableStateOf(emptyList<DuelCue>())
        val state = mutableStateOf(DuelState(DuelFighter("a"), DuelFighter("b")))
        compose.setContent { MaterialTheme { Column { DuelArenaScene(state.value, "Luna", "Téo", cues.value, if (state.value.second.life == 0) "Luna venceu!" else null, "Sua vez!", true) } } }
        compose.onNodeWithTag("duel-arena").assertIsDisplayed().assertHeightIsAtLeast(200.dp)
        compose.onNodeWithText("A arena está pronta.").assertExists()
        cues.value = listOf(DuelCue(1, true, DuelMove.ATTACK), DuelCue(2, false, DuelMove.DEFEND))
        compose.onNodeWithText("Luna atacou. Téo fez um escudo.").assertExists()
        state.value = DuelState(DuelFighter("a"), DuelFighter("b", 0))
        compose.onNodeWithText("Luna venceu!").assertExists()
    }
}

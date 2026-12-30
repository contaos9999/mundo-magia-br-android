package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualMissionTest {
    @get:Rule val compose = screenRule()
    private val journey = GestureGameJourneySupport(compose)

    @Test fun theHuntNeedsNoCameraFinishesOnlyWithTheThreeSymbolsAndStartsAgain() {
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { LocalVisualPanel(onStart = {}) } } }
        repeat(2) { round ->
            val hidden = hiddenSymbols(round)
            assertEquals(3, hidden.size)
            val empty = HidingPlace.entries.first { it !in hidden }
            compose.onNodeWithText("0 de 3 símbolos").assertExists()
            compose.onNodeWithContentDescription("Olhar " + empty.label).performScrollTo().performClick()
            compose.onNodeWithText("Aqui não tem nada. Procure o brilho!").assertExists()
            compose.onNodeWithText("0 de 3 símbolos").assertExists()
            hidden.entries.forEachIndexed { index, (place, symbol) ->
                compose.onNodeWithText("Procurar de novo").assertDoesNotExist()
                compose.onNodeWithContentDescription("Olhar " + place.label).performScrollTo().performClick()
                compose.onNodeWithContentDescription(effectName(symbol) + " em " + place.label).assertExists()
                if (index == 2) journey.acknowledge("Nova conquista: você achou os três símbolos!")
                compose.onNodeWithText("${index + 1} de 3 símbolos").assertExists()
            }
            journey.click("Procurar de novo")
        }
        assertNotEquals(hiddenSymbols(0), hiddenSymbols(1))
        repeat(12) { assertEquals(3, hiddenSymbols(it).size) }
    }
}

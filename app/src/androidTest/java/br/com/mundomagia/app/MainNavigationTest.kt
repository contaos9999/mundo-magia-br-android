package br.com.mundomagia.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test

class MainNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun returningHomeStopsSimulationAndKeepsEmergencyStopReachable() {
        val school = "Perfis, livro e escola"
        val stop = "Parar tudo, inclusive programação"
        fun openSchool() = compose.onNodeWithText(school).performScrollTo().performClick()
        fun assertHeading(title: String) {
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            compose.onNode(heading.and(hasText(title))).assertIsDisplayed()
        }

        assertHeading("Mundo Magia BR")
        openSchool()
        assertHeading(school)
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText("Sessão simulada iniciada").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(stop).assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

        assertHeading("Mundo Magia BR")
        openSchool()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText(stop).assertIsDisplayed().performClick()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
    }
}

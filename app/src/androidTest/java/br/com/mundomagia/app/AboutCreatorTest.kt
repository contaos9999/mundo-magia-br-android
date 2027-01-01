package br.com.mundomagia.app

import androidx.compose.ui.test.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AboutCreatorTest {
    @get:Rule val compose = activityRule<MainActivity>()

    private fun capture(name: String) {
        compose.waitForIdle()
        compose.runOnUiThread { compose.activity.photo(name) }
    }

    private fun openAbout() {
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Ajustes").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Ajustes").performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText("Sobre").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Sobre").performScrollTo()
        capture("sobre-menu.png")
        compose.onNodeWithText("Sobre").performClick()
    }

    @Test fun aboutOpensFromMenuShowsContentAndReturns() {
        openAbout()
        compose.onNodeWithContentDescription("Fotografia de $CREATOR_NAME").performScrollTo().assertIsDisplayed()
        capture("sobre-topo.png")
        for (text in creatorStory) compose.onNodeWithText(text).performScrollTo().assertIsDisplayed()
        capture("sobre-historia.png")
        compose.onNodeWithText(versionLabel()).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Criado em $PROJECT_YEAR").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("sem afiliação oficial", substring = true).performScrollTo().assertIsDisplayed()
        capture("sobre-rodape.png")
        compose.onNodeWithText("Voltar aos ajustes").performClick()
        compose.onNodeWithText("Sobre").performScrollTo().assertIsDisplayed()
    }

    @Test fun versionNamesTheCommitThatGeneratedTheApp() {
        assertEquals("Versão 5 · código e2c75f5 no GitHub", versionLabel("5", "e2c75f544386e429e4771d490f4232c69143c45f"))
        assertEquals("Versão 5", versionLabel("5", ""))
        assertTrue(BuildConfig.SOURCE_COMMIT.matches(Regex("[0-9a-f]{40}")))
    }

    @Test fun systemBackReturnsToMenu() {
        openAbout()
        // Back must be pressed only once the page is up: on the menu it closes the app.
        compose.onNodeWithText("Voltar aos ajustes").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Sobre").performScrollTo().assertIsDisplayed()
    }
}

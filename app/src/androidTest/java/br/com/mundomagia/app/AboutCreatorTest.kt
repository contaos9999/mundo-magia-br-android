package br.com.mundomagia.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AboutCreatorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun capture(name: String) {
        val folder = InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null) ?: return
        File(folder, name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }

    private fun openAbout() {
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
        compose.onNodeWithText("Voltar ao início").performClick()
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
        compose.onNodeWithText("Voltar ao início").assertIsDisplayed()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Sobre").performScrollTo().assertIsDisplayed()
    }
}

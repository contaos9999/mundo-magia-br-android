package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MagicHomeHeaderTest {
    @get:Rule val compose=createComposeRule()
    @Test fun heroHasOneHeadingAndOneImmediateStopAtLargeFontScale(){
        var stops=0
        compose.setContent {
            val density=LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density,2f)){
                MaterialTheme { MagicHomeHeader { stops++ } }
            }
        }
        compose.onNodeWithText("Mundo Magia BR").assertIsDisplayed()
        compose.onAllNodes(hasContentDescription("Parada de emergência")).assertCountEquals(1)
        compose.onNodeWithContentDescription("Parada de emergência")
            .assertIsDisplayed().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(1,stops) }
    }
}

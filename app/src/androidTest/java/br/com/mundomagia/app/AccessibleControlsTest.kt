package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.assertEquals

class AccessibleControlsTest {
    @get:Rule val compose=createComposeRule()
    @Test fun headingAndStopAtDoubleFontScale(){
        var calls=0
        compose.setContent {
            val density=LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density,2f)){
                MaterialTheme { Column {
                    AccessibleSectionTitle("Configurações locais")
                    AccessibleEmergencyStop { calls++ }
                } }
            }
        }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading).and(hasText("Configurações locais"))).assertIsDisplayed()
        compose.onNodeWithText("Parar tudo, inclusive programação").assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle{assertEquals(1,calls)}
    }
}

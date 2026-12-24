package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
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
        compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed().assertHasClickAction()
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle{assertEquals(1,calls)}
    }

    @Test fun settingsLabelsAreSingleInteractiveTargetsAtDoubleFontScale(){
        val value=mutableStateOf(br.com.mundomagia.domain.LocalPreferences(sound=false))
        compose.setContent {
            val density=LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density,2f)){
                MaterialTheme{
                    androidx.compose.foundation.layout.Column(
                        androidx.compose.ui.Modifier.verticalScroll(rememberScrollState())
                    ){
                        PreferencesPanel(value.value,true,{value.value=it},"Preferências carregadas")
                    }
                }
            }
        }
        compose.onNodeWithTag("localPreferenceNarration").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithTag("localPreferenceSpellAudio").performScrollTo().assertIsNotEnabled()
        compose.onNodeWithText("Áudio geral").performScrollTo()
            .assertHasClickAction().assertHeightIsAtLeast(48.dp).assertIsOff().performClick().assertIsOn()
        compose.onNodeWithTag("localPreferenceNarration").performScrollTo().assertIsEnabled()
        compose.onNodeWithTag("localPreferenceSpellAudio").performScrollTo().assertIsEnabled()
        compose.onNodeWithText("Reduzir movimento: ocultar câmera e AR, manter experiências estáticas")
            .performScrollTo().assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick().assertIsOn()
        compose.onNodeWithText("Muito rigorosa").performScrollTo()
            .assertHasClickAction().assertHeightIsAtLeast(48.dp).performClick().assertIsSelected()
        compose.runOnIdle{
            org.junit.Assert.assertTrue(value.value.sound)
            org.junit.Assert.assertTrue(value.value.reducedMotion)
            assertEquals(br.com.mundomagia.domain.Sensitivity.VERY_STRICT,value.value.sensitivity)
        }
    }
    @Test fun operationalCardsKeepIndependentActionsAtLargeFontScale(){
        var calls=0
        compose.setContent {
            val density=LocalDensity.current.density
            CompositionLocalProvider(LocalDensity provides Density(density,2f)){
                MaterialTheme {
                    MMBROptionGrid(listOf("Ação disponível","Ação bloqueada")) { label ->
                        androidx.compose.material3.Button(onClick={calls++},enabled=label=="Ação disponível") {
                            androidx.compose.material3.Text(label)
                        }
                    }
                }
            }
        }
        compose.onNodeWithText("Ação disponível").assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNodeWithText("Ação bloqueada").assertIsNotEnabled()
        compose.runOnIdle{assertEquals(1,calls)}
    }
}

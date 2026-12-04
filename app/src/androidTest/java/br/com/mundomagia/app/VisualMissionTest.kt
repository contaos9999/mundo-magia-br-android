package br.com.mundomagia.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VisualMissionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cameraUnavailableKeepsAnAccessibleLocalMissionThatCanFinishAndReset() {
        compose.setContent {
            MaterialTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LocalVisualPanel(onStart = {}, authority = br.com.mundomagia.domain.ProtectedSessionAuthority{1000L}, arEnabled = false)
                }
            }
        }
        compose.onNodeWithText("Iniciar missão espacial").assertDoesNotExist()
        compose.onNodeWithText("Modo 2D disponível sem câmera.").assertIsDisplayed()
        repeat(2) { compose.onNodeWithText("Luz imaginária").performScrollTo().performClick() }
        compose.onNodeWithText("Missão 2D concluída.").assertDoesNotExist()
        compose.onNodeWithText("Escudo imaginário").performScrollTo().performClick()
        compose.onNodeWithText("Flores imaginárias").performScrollTo().performClick()
        compose.onNodeWithText("Missão 2D concluída.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Flores geométricas").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Reiniciar missão").performScrollTo().performClick()
        compose.onNodeWithText("Missão 2D concluída.").assertDoesNotExist()
    }
}

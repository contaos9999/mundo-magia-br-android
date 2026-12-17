package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class NoticeTextTest {
    @get:Rule val compose=createComposeRule()
    @Test fun resultStaysUntilExplicitAcknowledgmentAndRepeatedActionCanBeShown(){
        val notice=NoticeState("");var message by notice
        compose.setContent{MaterialTheme{MagicNoticeScope("test"){Column(Modifier.fillMaxSize()){
            Text("Cabeçalho fixo")
            MagicNoticeViewport(Modifier.weight(1f).fillMaxWidth()){NoticeText(message,revision=notice.revision)}
        }}}}
        compose.runOnIdle{message="Perfil salvo."}
        compose.onNodeWithText("Perfil salvo.").assertIsDisplayed()
        compose.mainClock.autoAdvance=false
        compose.mainClock.advanceTimeBy(12000)
        compose.onNodeWithText("Perfil salvo.").assertIsDisplayed()
        compose.mainClock.autoAdvance=true
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Perfil salvo.").assertDoesNotExist()
        compose.runOnIdle{message="Perfil salvo."}
        compose.onNodeWithText("Perfil salvo.").assertIsDisplayed()
    }
    @Test fun securityWindowIsFirstAndFixedHeaderRemainsAccessible(){
        val first=NoticeState("");var message by first
        val security=NoticeState("");var warning by security
        var stopCount=0
        compose.setContent{MaterialTheme{MagicNoticeScope("test"){Column(Modifier.fillMaxSize()){
            AccessibleEmergencyStop{stopCount++}
            NoticeText(warning,revision=security.revision,critical=true)
            MagicNoticeViewport(Modifier.weight(1f).fillMaxWidth()){NoticeText(message,revision=first.revision)}
        }}}}
        compose.runOnIdle{message="Perfil salvo."}
        compose.onNodeWithText("Perfil salvo.").assertIsDisplayed()
        compose.runOnIdle{warning="Revogação não confirmada"}
        compose.onNodeWithText("Revogação não confirmada").assertIsDisplayed()
        compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed().performClick()
        compose.runOnIdle{check(stopCount==1)}
        compose.onNodeWithText("Ciente do aviso").performClick()
        compose.onNodeWithText("Perfil salvo.").assertIsDisplayed()
    }
    @Test fun instructionIsNotAResultWindow(){
        compose.setContent{MaterialTheme{NoticeText("Escolha o movimento",persistent=true)}}
        compose.onNodeWithText("Escolha o movimento").assertIsDisplayed()
        compose.onNodeWithText("OK").assertDoesNotExist()
    }
}

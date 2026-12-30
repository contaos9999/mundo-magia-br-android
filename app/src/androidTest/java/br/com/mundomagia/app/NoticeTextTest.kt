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
    @Test fun securityWindowIsFirstAndEmergencyRemainsReachableInsideDialog(){
        val first=NoticeState("");var message by first
        val security=NoticeState("");var warning by security
        var stopCount=0
        compose.setContent{MaterialTheme{MagicNoticeScope("test",onEmergency={stopCount++}){Column(Modifier.fillMaxSize()){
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
    @Test fun guidanceKeepsTheFullTextFoldedAndReadsOnlyTheShortSentence(){
        val spoken=mutableListOf<String>();var hasVoice by mutableStateOf(true)
        compose.setContent{MaterialTheme{CompositionLocalProvider(LocalMagicVoice provides MagicVoice({hasVoice},{t,_->spoken+=t},{})){
            MagicGuidance("Peça ajuda a um adulto.",details="Conexão com certificado conferido.")
        }}}
        compose.onNodeWithText("Peça ajuda a um adulto.").assertIsDisplayed()
        compose.onNodeWithText("Conexão com certificado conferido.").assertDoesNotExist()
        compose.onNodeWithText("Para o responsável",substring=true).performClick()
        compose.onNodeWithText("Conexão com certificado conferido.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Ouvir").performClick()
        compose.runOnIdle{check(spoken==listOf("Peça ajuda a um adulto."));hasVoice=false}
        compose.onNodeWithContentDescription("Ouvir").assertDoesNotExist()
    }
    @Test fun stepGuideAdvancesFoldsAndOpensAgain(){
        val id="test-"+System.nanoTime()
        compose.setContent{MaterialTheme{MagicStepGuide(id,touchGestureSteps)}}
        compose.onNodeWithText("Escolha um desenho.").assertIsDisplayed()
        compose.onNodeWithText("Próximo").performClick()
        compose.onNodeWithText("Voltar").performClick()
        compose.onNodeWithText("Escolha um desenho.").assertIsDisplayed()
        repeat(2){compose.onNodeWithText("Próximo").performClick()}
        compose.onNodeWithText("Já sei!").performClick()
        compose.onNodeWithText("Próximo").assertDoesNotExist()
        compose.onNodeWithText("Ver de novo como se faz").performClick()
        compose.onNodeWithText("Escolha um desenho.").assertIsDisplayed()
    }
}

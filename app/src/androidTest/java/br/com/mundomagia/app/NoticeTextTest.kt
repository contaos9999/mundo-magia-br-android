package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import org.junit.Rule
import org.junit.Test

class NoticeTextTest {
    @get:Rule val compose=screenRule()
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
    @Test fun anOpenResultIsNotRepeatedBehindItWhileTheNextWorkRuns(){
        val notice=NoticeState("");var message by notice;var busy by mutableStateOf(true)
        compose.setContent{MaterialTheme{NoticeText(message,revision=notice.revision,persistent=busy)}}
        compose.runOnIdle{message="Sala pronta!";busy=false}
        compose.onNodeWithText("Sala pronta!").assertIsDisplayed()
        compose.runOnIdle{busy=true}
        compose.onNodeWithText("Sala pronta!").assertIsDisplayed()
        compose.onNodeWithText("Entendi").performClick()
        compose.runOnIdle{message="Procurando a sala."}
        compose.onNodeWithText("Procurando a sala.").assertIsDisplayed()
        compose.onNodeWithText("Entendi").assertDoesNotExist()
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
    /** Opening the app with a saved profile silences the sound for an instant. That is not news for the player. */
    @Test fun soundSilencedWhileTheProfileLoadsDoesNotLeaveAFalseNotice(){
        lateinit var speech:LocalSpeechLab
        val on=br.com.mundomagia.domain.LocalPreferences(sound=true,spellSound=true,narrationSound=true)
        val silent="O som está desligado. Veja os desenhos e os textos."
        var open by mutableStateOf(false)
        compose.setContent{
            val context=androidx.compose.ui.platform.LocalContext.current
            speech=remember{LocalSpeechLab(context,br.com.mundomagia.domain.ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime))}
            MaterialTheme{MagicNoticeScope("test"){Column(Modifier.fillMaxSize()){MagicNoticeViewport(Modifier.weight(1f).fillMaxWidth()){Column{if(open)LocalSpeechPanel(speech)}}}}}
        }
        compose.runOnIdle{speech.applyPreferences(on);speech.applyPreferences(null);speech.applyPreferences(on);open=true}
        compose.waitForIdle()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNodeWithText(silent).assertDoesNotExist()
        // Really off: said on the page, without a window to close.
        compose.runOnIdle{speech.applyPreferences(on.copy(sound=false))}
        compose.onNodeWithText(silent).assertExists()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.runOnIdle{speech.close()}
    }
}

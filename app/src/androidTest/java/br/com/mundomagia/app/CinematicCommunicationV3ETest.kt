package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import org.junit.Rule
import org.junit.Test

class CinematicCommunicationV3ETest {
    @get:Rule val compose=screenRule()
    @Test fun distinctEqualResultsRequireDistinctAcknowledgments(){
        val queue=MagicNoticeQueue();var acknowledged=0
        queue.offer(MagicNoticeEvent(1,"Feitiço salvo.",MagicNoticeKind.SUCCESS,onAcknowledged={acknowledged++}))
        queue.offer(MagicNoticeEvent(2,"Feitiço salvo.",MagicNoticeKind.SUCCESS,onAcknowledged={acknowledged++}))
        check(queue.count==2);queue.acknowledge(1);check(queue.current?.id==2L&&acknowledged==1)
        queue.acknowledge(2);check(queue.current==null&&acknowledged==2)
    }
    @Test fun guidanceNeverClaimsSuccessAndNegativeResultsStayNonSuccess(){
        check(magicNoticeKind("Salve o perfil para continuar.")==MagicNoticeKind.INFORMATION)
        check(magicNoticeKind("Perfil salvo.")==MagicNoticeKind.SUCCESS)
        check(magicNoticeKind("Perfil não foi salvo.")==MagicNoticeKind.ERROR)
        check(magicNoticeKind("Confirmação pendente.")!=MagicNoticeKind.SUCCESS)
        check(magicNoticeKind("Falha no reconhecimento.")==MagicNoticeKind.ERROR)
        for(plain in listOf("O PIN não confere.","Não deu para começar. Tente de novo.","Por segurança, este pedido não foi feito.","A casa não respondeu. Confira o endereço e a chave."))
            check(magicNoticeKind(plain)==MagicNoticeKind.ATTENTION){plain}
        check(magicNoticeKind("Você conseguiu! Treino guardado.")!=MagicNoticeKind.ATTENTION)
    }
    @Test fun arenaResultsAreLocalizedAndNeverInvented(){
        check(magicRemoteOutcome("FIRST_WINS")=="Jogador 1 venceu")
        check(magicRemoteOutcome("SECOND_WINS")=="Jogador 2 venceu")
        check(magicRemoteOutcome("DRAW")=="Empate")
        check(magicRemoteOutcome(null)==null)
        check(magicRemoteOutcome("UNKNOWN")=="Resultado indisponível")
        check(magicTvOutcome(0)==null&&magicTvOutcome(3)=="Empate")
    }
    @Test fun arenaShowsActualLivesAndPortugueseResult(){
        compose.setContent{MaterialTheme{
            MagicArenaBoard("Jogador 1",36,true,"Jogador 2",0,false,5,"Jogador 1 venceu","Seu turno")
        }}
        compose.onNodeWithText("Jogador 1: 36 de vida (escudo)").assertIsDisplayed()
        compose.onNodeWithText("Jogador 2: 0 de vida").assertIsDisplayed()
        compose.onNodeWithText("Jogador 1 venceu").assertIsDisplayed()
    }
    @Test fun resultDialogHasEmergencyAndManualAcknowledgment(){
        val notice=NoticeState("");var message by notice;var stops=0
        compose.setContent{MaterialTheme{MagicNoticeScope("test",onEmergency={stops++}){
            MagicNoticeViewport(Modifier.fillMaxSize()){NoticeText(message,revision=notice.revision)}
        }}}
        compose.runOnIdle{message="Feitiço salvo."}
        compose.onNodeWithText("Feitiço salvo.").assertIsDisplayed()
        compose.onNodeWithContentDescription("Parada de emergência").performClick()
        compose.runOnIdle{check(stops==1)}
        compose.onNodeWithText("OK").performClick()
        compose.onNodeWithText("Feitiço salvo.").assertDoesNotExist()
    }
}

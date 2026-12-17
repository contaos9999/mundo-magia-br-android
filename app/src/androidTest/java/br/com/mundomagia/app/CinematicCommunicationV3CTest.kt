package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class CinematicCommunicationV3CTest {
    @get:Rule val compose=createComposeRule()
    @Test fun confirmationPreservesExplicitActionAndEmergency(){
        var confirmed=0;var stopped=0;var cancelled=0
        compose.setContent{MaterialTheme{MagicNoticeScope("test",onEmergency={stopped++}){
            var show by remember{mutableStateOf(true)}
            if(show)MagicConfirmDialog(onDismissRequest={cancelled++;show=false},title={Text("Confirmar ação")},text={Text("Ação real")},confirmButton={Button(onClick={confirmed++;show=false}){Text("Autorizar")}})
        }}}
        compose.onNodeWithText("Autorizar").assertIsDisplayed()
        compose.onNodeWithContentDescription("Parada de emergência").performClick()
        compose.runOnIdle{check(stopped==1&&cancelled==1&&confirmed==0)}
    }
    @Test fun pendingQueueIsNotDestroyedByConfirmation(){
        val q=MagicNoticeQueue()
        q.offer(MagicNoticeEvent(1,"Salvo",MagicNoticeKind.SUCCESS))
        q.beginConfirmation();check(q.confirmationCount==1&&q.current?.id==1L)
        q.endConfirmation();check(q.confirmationCount==0&&q.current?.id==1L)
        q.acknowledge(1);check(q.current==null)
    }
}

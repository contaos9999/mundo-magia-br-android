package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class CinematicCommunicationV3ETest {
    @get:Rule val compose=createComposeRule()
    @Test fun distinctEqualResultsRequireDistinctAcknowledgments(){
        val queue=MagicNoticeQueue();var acknowledged=0
        queue.offer(MagicNoticeEvent(1,"Feitiço salvo.",MagicNoticeKind.SUCCESS,onAcknowledged={acknowledged++}))
        queue.offer(MagicNoticeEvent(2,"Feitiço salvo.",MagicNoticeKind.SUCCESS,onAcknowledged={acknowledged++}))
        check(queue.count==2);queue.acknowledge(1);check(queue.current?.id==2L&&acknowledged==1)
        queue.acknowledge(2);check(queue.current==null&&acknowledged==2)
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

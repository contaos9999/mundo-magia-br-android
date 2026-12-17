package br.com.mundomagia.app

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Rule
import org.junit.Test

class NoticeTextTest {
    @get:Rule val compose=createComposeRule()
    @Test fun confirmationExpiresAndIdenticalNewEventRestartsTimer(){
        val notice=NoticeState("Sessões encerradas.")
        var message by notice
        compose.setContent{MaterialTheme{NoticeText(message,revision=notice.revision)}}
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.mainClock.autoAdvance=false
        compose.mainClock.advanceTimeBy(4800)
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(400)
        compose.onNodeWithText(message).assertDoesNotExist()
        compose.runOnIdle{message="Sessões encerradas."}
        compose.mainClock.advanceTimeByFrame()
        compose.onNodeWithText(message).assertIsDisplayed()
        compose.mainClock.advanceTimeBy(5200)
        compose.onNodeWithText(message).assertDoesNotExist()
    }
    @Test fun criticalOrActionableStateRemainsVisible(){
        compose.setContent{MaterialTheme{NoticeText("Revogação não confirmada",persistent=true)}}
        compose.mainClock.autoAdvance=false
        compose.mainClock.advanceTimeBy(10000)
        compose.onNodeWithText("Revogação não confirmada").assertIsDisplayed()
    }
}

package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalGestureContinuationJourneyTest {
    @get:Rule val compose=createComposeRule()
    @Test fun consecutiveFinalizedScreenGesturesDoNotStopAllButRevocationStillDoes(){
        val a=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch=mutableIntStateOf(a.bindProfile("profile"))
        var stops=0
        var answers=0
        fun stop(){stops++;epoch.intValue=a.revokeAll()}
        val journey=GestureGameJourneySupport(compose)
        compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
            VirtualSpellInputPanel("profile","retry",setOf("lumos","nox"),true,epoch.intValue,::stop,.85,a){
                _,_->answers++
            }
        }}}
        fun start()=journey.click("Responder com gesto na tela")
        fun finish(){journey.stroke(true);journey.click("Finalizar sequência");journey.acknowledge("Gesto reconhecido.")}
        start();finish()
        compose.runOnIdle{assertEquals(1,stops);assertEquals(1,answers)}
        start()
        compose.runOnIdle{assertEquals(1,stops)}
        finish()
        compose.runOnIdle{assertEquals(2,answers);stop()}
        start()
        compose.runOnIdle{assertEquals(3,stops)}
        journey.stroke(true)
        compose.runOnIdle{stop()}
        compose.onNodeWithText("Finalizar sequência").assertDoesNotExist()
        compose.runOnIdle{assertEquals(2,answers)}
    }
}

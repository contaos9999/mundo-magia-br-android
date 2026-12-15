package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import br.com.mundomagia.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

/** Private-only directed proof. Never synthesize or publish editorial recordings.
 * The public journey covers rejection and persistence; this test targets playback
 * before and after exactly one recognized branching gesture. */
class F19AAdventureNarrationMaterialTest {
    @get:Rule val compose=createComposeRule()
    @Test fun actualPackagedNodeNarrationFollowsGestureBranch(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val profile=ProfileRow(UUID.randomUUID().toString(),"Aventura F19A","RIGHT")
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch=mutableIntStateOf(authority.bindProfile(profile.id))
        val story=checkNotNull(AdventureBook.stories.find{it.id=="observatory"})
        val db=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
        val speech=LocalSpeechLab(context,authority)
        val journey=GestureGameJourneySupport(compose)
        fun stop(){epoch.intValue=authority.revokeAll();speech.stop()}
        fun shown(label:String){
            compose.waitUntil(10000){compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        fun playNode(id:String){
            val node=checkNotNull(story.node(id))
            shown(node.text)
            val text=checkNotNull(NarrationContent.texts()["adventure:"+story.id+":"+id])
            assertEquals(node.text,text)
            val hash=NarrationContent.key(text)
            context.assets.openFd("narration/"+hash+".ogg").use{assertTrue(it.length>0)}
            compose.runOnIdle{speech.applyPreferences(LocalPreferences(sound=true))}
            compose.onNodeWithText("Ouvir narração local").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10000){speech.speaking&&speech.status.startsWith("Narração pré-gerada offline")}
            // A real MediaPlayer completion, not merely a UI label or asset lookup.
            compose.waitUntil(90000){!speech.speaking&&speech.status=="Narração encerrada"}
            compose.runOnIdle{assertTrue(speech.acquisitionIdle())}
        }
        try{
            runBlocking{db.dao().createProfile(profile)}
            compose.setContent{MaterialTheme{Column(Modifier.verticalScroll(rememberScrollState())){
                AdditionalAdventurePanel(db,profile,speech,::stop,epoch.intValue,.85,true,authority,story.id)
            }}}
            shown(checkNotNull(story.node("start")).text)
            journey.click("Escada")
            playNode("stairs")
            // Disable optional gesture-confirmation audio for this single navigation step,
            // so the next observed playback can only be the explicit editorial narration.
            compose.runOnIdle{speech.applyPreferences(LocalPreferences(sound=false))}
            journey.click("Responder com gesto na tela")
            journey.stroke(true)
            journey.click("Finalizar sequência")
            shown(checkNotNull(story.node("star")).text)
            assertEquals("star",runBlocking{db.dao().adventure(profile.id,story.id)}?.node)
            playNode("star")
            assertNotEquals(NarrationContent.key(checkNotNull(story.node("stairs")).text),
                NarrationContent.key(checkNotNull(story.node("star")).text))
            // Central stop preserves progress and leaves acquisition idle.
            compose.runOnIdle{stop();assertTrue(speech.acquisitionIdle())}
            assertEquals("star",runBlocking{db.dao().adventure(profile.id,story.id)}?.node)
        }finally{
            compose.runOnIdle{authority.revokeAll();speech.close()}
            db.close()
        }
    }
}

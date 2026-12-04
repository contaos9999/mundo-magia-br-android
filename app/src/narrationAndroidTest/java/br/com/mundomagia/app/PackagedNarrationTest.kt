package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PackagedNarrationTest{
    @Test fun everyCanonicalClipIsPackagedAndPlaybackIsRevocable(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val keys=NarrationContent.texts().values.map(NarrationContent::key).toSet()
        val manifest=context.assets.open("narration/inventory.txt").bufferedReader().use{it.readLines().toSet()}
        assertEquals(keys,manifest)
        for(key in keys)context.assets.openFd("narration/"+key+".ogg").use{assertTrue(it.length>0)}
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        var lab:LocalSpeechLab?=null
        try{
            instrumentation.runOnMainSync{
                val speech=LocalSpeechLab(context,authority);lab=speech
                speech.applyPreferences(LocalPreferences(sound=true))
                assertTrue(speech.ttsReady)
                val clip=NarrationContent.texts().values.filter{it.length in 1..500}.maxBy{it.length}
                val security=authority.securityContext()
                speech.speakAuthorized(clip,security.copy(schemaVersion=0))
                assertFalse(speech.speaking)
                speech.speakAuthorized(clip,security)
                assertTrue(speech.speaking);assertTrue(speech.status.contains("offline"))
            }
            var playing=false
            val deadline=android.os.SystemClock.elapsedRealtime()+5000
            while(!playing&&android.os.SystemClock.elapsedRealtime()<deadline){
                instrumentation.runOnMainSync{
                    playing=lab!!.speaking&&lab!!.status.startsWith("Narração pré-gerada offline")
                    if(playing)authority.revokeAll()
                }
                if(!playing)Thread.sleep(50)
            }
            assertTrue("Não carregou o MediaPlayer real",playing)
            var revoked=false
            val revokedDeadline=android.os.SystemClock.elapsedRealtime()+2000
            while(!revoked&&android.os.SystemClock.elapsedRealtime()<revokedDeadline){
                instrumentation.runOnMainSync{revoked=!lab!!.speaking&&lab!!.status=="Contexto de áudio revogado"}
                if(!revoked)Thread.sleep(25)
            }
            assertTrue("Reprodução não encerrada após revogação central",revoked)
            instrumentation.runOnMainSync{
                lab!!.applyPreferences(LocalPreferences(sound=false))
                assertFalse(lab!!.speaking);assertFalse(lab!!.ttsReady)
                lab!!.speak(checkNotNull(SpellBook.byId("nox")))
                assertFalse(lab!!.speaking)
            }
        }finally{instrumentation.runOnMainSync{lab?.close()}}
    }
}

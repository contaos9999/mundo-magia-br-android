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
        authority.bindProfile("narration-contract-fixture")
        val security=authority.securityContext()
        val clip=NarrationContent.texts().values.filter{it.length in 1..500}.maxBy{it.length}
        var lab:LocalSpeechLab?=null
        try{
            instrumentation.runOnMainSync{
                val speech=LocalSpeechLab(context,authority);lab=speech
                speech.applyPreferences(LocalPreferences(sound=true))
                assertTrue(speech.ttsReady)
                for(bad in listOf(null,security.copy(schemaVersion=0),security.copy(schemaVersion=2),
                    security.copy(generation=-1),security.copy(profileId=""),security.copy(profileId="other"))){
                    speech.speakAuthorized(clip,bad)
                    assertFalse(speech.speaking)
                    assertEquals("Contexto de áudio indisponível",speech.status)
                }
                speech.speakAuthorized(clip,security)
                assertTrue(speech.speaking);assertTrue(speech.status.contains("offline"))
            }
            var playing=false
            val deadline=android.os.SystemClock.elapsedRealtime()+5000
            while(!playing&&android.os.SystemClock.elapsedRealtime()<deadline){
                instrumentation.runOnMainSync{
                    playing=lab!!.speaking&&lab!!.status.startsWith("Narração pré-gravada offline")
                    if (playing) {
                        val now=android.os.SystemClock.elapsedRealtime()
                        val empty=checkNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,now - 700,.85))
                        assertNull(empty.finish(now))
                        val attempt=checkNotNull(GestureSpellSession.official(authority,security,Source.SIMULATED,now - 700,.85))
                        val trace=TrajectoryRecognizer.fixture(LabGesture.UP,checkNotNull(security.profileId),now)
                        assertTrue(attempt.trace(trace,now))
                        assertEquals("lumos",attempt.finish(now))
                        authority.revokeAll()
                    }
                }
                if(!playing)Thread.sleep(50)
            }
            assertTrue("Não carregou o MediaPlayer real; status="+instrumentation.run { var state="";runOnMainSync{state=checkNotNull(lab).status};state },playing)
            var revoked=false
            val revokedDeadline=android.os.SystemClock.elapsedRealtime()+2000
            while(!revoked&&android.os.SystemClock.elapsedRealtime()<revokedDeadline){
                instrumentation.runOnMainSync{revoked=!lab!!.speaking&&lab!!.status=="Contexto de áudio revogado"}
                if(!revoked)Thread.sleep(25)
            }
            assertTrue("Reprodução não encerrada após revogação central",revoked)
            instrumentation.runOnMainSync{
                val speech=checkNotNull(lab)
                speech.speakAuthorized(clip,security)
                assertFalse(speech.speaking)
                assertEquals("Contexto de áudio indisponível",speech.status)
                val next=authority.securityContext()
                authority.bindProfile("narration-other-profile")
                speech.speakAuthorized(clip,next)
                assertFalse(speech.speaking)
                assertEquals("Contexto de áudio indisponível",speech.status)
                lab!!.applyPreferences(LocalPreferences(sound=false))
                assertFalse(lab!!.speaking);assertFalse(lab!!.ttsReady)
                lab!!.speak(checkNotNull(SpellBook.byId("nox")))
                assertFalse(lab!!.speaking)
            }
        }finally{instrumentation.runOnMainSync{lab?.close()}}
    }
    @Test fun versionedSpellAndGuidePromptsPlayActualPackagedAudioAndRejectIncompatibleDelivery(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        authority.bindProfile("prompt-contract")
        val security=authority.securityContext()
        val spell=checkNotNull(SpellBook.byId("lumos"))
        var lab:LocalSpeechLab?=null
        try{
            instrumentation.runOnMainSync{
                lab=LocalSpeechLab(context,authority).also{it.applyPreferences(LocalPreferences(sound=true))}
            }
            for(prompt in listOf(NarrationContent.spellPrompt(spell),NarrationContent.guidePrompt(spell))){
                instrumentation.runOnMainSync{
                    val speech=checkNotNull(lab)
                    for(bad in listOf(null,prompt.copy(schemaVersion=0),prompt.copy(schemaVersion=2),prompt.copy(text="Incorreto"))){
                        speech.speakPromptAuthorized(bad,security)
                        assertTrue(speech.acquisitionIdle())
                    }
                    if(prompt.contentId.startsWith("spell:"))speech.speak(spell) else speech.speakGuide(spell)
                }
                val deadline=android.os.SystemClock.elapsedRealtime()+5000
                var playing=false
                while(!playing&&android.os.SystemClock.elapsedRealtime()<deadline){
                    instrumentation.runOnMainSync{
                        val speech=checkNotNull(lab)
                        playing=speech.speaking&&speech.status.startsWith("Narração pré-gravada offline")
                    }
                    if(!playing)Thread.sleep(25)
                }
                assertTrue("Conteúdo não reproduzido pelo MediaPlayer: "+prompt.contentId+"; status="+instrumentation.run { var state="";runOnMainSync{state=checkNotNull(lab).status};state },playing)
                instrumentation.runOnMainSync{checkNotNull(lab).stop();assertTrue(checkNotNull(lab).acquisitionIdle())}
            }
        }finally{instrumentation.runOnMainSync{lab?.close()}}
    }
}

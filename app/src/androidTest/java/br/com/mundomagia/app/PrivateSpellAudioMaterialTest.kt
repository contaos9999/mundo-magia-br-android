package br.com.mundomagia.app

import android.content.Context
import android.net.ConnectivityManager
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Explicit opt-in on a dedicated offline emulator, never on public CI with
 * copyrighted assets. Real Android MediaPlayer, approved private ZIP, virtual
 * gestures only. Timing here is start() return, not microphone/acoustic onset.
 */
@RunWith(AndroidJUnit4::class)
class PrivateSpellAudioMaterialTest {
    @Test fun all62ApprovedRecordingsFollowValidatedLocalGestureExactlyOnceOffline() {
        val runner=InstrumentationRegistry.getInstrumentation()
        assumeTrue("Private laboratory only",InstrumentationRegistry.getArguments().getString("mmbrPrivateSpellAudio")=="true")
        val context=runner.targetContext
        val connectivity=context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        assertNull("Disable networking on a dedicated emulator first",connectivity.activeNetwork)
        assertTrue("Audio must be allowed by the responsible adult on the test emulator",ParentPinVault(context).audioCeiling()>0)
        val archive=File(context.filesDir,"mmbr62-approved-test.zip")
        assertTrue("Supply exact approved ZIP privately via run-as",archive.isFile)
        assertTrue(archive.inputStream().use{PrivateSpellAudioLibrary(context).install(it)})
        val profile="catalogue62-private-fixture"
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        authority.bindProfile(profile)
        var lab:LocalSpeechLab?=null
        val timings=mutableListOf<Long>()
        val progressTimings=mutableListOf<Long>()
        fun read():SpellPlaybackObservation? {
            var observed:SpellPlaybackObservation?=null
            runner.runOnMainSync{observed=lab!!.lastSpellPlayback}
            return observed
        }
        fun waitFor(predicate:(SpellPlaybackObservation?)->Boolean):SpellPlaybackObservation {
            val until=SystemClock.elapsedRealtime()+12000
            while(SystemClock.elapsedRealtime()<until){
                val value=read()
                if(predicate(value))return checkNotNull(value)
                Thread.sleep(10)
            }
            throw AssertionError("Private MediaPlayer event did not complete: "+read()?.spellId)
        }
        ActivityScenario.launch(MainActivity::class.java).use{scenario->
            try{
                scenario.onActivity{activity->
                    lab=LocalSpeechLab(activity,authority).also{it.applyPreferences(LocalPreferences(sound=true))}
                }
                for(record in CanonicalSpell62.records){
                    assertNull("Offline condition changed",connectivity.activeNetwork)
                    val before=read()?.count?:0L
                    var event:LocalTrainingSpellEvent?=null
                    runner.runOnMainSync{
                        val original=authority.securityContext()
                        val now=SystemClock.elapsedRealtime()
                        val attempt=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-5000,.85))
                        for((index,gesture) in record.steps.withIndex()){
                            val end=now-(record.steps.lastIndex-index)*1000L
                            assertTrue(record.spell.id,attempt.trace(TrajectoryRecognizer.fixture(gesture,profile,end),end))
                        }
                        val completedAt=SystemClock.elapsedRealtime()
                        val accepted=checkNotNull(attempt.finishLocalEvent(completedAt));event=accepted
                        val consumer=LocalTrainingSpellConsumer(attempt.localEventSessionId,profile,CatalogueGuides.entries.keys,original,authority)
                        val id=checkNotNull(consumer.consume(accepted,completedAt))
                        assertEquals(record.spell.id,id)
                        assertNull(consumer.consume(accepted,completedAt))
                        val receipt=checkNotNull(accepted.audioReceipt)
                        assertFalse(lab!!.gestureConfirmationBusy)
                        lab!!.confirmGesture(receipt)
                        assertTrue(lab!!.gestureConfirmationBusy)
                        // Duplicate during preparation must not interrupt or start another clip.
                        lab!!.confirmGesture(receipt)
                    }
                    val result=waitFor{it!=null&&it.count>before&&it.completed}
                    assertEquals(before+1,result.count)
                    assertEquals(record.spell.id,result.spellId)
                    assertEquals(event!!.envelope.monotonicTimeMs,result.issuedAt)
                    val elapsed=result.startReturnedAt-checkNotNull(result.issuedAt)
                    val progress=checkNotNull(result.firstMediaProgressAt){"Android player never reported advancing media position for "+result.spellId}-checkNotNull(result.issuedAt)
                    assertTrue(progress>=elapsed);progressTimings+=progress
                    assertTrue(elapsed>=0)
                    timings+=elapsed
                    android.util.Log.i("MMBR62_PRIVATE","spell_id="+record.spell.id+" request_ms="+elapsed+" media_progress_ms="+progress+" completed="+result.completed)
                    runner.runOnMainSync{
                        assertFalse(lab!!.gestureConfirmationBusy)
                        val e=checkNotNull(event)
                        lab!!.confirmGesture(checkNotNull(e.audioReceipt))
                    }
                    Thread.sleep(100)
                    assertEquals(result.count,read()!!.count)
                }
                // Real private playback: a short first clip must complete before a queued
                // independent second receipt, with no replacement or overlap.
                fun emit(id:String){
                    val original=authority.securityContext()
                    val now=SystemClock.elapsedRealtime()
                    val record=checkNotNull(CanonicalSpell62.find(id))
                    val attempt=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-5000,.85))
                    for((index,gesture) in record.steps.withIndex()){
                        val end=now-(record.steps.lastIndex-index)*1000L
                        assertTrue(attempt.trace(TrajectoryRecognizer.fixture(gesture,profile,end),end))
                    }
                    lab!!.confirmGesture(checkNotNull(attempt.finishLocalEvent(SystemClock.elapsedRealtime())?.audioReceipt))
                }
                fun completionCount():Long {
                    var result=0L;runner.runOnMainSync{result=lab!!.completedConfirmationCount};return result
                }
                fun expirationCount():Long {
                    var result=0L;runner.runOnMainSync{result=lab!!.expiredConfirmationCount};return result
                }
                val beforePair=checkNotNull(read()).count
                val completedBeforePair=completionCount()
                runner.runOnMainSync{emit("lumos")}
                waitFor{it!=null&&it.count==beforePair+1&&it.spellId=="lumos"&&!it.completed}
                runner.runOnMainSync{emit("nox")}
                val second=waitFor{it!=null&&it.count==beforePair+2&&it.spellId=="nox"&&it.completed}
                assertEquals(completedBeforePair+2,completionCount())
                assertNotNull(second.firstMediaProgressAt)
                // A long recording cannot be completed and followed within the
                // 1000ms event lifetime. Expire the new sound explicitly, never
                // cut the already playing first recording or play stale feedback.
                val beforeLong=checkNotNull(read()).count
                val completedBeforeLong=completionCount()
                val expiredBeforeLong=expirationCount()
                runner.runOnMainSync{emit("arania_exumai")}
                waitFor{it!=null&&it.count==beforeLong+1&&it.spellId=="arania_exumai"&&!it.completed}
                runner.runOnMainSync{emit("nox")}
                waitFor{it!=null&&it.count==beforeLong+1&&it.spellId=="arania_exumai"&&it.completed}
                assertEquals(completedBeforeLong+1,completionCount())
                assertEquals(expiredBeforeLong+1,expirationCount())
                assertEquals(beforeLong+1,checkNotNull(read()).count)
                android.util.Log.i("MMBR62_PRIVATE","successive_short_pair_completed=2 long_pair_expired=1 first_preserved=true")
                val count=checkNotNull(read()).count
                runner.runOnMainSync{
                    val original=authority.securityContext();val now=SystemClock.elapsedRealtime()
                    val rejected=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-1000,.85))
                    assertFalse(rejected.trace(TrajectoryRecognizer.fixture(LabGesture.UP,profile,now,false),now))
                    assertNull(rejected.finishLocalEvent(now))
                    val prefix=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-2000,.85))
                    assertTrue(prefix.trace(TrajectoryRecognizer.fixture(LabGesture.UP,profile,now-1000),now-1000))
                    assertTrue(prefix.trace(TrajectoryRecognizer.fixture(LabGesture.UP,profile,now),now))
                    assertNull(prefix.finishLocalEvent(now))
                    val cancelled=checkNotNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-1000,.85))
                    cancelled.cancel();assertNull(cancelled.finishLocalEvent(now))
                    fun lumos(at:Long,ctx:SecurityContext):GestureAudioReceipt {
                        val session=checkNotNull(GestureSpellSession.official(authority,ctx,Source.SIMULATED,at-1000,.85))
                        assertTrue(session.trace(TrajectoryRecognizer.fixture(LabGesture.UP,profile,at),at))
                        return checkNotNull(session.finishLocalEvent(at)?.audioReceipt)
                    }
                    assertNull(GestureSpellSession.official(authority,original,Source.SIMULATED,now-1000,.85,setOf("avis")))
                    lab!!.confirmGesture(lumos(now-2000,original))
                    val revoked=lumos(now,original)
                    authority.revokeAll()
                    lab!!.confirmGesture(revoked)
                    lab!!.applyPreferences(LocalPreferences(sound=false))
                    lab!!.confirmGesture(lumos(SystemClock.elapsedRealtime(),authority.securityContext()))
                }
                Thread.sleep(1200)
                assertEquals(count,read()!!.count)
                assertEquals(62,timings.size)
                assertEquals(62,progressTimings.size)
                val media=progressTimings.sorted()
                android.util.Log.i("MMBR62_PRIVATE","media_progress_proxy count=62 median_ms="+((media[30]+media[31])/2.0)+" p95_ms="+media[58]+" acoustic_onset_claim=false")
                val sorted=timings.sorted()
                val median=(sorted[30]+sorted[31])/2.0
                val p95=sorted[kotlin.math.ceil(sorted.size*.95).toInt()-1]
                android.util.Log.i("MMBR62_PRIVATE","start_request_proxy count=62 median_ms="+median+" p95_ms="+p95+" physical_claim=false")
                assertTrue("MediaPlayer start-request median above 100ms: "+median,median<=100.0)
                assertTrue("MediaPlayer start-request P95 above 200ms: "+p95,p95<=200L)
            }finally{runner.runOnMainSync{lab?.close()}}
        }
    }
}

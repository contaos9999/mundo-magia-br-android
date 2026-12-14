package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class GestureAudioReceiptTest {
    private fun event(authority:ProtectedSessionAuthority,now:Long,id:String="lumos"):LocalTrainingSpellEvent {
        val ctx=authority.securityContext()
        val attempt=assertNotNull(GestureSpellSession.official(authority,ctx,Source.SIMULATED,now-5000,.85))
        val steps=CatalogueGuides.entries.getValue(id)
        for((index,gesture) in steps.withIndex()){
            val end=now-(steps.lastIndex-index)*1000L
            assertTrue(attempt.trace(TrajectoryRecognizer.fixture(gesture,checkNotNull(ctx.profileId),end),end))
        }
        val result=assertNotNull(attempt.finishLocalEvent(now))
        assertNull(attempt.finishLocalEvent(now))
        return result
    }

    @Test fun eachFinalizedOfficialGestureProducesExactlyOneAuthorityBoundAudioReceipt(){
        val a=ProtectedSessionAuthority{10000L};a.bindProfile("profile")
        val other=ProtectedSessionAuthority{10000L};other.bindProfile("profile")
        val gate=SpellAudioEventGate()
        for(record in CanonicalSpell62.records){
            val e=event(a,10000,record.spell.id)
            val receipt=assertNotNull(e.audioReceipt)
            assertNull(gate.accept(receipt,other,10000))
            assertEquals(record,gate.accept(receipt,a,10000))
            assertNull(SpellAudioEventGate().accept(receipt,a,10000))
        }
        assertNotNull(gate.accept(assertNotNull(event(a,10000).audioReceipt),a,10000))
    }

    @Test fun staleRevokedAndAlteredEventsCannotConfirm(){
        val a=ProtectedSessionAuthority{10000L};a.bindProfile("profile")
        val ctx=a.securityContext()
        val e=event(a,10000)
        val r=assertNotNull(e.audioReceipt)
        val c=LocalTrainingSpellConsumer(e.envelope.sessionId,"profile",CatalogueGuides.entries.keys,ctx,a)
        assertNull(c.consume(e.copy(spellId="nox"),10000))
        assertNull(c.consume(e.copy(envelope=e.envelope.copy(eventId="forged")),10000))
        assertEquals("lumos",c.consume(e,10000))
        assertNull(SpellAudioEventGate().accept(r,a,11001))
        a.revokeAll()
        assertNull(SpellAudioEventGate().accept(r,a,10000))
    }

    @Test fun guideButtonsCancellationAndPartialTraceCannotProduceReceipt(){
        val a=ProtectedSessionAuthority{10000L};a.bindProfile("profile")
        val ctx=a.securityContext()
        fun guide(id:String,input:CatalogueInput)=assertNotNull(CataloguePractice.open(CatalogueGuides.deliver(id),id,"profile",8000,input,ctx,a))
        val choice=guide("lumos",CatalogueInput.STEP_CHOICE)
        assertEquals(CataloguePracticeResult.COMPLETED,choice.choose(LabGesture.UP,"profile",10000))
        assertNull(choice.confirmedAudio(a,ctx,10000))
        val partial=guide("alohomora",CatalogueInput.TRACE)
        assertEquals(CataloguePracticeResult.STEP_ACCEPTED,partial.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"profile",9000),9000,.85))
        partial.cancel()
        assertNull(partial.confirmedAudio(a,ctx,10000))
        val trace=guide("lumos",CatalogueInput.TRACE)
        assertEquals(CataloguePracticeResult.COMPLETED,trace.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"profile",10000),10000,.85))
        val other=ProtectedSessionAuthority{10000L};other.bindProfile("profile")
        assertNull(trace.confirmedAudio(other,other.securityContext(),10000))
        val r=assertNotNull(trace.confirmedAudio(a,ctx,10000))
        assertNull(trace.confirmedAudio(a,ctx,10000))
        assertEquals("lumos",SpellAudioEventGate().accept(r,a,10000)?.spell?.id)
    }
}

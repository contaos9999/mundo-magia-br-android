package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class LocalGestureContinuationTest {
    private fun receipt(a:ProtectedSessionAuthority,now:Long):GestureAudioReceipt{
        val ctx=a.securityContext()
        val attempt=assertNotNull(GestureSpellSession.official(a,ctx,Source.SIMULATED,now-1000,.85))
        assertTrue(attempt.trace(TrajectoryRecognizer.fixture(LabGesture.UP,checkNotNull(ctx.profileId),now),now))
        return assertNotNull(attempt.finishLocalEvent(now)?.audioReceipt)
    }
    @Test fun sameProfileFinalizedLocalReceiptPermitsExactlyOneRetryWithoutGrant(){
        val a=ProtectedSessionAuthority{10000L};a.bindProfile("profile")
        val generation=a.generation()
        val r=receipt(a,10000)
        assertTrue(a.continueLocalGesture(r,"profile"))
        assertEquals(generation,a.generation())
        assertFalse(a.continueLocalGesture(r,"profile"))
        // The audio claim is independent of the continuation.
        assertEquals("lumos",SpellAudioEventGate().accept(r,a,10000)?.spell?.id)
        assertFalse(a.continueLocalGesture(null,"profile"))
    }
    @Test fun protectedGrantRevocationOtherAuthorityAndExpiryNeverPermitRetry(){
        var now=10000L
        val a=ProtectedSessionAuthority{now};a.bindProfile("profile")
        val b=ProtectedSessionAuthority{now};b.bindProfile("profile")
        val first=receipt(a,now)
        assertFalse(b.continueLocalGesture(first,"profile"))
        assertFalse(a.continueLocalGesture(first,"other"))
        val grant=assertNotNull(a.issue(a.generation(),ProtectedScope.HOME_ASSISTANT_POWER,"fixture",true,true))
        assertFalse(a.continueLocalGesture(first,"profile"))
        a.revoke(grant);assertFalse(a.continueLocalGesture(first,"profile"))
        val second=receipt(a,now);now+=10001
        assertFalse(a.continueLocalGesture(second,"profile"))
        val third=receipt(a,now);a.bindProfile("other");assertFalse(a.continueLocalGesture(third,"profile"))
    }
    @Test fun physicalOrUnfinalizedReceiptCannotContinueLocalAttempt(){
        val a=ProtectedSessionAuthority{10000L};a.bindProfile("profile")
        val ctx=a.securityContext()
        val physical=GestureAudioReceipt("lumos","physical",10000,ctx,a)
        assertFalse(a.continueLocalGesture(physical,"profile"))
        val attempt=assertNotNull(GestureSpellSession.official(a,ctx,Source.SIMULATED,9000,.85))
        attempt.cancel()
        assertNull(attempt.finishLocalEvent(10000))
    }
}

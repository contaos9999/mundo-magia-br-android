package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class V3oConfirmationQueueTest {
    @Test fun keepsAcceptedGestureBeyondAdmissionWindow() {
        val q=SpellAudioSerialQueue<String>(presentationAgeMs=15_000)
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,q.offer(1000,"first",1100))
        assertEquals("first",q.poll(4000))
    }
    @Test fun neverAdmitsStaleOrFutureGesture() {
        val q=SpellAudioSerialQueue<String>(presentationAgeMs=15_000)
        assertEquals(SpellAudioSerialQueue.Admission.EXPIRED,q.offer(1000,"stale",2001))
        assertEquals(SpellAudioSerialQueue.Admission.EXPIRED,q.offer(3000,"future",2001))
        assertNull(q.poll(3000))
    }
    @Test fun fifoCapacityAndRevocationClear() {
        val q=SpellAudioSerialQueue<String>(2,15_000)
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,q.offer(100,"a",100))
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,q.offer(120,"b",120))
        assertEquals(SpellAudioSerialQueue.Admission.FULL,q.offer(130,"c",130))
        assertEquals("a",q.poll(2200));assertEquals(1,q.clear());assertNull(q.poll(2201))
    }
    @Test fun expiresAtPresentationLimit() {
        val q=SpellAudioSerialQueue<String>(presentationAgeMs=15_000)
        q.offer(1000,"a",1000);assertEquals(16001L,q.nextExpiration())
        assertEquals(0,q.expire(16000));assertEquals(1,q.expire(16001));assertNull(q.poll(16001))
    }
    @Test fun legacyDefaultUnchanged() {
        val q=SpellAudioSerialQueue<String>()
        q.offer(1000,"a",1000);assertNull(q.poll(2001))
    }
    @Test fun rejectsUnboundedRetention() { assertFailsWith<IllegalArgumentException>{SpellAudioSerialQueue<String>(presentationAgeMs=15001)} }
}

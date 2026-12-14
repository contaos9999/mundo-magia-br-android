package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class SpellAudioSerialQueueTest {
    @Test fun independentEventsRemainOrderedAndDoNotReplaceEarlierPendingEvents(){
        val queue=SpellAudioSerialQueue<String>()
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,queue.offer(100,"lumos",100))
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,queue.offer(200,"nox",200))
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,queue.offer(300,"lumos",300))
        assertEquals("lumos",queue.poll(500))
        assertEquals("nox",queue.poll(600))
        assertEquals("lumos",queue.poll(700))
        assertNull(queue.poll(700))
    }
    @Test fun expiresOnlyObsoleteEntriesAndReportsBoundedCapacity(){
        val queue=SpellAudioSerialQueue<String>(2)
        assertEquals(SpellAudioSerialQueue.Admission.EXPIRED,queue.offer(0,"old",1001))
        assertEquals(SpellAudioSerialQueue.Admission.EXPIRED,queue.offer(1002,"future",1001))
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,queue.offer(1000,"a",1000))
        assertEquals(SpellAudioSerialQueue.Admission.ACCEPTED,queue.offer(1500,"b",1500))
        assertEquals(SpellAudioSerialQueue.Admission.FULL,queue.offer(1600,"c",1600))
        assertEquals(2001L,queue.nextExpiration())
        assertEquals(1,queue.expire(2001))
        assertEquals("b",queue.poll(2001))
        assertNull(queue.poll(2001))
    }
    @Test fun stopClearsPendingAndExpiryBoundaryIsExact(){
        val queue=SpellAudioSerialQueue<String>()
        queue.offer(1000,"a",1000);queue.offer(1000,"b",1000)
        assertEquals("a",queue.poll(2000))
        assertEquals(1,queue.clear())
        assertNull(queue.poll(2000))
        queue.offer(1000,"c",1000)
        assertEquals(1,queue.expire(2001))
    }
}

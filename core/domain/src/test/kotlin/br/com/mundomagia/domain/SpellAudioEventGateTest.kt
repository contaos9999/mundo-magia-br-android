package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class SpellAudioEventGateTest {
    @Test fun eachCanonicalIdMapsOnlyToItsOwnRecording(){
        val gate=SpellAudioEventGate()
        for((i,record) in CanonicalSpell62.records.withIndex()){
            val id=record.spell.id
            val event="event-"+i
            assertEquals(record,gate.accept(id,event,1000,1000))
            assertNull(gate.accept(id,event,1000,1001))
            assertNull(gate.accept("lumos",event,1000,1001))
            assertEquals(record,gate.accept(id,event+"-new",1002,1002))
        }
    }
    @Test fun rejectsUnknownRetiredStaleFutureAndBlankEvents(){
        val gate=SpellAudioEventGate()
        for(id in CanonicalSpell62.retiredIds)assertNull(gate.accept(id,"id-"+id,1000,1000))
        assertNull(gate.accept("not_a_spell","valid",1000,1000))
        assertNull(gate.accept("lumos","",1000,1000))
        assertNull(gate.accept("lumos","negative",-1,1000))
        assertNull(gate.accept("lumos","future",1001,1000))
        assertNull(gate.accept("lumos","stale",1000,2001))
        assertNotNull(gate.accept("lumos","new",1000,2000))
    }
}

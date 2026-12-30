package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class PersonalSpellTest{
    @Test fun rejectsConfusableReservedNamesAndGestureCollision(){
        val spell=PersonalSpell("one","p","Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        assertTrue(PersonalSpellRules.valid(spell,emptyList()))
        for(name in listOf("Lumos","Lúmos","Lumoz","Lu mos","Expecto Patronun"))assertFalse(PersonalSpellRules.valid(spell.copy(name=name),emptyList()))
        assertFalse(PersonalSpellRules.valid(spell.copy(id="two",name="Flor Serena"),listOf(spell)))
        assertFalse(PersonalSpellRules.valid(spell.copy(id="two",second=LabGesture.DOWN),listOf(spell)))
        assertTrue(PersonalSpellRules.valid(spell.copy(id="two",profileId="q"),listOf(spell)))
    }
    @Test fun personalCatalogueAndCandidateVersionsFailClosed(){
        val spell=PersonalSpell("one","p","Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        val catalogue=PersonalConflictCatalogue.canonical()
        assertTrue(PersonalSpellRules.valid(spell,emptyList(),catalogue))
        assertFalse(PersonalSpellRules.valid(spell,emptyList(),null))
        assertFalse(PersonalSpellRules.valid(spell,emptyList(),catalogue.copy(schemaVersion=catalogue.schemaVersion+1)))
        assertFalse(PersonalSpellRules.valid(spell,emptyList(),catalogue.copy(schemaVersion=0)))
        assertFalse(PersonalSpellRules.valid(spell,emptyList(),catalogue.copy(names=emptyMap())))
        val practice=PersonalSpellPractice(spell.first,spell.second)
        val candidate=Candidate(spell.first.id,.95,"fixture")
        assertFalse(practice.submit(candidate.copy(schemaVersion=0),Source.SIMULATED))
        assertFalse(practice.submit(candidate.copy(schemaVersion=2),Source.SIMULATED))
        assertTrue(practice.submit(candidate,Source.SIMULATED))
    }
    @Test fun localPersonalEventRejectsWrongOriginProfileVersionAndReplay(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("p")
        val c=a.securityContext()
        val spell=PersonalSpell("one","p","Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        val consumer=PersonalTrainingSpellConsumer("session","p",spell,c,a)
        val event=LocalTrainingSpellEvent(Envelope(sessionId="session",profileId="p",source=Source.SIMULATED,monotonicTimeMs=100),spell.id,c.generation)
        for(bad in listOf(null,event.copy(spellId="lumos"),event.copy(generation=-1),event.copy(envelope=event.envelope.copy(source=Source.REAL)),
            event.copy(envelope=event.envelope.copy(schemaVersion=2)),event.copy(envelope=event.envelope.copy(profileId="q")),
            event.copy(envelope=event.envelope.copy(sessionId="other")))){
            assertNull(consumer.consume(bad,100))
        }
        assertEquals(PersonalVirtualConfirmation(spell.id,spell.effect),consumer.consume(event,100))
        assertNull(consumer.consume(event,100))
        a.bindProfile("q")
        assertNull(PersonalTrainingSpellConsumer("session","p",spell,c,a).consume(event,100))
    }
    @Test fun twoVerifiedSequencesOnlyAndNoPhysicalSource(){
        val run=PersonalSpellPractice(LabGesture.UP,LabGesture.CIRCLE)
        fun candidate(g:LabGesture,confidence:Double=.95)=Candidate(g.id,confidence,"teste")
        assertFalse(run.submit(candidate(LabGesture.UP),Source.REAL))
        assertTrue(run.submit(candidate(LabGesture.UP),Source.SIMULATED))
        assertFalse(run.submit(candidate(LabGesture.CIRCLE,.5),Source.SIMULATED));assertEquals(1,run.accepted)
        assertFalse(run.submit(candidate(LabGesture.UP),Source.SIMULATED));assertEquals(LabGesture.CIRCLE,run.expected)
        assertTrue(run.submit(candidate(LabGesture.CIRCLE),Source.SIMULATED))
        assertTrue(run.submit(candidate(LabGesture.UP),Source.SIMULATED));assertTrue(run.submit(candidate(LabGesture.CIRCLE),Source.SIMULATED))
        assertTrue(run.complete);assertFalse(run.submit(candidate(LabGesture.UP),Source.SIMULATED))
    }
    @Test fun slowTrainingIsAllowedButThePinAuthorizationStillExpiresInTwoMinutes(){
        val spell=PersonalSpell("x","p","Brilho Sereno",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        fun trained():PersonalEnrollment{
            val run=PersonalEnrollment(spell,1000)
            for((i,g) in listOf(LabGesture.UP,LabGesture.CIRCLE,LabGesture.UP,LabGesture.CIRCLE).withIndex())
                assertTrue(run.submit(Candidate(g.id,.95,"teste"),Source.SIMULATED,1000L+i*100_000,"p"))
            return run
        }
        val end=301_000L
        assertTrue(trained().consume(end+119_999,"p"))
        assertFalse(trained().consume(end+120_000,"p"))
        assertFalse(trained().consume(end-1,"p"))
        assertFalse(PersonalEnrollment(spell,1000).submit(Candidate(LabGesture.UP.id,.95,"teste"),Source.SIMULATED,601_000,"p"))
    }
}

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
    @Test fun twoVerifiedSequencesOnlyAndNoPhysicalSource(){
        val run=PersonalSpellPractice(LabGesture.UP,LabGesture.CIRCLE)
        fun candidate(g:LabGesture,confidence:Double=.95)=Candidate(g.id,confidence,"teste")
        assertFalse(run.submit(candidate(LabGesture.UP),Source.REAL))
        assertTrue(run.submit(candidate(LabGesture.UP),Source.SIMULATED))
        assertFalse(run.submit(candidate(LabGesture.CIRCLE,.5),Source.SIMULATED));assertEquals(0,run.accepted)
        repeat(2){assertTrue(run.submit(candidate(LabGesture.UP),Source.SIMULATED));assertTrue(run.submit(candidate(LabGesture.CIRCLE),Source.SIMULATED))}
        assertTrue(run.complete);assertFalse(run.submit(candidate(LabGesture.UP),Source.SIMULATED))
    }
}

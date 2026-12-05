package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class LocalTutorTest{
    @Test fun neverAcceptsUncertainNarratingOrIncorrectGesture(){
        for(g in LabGesture.entries){
            val correct=Candidate(g.id,.95,"fixture")
            assertEquals(TutorVerdict.ACCEPTED,LocalTutor.assess(g,correct,.85,false).verdict)
            for(candidate in listOf(null,correct.copy(confidence=.5),correct.copy(confidence=Double.NaN),correct.copy(spellId="unknown"))){
                val f=LocalTutor.assess(g,candidate,.85,false);assertEquals(TutorVerdict.RETRY,f.verdict);assertTrue(f.text.contains(LocalTutor.guidance(g)))
            }
            assertEquals(TutorVerdict.RETRY,LocalTutor.assess(g,correct,.85,true).verdict)
            val different=LabGesture.entries.first{it!=g}
            assertEquals(TutorVerdict.INCORRECT,LocalTutor.assess(g,correct.copy(spellId=different.id),.85,false).verdict)
            assertEquals(TutorVerdict.RETRY,LocalTutor.assess(g,correct,.99,false).verdict)
        }
    }
    @Test fun catalogueSearchIgnoresAccentsWithoutChangingIds(){
        assertEquals(SpellBook.search("ficção"),SpellBook.search("ficcao"))
        assertTrue(SpellBook.search("ficcao").isNotEmpty())
        assertEquals("lumos",SpellBook.search("Lúmos").single().id)
    }
}

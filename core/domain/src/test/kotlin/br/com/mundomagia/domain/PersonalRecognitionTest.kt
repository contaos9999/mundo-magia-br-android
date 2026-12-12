package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class PersonalRecognitionTest{
    @Test fun isolatedVocabularyAndSingleUseMultimodalVirtualConfirmation(){
        val spell=PersonalSpell("id","profile","Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        assertEquals(spell,PersonalVocabulary.match("profile",listOf(spell),"Éstrela Serena",.95f))
        for(text in listOf("Lumos","Nox","Estrela","Estrela Seren"))assertNull(PersonalVocabulary.match("profile",listOf(spell),text,.99f))
        assertNull(PersonalVocabulary.match("other",listOf(spell),spell.name,.99f))
        assertNull(PersonalVocabulary.match("profile",listOf(spell),spell.name,.89f))
        assertNull(PersonalVocabulary.match("profile",listOf(spell),spell.name,Float.NaN))
        val run=PersonalRecognition(spell,PersonalMode.BOTH,100)
        assertNull(run.voice(spell,101,"profile",false))
        assertNull(run.touch(Candidate(LabGesture.UP.id,.95,"fixture"),Source.SIMULATED,102,"profile",false))
        assertEquals(PersonalVirtualConfirmation(spell.id,spell.effect),run.touch(Candidate(LabGesture.CIRCLE.id,.95,"fixture"),Source.SIMULATED,103,"profile",false))
        assertNull(run.voice(spell,104,"profile",false))
        assertNull(PersonalRecognition(spell,PersonalMode.VOICE,100).voice(spell,30100,"profile",false))
        assertNull(PersonalRecognition(spell,PersonalMode.VOICE,100).voice(spell,101,"profile",true))
        val wrong=PersonalRecognition(spell,PersonalMode.TOUCH,100)
        assertNull(wrong.touch(Candidate(LabGesture.UP.id,.95,"fixture"),Source.REAL,101,"profile",false))
        assertNull(wrong.touch(Candidate(LabGesture.CIRCLE.id,.95,"fixture"),Source.SIMULATED,102,"profile",false))
    }
}

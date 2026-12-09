package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class IndependentV1Test {
 @Test fun catalogueSearchAndStableIds(){
    assertEquals(62,SpellBook.entries.size);assertEquals(62,SpellBook.entries.map{it.id}.toSet().size)
    assertEquals(setOf("lumos","lumos_maxima","lumos_solem"),SpellBook.search("LUMOS").map{it.id}.toSet())
    assertTrue(SpellBook.search("",Difficulty.INTERMEDIATE).size>2);assertTrue(SpellBook.search("",Difficulty.INTERMEDIATE).all{it.difficulty==Difficulty.INTERMEDIATE})
    assertTrue(SpellBook.search("não existente").isEmpty())
 }
 @Test fun profileRules(){
    assertEquals("Aprendiz",ProfileRules.normalizeNickname(" Aprendiz "))
    assertNull(ProfileRules.normalizeNickname("   "))
    assertNull(ProfileRules.normalizeNickname("a".repeat(31)))
    assertFalse(ProfileRules.validHandedness("unknown"))
 }
 @Test fun fusionRejectsNarrationWrongProfileAndReplay(){
    val f=CandidateFusion();f.open(TrainingContext("p","s",Source.SIMULATED,100,5000))
    val a=RecognitionCandidate(Modality.VOICE,"lumos","p","s",Source.SIMULATED,0.95,1000)
    val b=a.copy(modality=Modality.MOTION,timestamp=1100)
    assertNull(f.reconcile(a,b,1200,true))
    assertNull(f.reconcile(a,b.copy(profileId="q"),1200,false))
    assertNull(f.reconcile(a,b.copy(spellId="nox"),1200,false))
    assertNull(f.reconcile(a,b.copy(source=Source.REAL),1200,false))
    assertNull(f.reconcile(a,b,3000,false))
    assertEquals("lumos",f.reconcile(a,b,1200,false))
    assertNull(f.reconcile(a,b,1200,false))
    f.close();assertNull(f.reconcile(a,b,1200,false))
 }
}

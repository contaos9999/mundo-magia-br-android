package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class ClosedVocabularyTest {
 @Test fun recognizesOnlyExactConfidentNames(){
    assertEquals("lumos",ClosedVocabulary.match("  LUMOS ",0.95f)?.id)
    assertEquals("wingardium_leviosa",ClosedVocabulary.match("Wingardium  Leviosa",0.90f)?.id)
    assertNull(ClosedVocabulary.match("diga lumos agora",0.99f))
    assertNull(ClosedVocabulary.match("lumos",null))
    assertNull(ClosedVocabulary.match("lumos",0.84f))
    assertNull(ClosedVocabulary.match("lumos",Float.NaN))
    assertNull(ClosedVocabulary.match("nox e lumos",0.99f))
 }
 @Test fun everyEditorialEntryIsUniqueAfterNormalization(){
    assertEquals(52,SpellBook.entries.map{ClosedVocabulary.normalize(it.name)}.toSet().size)
 }
}

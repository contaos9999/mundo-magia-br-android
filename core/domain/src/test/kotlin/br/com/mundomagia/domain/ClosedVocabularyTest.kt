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
    assertEquals(62, SpellBook.entries.map { ClosedVocabulary.normalize(it.name) }.toSet().size)
 }
    @Test fun alternativesWithSimilarConfidenceAndDifferentTextAreRejected() {
        val name = "Estrela Serena"
        assertNull(ClosedVocabulary.firstUnambiguous(listOf(name, "Estrada Serena"), floatArrayOf(.96f, .90f)))
        assertNull(ClosedVocabulary.firstUnambiguous(listOf("Lumos", "Nox"), floatArrayOf(.98f, .94f)))
        assertNull(ClosedVocabulary.firstUnambiguous(listOf(name), floatArrayOf(Float.NaN)))
        assertNull(ClosedVocabulary.firstUnambiguous(listOf(name), floatArrayOf()))
        assertEquals(name to .96f, ClosedVocabulary.firstUnambiguous(listOf(name, "Éstrela Serena"), floatArrayOf(.96f, .95f)))
        assertEquals(name to .96f, ClosedVocabulary.firstUnambiguous(listOf(name, "Lumos"), floatArrayOf(.96f, .75f)))
    }
}

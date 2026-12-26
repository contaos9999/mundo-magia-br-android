package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class CanonicalSpellEffectsTest {
 @Test fun coversAllCanonicalIdsAndMatchesNarration(){
  assertEquals(62,CanonicalSpellEffects.entries.size)
  assertEquals(SpellBook.entries.map{it.id}.toSet(),CanonicalSpellEffects.entries.keys)
  val texts=NarrationContent.texts()
  for(spell in SpellBook.entries){
   val expected=spell.name+". "+CanonicalSpellEffects.description(spell.id)
   assertEquals(expected,NarrationContent.spell(spell))
   assertEquals(expected,texts["spell:"+spell.id])
   assertTrue(expected.length in 1..500)
  }
  assertEquals(275,texts.size)
 }
}

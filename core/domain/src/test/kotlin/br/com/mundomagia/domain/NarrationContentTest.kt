package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class NarrationContentTest{
 @Test fun coversCanonicalEditorialContentWithoutUserData(){
    val texts=NarrationContent.texts()
    assertEquals(62,texts.keys.count{it.startsWith("spell:")})
    assertEquals(62,texts.keys.count{it.startsWith("guide:")})
    assertEquals(112,texts.keys.count{it.startsWith("school:")})
    // One clip for each of these rows lives in the private package: the rewritten stories are read by the voice of the phone.
    assertEquals(24,texts.keys.count{it.startsWith("adventure:")})
    assertTrue(AdventureBook.stories.flatMap{it.nodes}.none{it.text in texts.values})
    assertEquals(9,texts.keys.count{it.startsWith("game:")})
    assertEquals(6,texts.keys.count{it.startsWith("tutor:")})
    assertEquals(275,texts.size)
    assertEquals(NarrationContent.spell(checkNotNull(SpellBook.byId("lumos"))),texts["spell:lumos"])
    assertEquals(NarrationContent.guide(checkNotNull(SpellBook.byId("nox"))),texts["guide:nox"])
    assertTrue(texts.values.all{it.length in 1..500&&NarrationContent.key(it).matches(Regex("[0-9a-f]{64}"))})
    assertNotEquals(NarrationContent.key("Lumos"),NarrationContent.key("Nox"))
 }
}

package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class NarrationContentTest{
 @Test fun coversCanonicalEditorialContentWithoutUserData(){
    val texts=NarrationContent.texts()
    assertEquals(52,texts.keys.count{it.startsWith("spell:")})
    assertEquals(52,texts.keys.count{it.startsWith("guide:")})
    assertEquals(112,texts.keys.count{it.startsWith("school:")})
    assertEquals(AdventureBook.stories.sumOf{it.nodes.size},texts.keys.count{it.startsWith("adventure:")})
    assertEquals(9,texts.keys.count{it.startsWith("game:")})
    assertEquals(6,texts.keys.count{it.startsWith("tutor:")})
    assertEquals(255,texts.size)
    assertEquals(NarrationContent.spell(checkNotNull(SpellBook.byId("lumos"))),texts["spell:lumos"])
    assertEquals(NarrationContent.guide(checkNotNull(SpellBook.byId("nox"))),texts["guide:nox"])
    assertTrue(texts.values.all{it.length in 1..500&&NarrationContent.key(it).matches(Regex("[0-9a-f]{64}"))})
    assertNotEquals(NarrationContent.key("Lumos"),NarrationContent.key("Nox"))
 }
}

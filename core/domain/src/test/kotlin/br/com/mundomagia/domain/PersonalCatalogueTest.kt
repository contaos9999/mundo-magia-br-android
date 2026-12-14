package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class PersonalCatalogueTest{
    @Test fun disabledAvailableUnavailableAndCrossProfileFailClosed(){
        val p=PersonalSpell("personal-a","p","Estrela Serena",LabGesture.UP,LabGesture.CIRCLE,PersonalEffect.STAR)
        val q=p.copy(id="personal-b",profileId="q")
        val original=SpellBook.entries.toList()
        assertTrue(PersonalCatalogue.compose(false,"p","",null).available)
        assertTrue(PersonalCatalogue.compose(false,"p","",listOf(p)).entries.isEmpty())
        assertFalse(PersonalCatalogue.compose(true,"p","",null).available)
        assertFalse(PersonalCatalogue.compose(true,"p","",listOf(p,q)).available)
        assertFalse(PersonalCatalogue.compose(true,"p","",listOf(p,p)).available)
        assertEquals(listOf(p),PersonalCatalogue.compose(true,"p","Éstrela",listOf(p)).entries)
        assertTrue(PersonalCatalogue.compose(true,"p","Lumos",listOf(p)).entries.isEmpty())
        assertTrue(original.none{it.id==p.id});assertEquals(original,SpellBook.entries)
    }
}

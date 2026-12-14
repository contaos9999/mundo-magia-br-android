package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class Catalogue62MigrationTest{
    @Test fun dormantFavoritesRemainHistoricalWithoutRemapping(){
        val original=listOf("lumos","avis","orchideous","revelio","unknown")
        val active=Catalogue62Migration.activeIds(original)
        assertEquals(setOf("lumos","revelio"),active)
        assertEquals(active,Catalogue62Migration.activeIds(active))
        assertEquals(52,Catalogue62Migration.historicalIds.size)
        assertTrue(Catalogue62Migration.validStoredId("orchideous"))
        assertFalse(Catalogue62Migration.validStoredId("unknown"))
        assertEquals(Catalogue62Migration.State.RETIRED,Catalogue62Migration.state("avis"))
        assertEquals(listOf("lumos","avis","orchideous","revelio","unknown"),original)
    }
    @Test fun newlyConflictingPersonalRecordIsPreservedButCannotExecute(){
        val personal=PersonalSpell("old-personal","p","Glacius",LabGesture.UP,LabGesture.LEFT,PersonalEffect.STAR)
        val old=PersonalSpell("another","p","Estrela Azul",LabGesture.RIGHT,LabGesture.CIRCLE,PersonalEffect.STAR)
        assertTrue(PersonalSpellRules.validStored(personal,listOf(personal,old)))
        assertFalse(PersonalSpellRules.valid(personal,listOf(personal,old)))
        assertTrue(PersonalSpellRules.valid(old,listOf(personal,old)))
        val projected=PersonalCatalogue.compose(true,"p","",listOf(personal,old))
        assertTrue(projected.available)
        assertEquals(listOf(old),projected.entries)
        assertFalse(PersonalSpellRules.validStored(personal.copy(name="Lumos"),emptyList()))
        assertFalse(PersonalSpellRules.valid(personal.copy(name="Avis"),emptyList()))
    }
}

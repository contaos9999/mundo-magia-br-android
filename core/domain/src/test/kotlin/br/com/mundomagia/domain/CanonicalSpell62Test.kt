package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class CanonicalSpell62Test {
    @Test fun canonicalIdsAndAudioPathsAreUniqueAndRetiredAreInactive(){
        assertEquals(62,SpellBook.entries.size)
        assertEquals(62,CanonicalSpell62.records.size)
        assertEquals(62,CanonicalSpell62.records.map{it.audioSha256}.toSet().size)
        assertEquals(62,CanonicalSpell62.records.map{it.audioPath}.toSet().size)
        assertEquals(20,CanonicalSpell62.retiredIds.size)
        for(id in CanonicalSpell62.retiredIds){assertNull(SpellBook.byId(id));assertNull(CatalogueGuides.deliver(id));assertNull(CanonicalSpell62.find(id))}
        for(record in CanonicalSpell62.records){
            val id=record.spell.id
            assertEquals(record.spell,SpellBook.byId(id))
            assertEquals(record.steps,CatalogueGuides.entries[id])
            assertEquals("spell_audio/"+id+".ogg",record.audioPath)
            assertTrue(record.audioSha256.matches(Regex("[0-9a-f]{64}")))
            assertTrue(CatalogueGuides.deliver(id)!!.compatible(id))
        }
    }
    @Test fun variantsRemainDistinctAndDoNotExtendResidentialPolicy(){
        for(group in listOf(listOf("accio","accio_dittany","accio_firebolt","accio_locket"),listOf("lumos","lumos_maxima","lumos_solem"),listOf("bombarda","bombarda_maxima"),listOf("protego","protego_totalum"),listOf("finite_incantatem","finita"),listOf("reparo","oculus_reparo"),listOf("wingardium_leviosa","levioso"),listOf("reducio","reducto"),listOf("depulso","flipendo"),listOf("homenum_revelio","revelio"))){
            assertEquals(group.size,group.map{CatalogueGuides.entries.getValue(it)}.toSet().size)
            assertEquals(group.size,group.map{CanonicalSpell62.find(it)!!.audioSha256}.toSet().size)
        }
        assertEquals(setOf("lumos","nox","accio"),SceneSpellPolicy.supported)
    }
}

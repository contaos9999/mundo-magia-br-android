package br.com.mundomagia.domain
import org.junit.Test
import org.junit.Assert.*

class V3kAudioCatalogueTest {
    @Test fun completeUniqueMasterCatalogue(){
        val e=V3kAudioCatalogue.entries
        assertEquals(92,e.size)
        assertEquals(92,e.map{it.number}.toSet().size)
        assertEquals(92,e.map{it.asset}.toSet().size)
        assertTrue(e.all{it.asset.matches(Regex("v3k_audio/[0-9]{3}\\.ogg"))&&it.sha256.matches(Regex("[0-9a-f]{64}"))})
        assertEquals(62,e.count{it.kind==V3kAudioKind.CANONICAL})
        assertEquals(23,e.count{it.kind==V3kAudioKind.ALTERNATIVE})
        assertEquals(6,e.count{it.kind==V3kAudioKind.SIMULATOR})
        assertEquals(1,e.count{it.kind==V3kAudioKind.HOUSE})
        CanonicalSpell62.records.forEach{r->assertEquals(r.audioSha256,V3kAudioCatalogue.canonical(r.spell.id)?.originalSha256)}
        assertEquals(23,CanonicalSpell62.records.sumOf{V3kAudioCatalogue.alternatives(it.spell.id).size})
        assertEquals(62,e.filter{it.kind==V3kAudioKind.CANONICAL}.map{it.sha256}.distinct().size)
        e.filter{it.kind==V3kAudioKind.ALTERNATIVE}.forEach{a->assertEquals(V3kAudioCatalogue.canonical(a.key)?.sha256,a.sha256)}
        assertEquals(6,LabGesture.entries.map{V3kAudioCatalogue.simulator(it)?.asset}.toSet().size)
        assertTrue(LabGesture.entries.all{V3kAudioCatalogue.simulator(it)!=null})
        assertEquals(V3kAudioKind.HOUSE,V3kAudioCatalogue.house.kind)
    }
    @Test fun optionalChannelNeverInterruptsConfirmation(){
        assertTrue(V3kAudioCatalogue.authorizedOptional(true,false,false,0,true))
        assertFalse(V3kAudioCatalogue.authorizedOptional(false,false,false,0,true))
        assertFalse(V3kAudioCatalogue.authorizedOptional(true,true,false,0,true))
        assertFalse(V3kAudioCatalogue.authorizedOptional(true,false,true,0,true))
        assertFalse(V3kAudioCatalogue.authorizedOptional(true,false,false,1,true))
        assertFalse(V3kAudioCatalogue.authorizedOptional(true,false,false,0,false))
    }
}

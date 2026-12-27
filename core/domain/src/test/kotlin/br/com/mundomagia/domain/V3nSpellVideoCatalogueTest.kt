package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class V3nSpellVideoCatalogueTest {
    @Test fun everyCanonicalSpellHasAnExactUniqueVideo() {
        val ids=CanonicalSpell62.records.map{it.spell.id}.toSet()
        assertEquals(62,ids.size)
        assertEquals(ids,V3nSpellVideoCatalogue.entries.map{it.spellId}.toSet())
        assertEquals(62,V3nSpellVideoCatalogue.entries.map{it.sha256}.toSet().size)
        assertTrue(V3nSpellVideoCatalogue.entries.all{it.asset=="v3n_spell_video/"+it.spellId+".mp4"&&it.bytes>0})
        assertNull(V3nSpellVideoCatalogue.find("unknown"))
    }
    @Test fun defaultOnAndExplicitOff() {
        val dir=java.nio.file.Files.createTempDirectory("v3n").toFile()
        try {
            val store=OpenCasterMediaPreferences(dir)
            assertTrue(store.read("profile").spellVideos)
            assertTrue(store.save("profile",OpenCasterMediaPreferences.Value(spellVideos=false)))
            assertFalse(store.read("profile").spellVideos)
        }finally{dir.deleteRecursively()}
    }
}

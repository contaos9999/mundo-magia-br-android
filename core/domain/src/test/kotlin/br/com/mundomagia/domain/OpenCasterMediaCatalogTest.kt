package br.com.mundomagia.domain

import java.io.File
import org.junit.Test
import kotlin.test.*

class OpenCasterMediaCatalogTest {
    private val names = mapOf("lumos" to setOf("Lumos"), "lumos_maxima" to setOf("Lumos Maxima"), "expecto_patronum" to setOf("Expecto Patronum"))
    private fun asset(name: String): OpenCasterMediaPack.Media {
        val member = "zz_spell_assets/957/957/assets/$name"
        val route = checkNotNull(OpenCasterMediaPack.route(member))
        return OpenCasterMediaPack.Media(member, "0".repeat(64), File(name), route.kind, route.subject)
    }
    private fun index(vararg filenames: String, map: Map<String, Set<String>> = names) = OpenCasterMediaCatalog(
        OpenCasterMediaPack.Installed("1".repeat(64), filenames.size + 1, filenames.map(::asset)), map)
    @Test fun exactMappingSeparatesVariantsAndRetiredSpells() {
        val c = index("sfx_lumos_cast_01.mp3", "sfx_lumos_cast_02.mp3", "sfx_lumos_maxima_cast_01.mp3", "avis_video_payoff.mp4", "lumos_video_payoff.mp4")
        assertEquals(2, c.variants("lumos").size)
        assertEquals(1, c.variants("lumos_maxima").size)
        assertTrue(c.variants("avis").isEmpty())
        assertNull(c.payoff("avis").video)
        assertNull(c.items.single { it.media.subject == "avis" }.spellId)
        assertEquals("lumos", c.payoff("lumos").video?.subject)
    }
    @Test fun ambiguousAliasesAndDuplicatePayoffsFailClosed() {
        val c = index("lumos_video_payoff.mp4", "lumos-_video_payoff.mp4")
        assertNull(c.payoff("lumos").video)
        val ambiguous = index("lumos_video_payoff.mp4", map = names + ("other" to setOf("Lumos")))
        assertNull(ambiguous.payoff("lumos").video)
        assertNull(ambiguous.items.single().spellId)
    }
    @Test fun patronusIsOnlyAttachedToExpectoPatronum() {
        val c = index("expecto_patronum_video_payoff.mp4", "sfx_patronus_otter.mp4", "sfx_patronus_stag.mp4")
        assertEquals(2, c.patronuses.size)
        assertEquals("otter", c.payoff("expecto_patronum", "Otter").patronus?.subject)
        assertNull(c.payoff("lumos", "otter").patronus)
        assertNull(c.payoff("expecto_patronum", "missing").patronus)
        assertNull(c.randomPatronus(-1))
        assertEquals("stag", c.randomPatronus(1)?.subject)
    }
    @Test fun ambiguousPatronusIsNotAnAutomaticSelection() {
        val c = index("sfx_patronus_stag.mp4", "sfx_patronus_stag-.mp4")
        assertTrue(c.patronuses.isEmpty())
        assertNull(c.payoff("expecto_patronum", "stag").patronus)
        assertEquals(2, c.count(OpenCasterMediaPack.Kind.PATRONUS))
    }
    @Test fun browseIsBoundedAndIncludesSupplementalMedia() {
        val c = index("sfx_lumos_cast_01.mp3", "sfx_lumos_maxima_cast_01.mp3", "unknown.mp4")
        val first = c.browse(null, limit = 1)
        assertEquals(3, first.total)
        assertEquals(1, first.items.size)
        assertNotEquals(first.items, c.browse(null, offset = 1, limit = 1).items)
        assertEquals(2, c.browse(OpenCasterMediaPack.Kind.SPELL_SOUND, "Lumos").total)
        assertEquals(1, c.browse(OpenCasterMediaPack.Kind.SUPPLEMENTAL).total)
        assertTrue(c.browse(null, offset = 3).items.isEmpty())
        assertFails { c.browse(null, limit = 101) }
        assertFails { c.browse(null, offset = -1) }
        assertFails { c.browse(null, query = "x".repeat(129)) }
    }
}

package br.com.mundomagia.domain

import java.io.File
import org.junit.Test
import kotlin.test.*

class OpenCasterBookMediaTest {
    private fun asset(name: String): OpenCasterMediaPack.Media {
        val member = "zz_spell_assets/957/957/assets/$name"
        val route = checkNotNull(OpenCasterMediaPack.route(member))
        return OpenCasterMediaPack.Media(member,"a".repeat(64),File(name),route.kind,route.subject)
    }
    private fun catalogue(vararg names: String) = OpenCasterMediaCatalog(
        OpenCasterMediaPack.Installed("b".repeat(64),names.size+1,names.map(::asset)),
        mapOf("lumos" to setOf("Lumos"),"lumos_maxima" to setOf("Lumos Maxima"),"expecto_patronum" to setOf("Expecto Patronum")))
    @Test fun exactBookRouteSeparatesLumosAndLumosMaxima() {
        val c = catalogue("lumos_video_payoff.mp4","lumos_maxima_video_payoff.mp4","sfx_lumos_cast_01.mp3","avis_video_payoff.mp4")
        assertEquals(2,c.browseSpell("lumos").total)
        assertTrue(c.browseSpell("lumos").items.all{it.spellId=="lumos"})
        assertEquals(1,c.browseSpell("lumos_maxima").total)
        assertEquals(0,c.browseSpell("avis").total)
        assertEquals(1,c.browseSpell("lumos",OpenCasterMediaPack.Kind.SPELL_VIDEO).total)
    }
    @Test fun bookPatronusPreviewsAreOnlyLinkedToExpectoPatronumAndPaginated() {
        val c = catalogue("sfx_patronus_otter.mp4","sfx_patronus_stag.mp4","sfx_patronus_stag-.mp4","expecto_patronum_video_payoff.mp4","lumos_video_payoff.mp4")
        assertEquals(2,c.browseSpell("expecto_patronum").total)
        assertEquals("otter",c.browseSpell("expecto_patronum",OpenCasterMediaPack.Kind.PATRONUS).items.single().media.subject)
        assertEquals(0,c.browseSpell("lumos",OpenCasterMediaPack.Kind.PATRONUS).total)
        assertEquals(1,c.browseSpell("expecto_patronum",offset=1,limit=1).items.size)
        assertEquals(0,c.browseSpell("expecto_patronum",query="unknown").total)
        assertFails{c.browseSpell("lumos",limit=101)}
    }
}

package br.com.mundomagia.domain

import java.io.File
import java.nio.file.Files
import org.junit.Test
import kotlin.test.*

class OpenCasterMediaPreferencesTest {
    private fun temp(block: (File) -> Unit) {
        val root = Files.createTempDirectory("mmbr-media-prefs-").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }
    private fun asset(name: String, hash: String = "a".repeat(64)): OpenCasterMediaPack.Media {
        val member = "zz_spell_assets/957/957/assets/$name"
        val route = checkNotNull(OpenCasterMediaPack.route(member))
        return OpenCasterMediaPack.Media(member, hash, File(name), route.kind, route.subject)
    }
    private val stag = asset("sfx_patronus_stag.mp4")
    private val otter = asset("sfx_patronus_otter.mp4")
    private fun catalog(vararg items: OpenCasterMediaPack.Media) = OpenCasterMediaCatalog(
        OpenCasterMediaPack.Installed("1".repeat(64), items.size + 1, items.toList()),
        mapOf("lumos" to setOf("Lumos"), "expecto_patronum" to setOf("Expecto Patronum")))
    private fun fixed(media: OpenCasterMediaPack.Media) = OpenCasterMediaPreferences.Value(true,
        OpenCasterMediaPreferences.PatronusMode.FIXED, OpenCasterMediaPreferences.patronusKey(media))
    @Test fun defaultsEnableVideoAndProfilesStayIndependent() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        val defaults = OpenCasterMediaPreferences.Value()
        assertFalse(store.read(null).spellVideos)
        assertTrue(defaults.spellVideos)
        assertEquals(defaults, store.read("ana"))
        assertTrue(store.save("ana", fixed(stag)))
        assertTrue(store.save("bia", fixed(otter)))
        val reopened = OpenCasterMediaPreferences(root)
        assertEquals(fixed(stag), reopened.read("ana"))
        assertEquals(fixed(otter), reopened.read("bia"))
        assertEquals(defaults, reopened.read("carla"))
        assertTrue(store.save("carla", defaults.copy(spellVideos=false)))
        assertFalse(reopened.read("carla").spellVideos)
        assertTrue(root.listFiles()!!.all { it.name.matches(Regex("[0-9a-f]{64}\\.prefs")) })
    }
    @Test fun revokedSaveKeepsPreviousPreferenceAndCleansTemporaryFile() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        assertTrue(store.save("ana", fixed(stag)))
        var calls = 0
        assertFalse(store.save("ana", fixed(otter)) { ++calls == 1 })
        assertEquals(fixed(stag), store.read("ana"))
        assertEquals(1, root.listFiles()!!.size)
        assertFalse(store.save("bia", fixed(otter)) { false })
        assertEquals(OpenCasterMediaPreferences.Value(), store.read("bia"))
    }
    @Test fun corruptVersionAndOversizedPreferencesFailClosed() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        assertTrue(store.save("ana", fixed(stag)))
        val target = root.listFiles()!!.single()
        for (bad in listOf("2\n1\nFIXED\n${"a".repeat(64)}\n", "1\n1\nFIXED\n-\n", "1\n1\nRANDOM\n${"a".repeat(64)}\n", "x".repeat(257))) {
            target.writeText(bad)
            assertEquals(OpenCasterMediaPreferences.Value(spellVideos=false), store.read("ana"))
        }
        assertFails { store.save("", fixed(stag)) }
    }
    @Test fun theChosenAnimalIsKeptAndOlderFilesStillOpen() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        for (animal in PatronusAnimal.entries) {
            assertTrue(store.save("ana", fixed(stag).copy(animal = animal)))
            assertEquals(animal, OpenCasterMediaPreferences(root).read("ana").animal)
            assertEquals("expecto_patronum_${animal.id}", PatronusAnimal.artwork("expecto_patronum", animal))
        }
        val target = root.listFiles()!!.single()
        target.writeText("2\n1\nNONE\n-\n1\n")
        assertEquals(OpenCasterMediaPreferences.Value(mishapVideos = true), store.read("ana"))
        for (bad in listOf("3\n1\nNONE\n-\n1\n", "3\n1\nNONE\n-\n1\ndragao\n", "2\n1\nNONE\n-\n1\ncervo\n")) {
            target.writeText(bad)
            assertEquals(OpenCasterMediaPreferences.Value(spellVideos = false), store.read("ana"))
        }
        assertEquals("expecto_patronum_cervo", PatronusAnimal.artwork("expecto_patronum", null))
        assertEquals("lumos", PatronusAnimal.artwork("lumos", PatronusAnimal.SWAN))
    }
    @Test fun aSymlinkCannotRedirectAProfileReadOrWrite() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        assertTrue(store.save("ana", fixed(stag)))
        val target = root.listFiles()!!.single()
        val outside = File(root, "untouched").apply { writeText("sentinel") }
        Files.delete(target.toPath())
        Files.createSymbolicLink(target.toPath(), outside.toPath())
        assertEquals(OpenCasterMediaPreferences.Value(spellVideos=false), store.read("ana"))
        assertFails { store.save("ana", fixed(otter)) }
        assertEquals("sentinel", outside.readText())
    }
    @Test fun automaticPresentationRespectsOptOutAndMotionPolicy() {
        val lumos = asset("lumos_video_payoff.mp4")
        val c = catalog(lumos, stag)
        val disabled = OpenCasterMediaCatalog.Payoff(null, null)
        assertEquals(disabled, OpenCasterMediaPreferences.presentation(c, "lumos", OpenCasterMediaPreferences.Value(spellVideos=false), true))
        assertEquals(disabled, OpenCasterMediaPreferences.presentation(c, "lumos", fixed(stag), false))
        assertEquals(lumos, OpenCasterMediaPreferences.presentation(c, "lumos", fixed(stag), true).video)
        assertNull(OpenCasterMediaPreferences.presentation(c, "lumos", fixed(stag), true).patronus)
        assertEquals(disabled, OpenCasterMediaPreferences.presentation(c, "unknown", fixed(stag), true))
    }
    @Test fun fixedPatronusCannotBeReplacedByAChangedFileAndRandomIsBounded() {
        val video = asset("expecto_patronum_video_payoff.mp4")
        val c = catalog(video, stag, otter)
        assertEquals(stag, OpenCasterMediaPreferences.presentation(c, "expecto_patronum", fixed(stag), true).patronus)
        val changed = catalog(video, asset("sfx_patronus_stag.mp4", "b".repeat(64)), otter)
        assertNull(OpenCasterMediaPreferences.presentation(changed, "expecto_patronum", fixed(stag), true).patronus)
        val random = OpenCasterMediaPreferences.Value(true, OpenCasterMediaPreferences.PatronusMode.RANDOM)
        assertEquals(otter, OpenCasterMediaPreferences.presentation(c, "expecto_patronum", random, true, 0).patronus)
        assertNull(OpenCasterMediaPreferences.presentation(c, "expecto_patronum", random, true, 2).patronus)
    }

    @Test fun versionOneRemainsReadableAndMishapOptInIsIndependentByProfile() = temp { root ->
        val store = OpenCasterMediaPreferences(root)
        assertTrue(store.save("ana", fixed(stag)))
        val target = root.listFiles()!!.single()
        target.writeText("1\n1\nFIXED\n${OpenCasterMediaPreferences.patronusKey(stag)}\n")
        assertEquals(fixed(stag), store.read("ana"))
        assertFalse(store.read("ana").mishapVideos)
        assertTrue(store.save("ana", fixed(stag).copy(mishapVideos = true)))
        assertTrue(OpenCasterMediaPreferences(root).read("ana").mishapVideos)
        assertFalse(store.read("bia").mishapVideos)
        assertTrue(store.read("ana").spellVideos)
        assertEquals(fixed(stag).patronusKey, store.read("ana").patronusKey)
        assertFalse(store.save("ana", fixed(stag)) { false })
        assertTrue(store.read("ana").mishapVideos)
    }
    @Test fun practiceMishapRequiresSeparateOptInMotionAndExactCategory() {
        val mishap = asset("spellcasting_mishap_01.mp4")
        val c = catalog(mishap, asset("lumos_video_payoff.mp4"))
        val enabled = OpenCasterMediaPreferences.Value(mishapVideos = true)
        assertNull(OpenCasterMediaPreferences.practiceMishap(c, fixed(stag), true))
        assertNull(OpenCasterMediaPreferences.practiceMishap(c, enabled, false))
        assertEquals(mishap, OpenCasterMediaPreferences.practiceMishap(c, enabled, true))
        assertNull(OpenCasterMediaPreferences.practiceMishap(catalog(stag), enabled, true))
    }
}

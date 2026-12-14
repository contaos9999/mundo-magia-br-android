package br.com.mundomagia.domain

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Test
import kotlin.test.*

class OpenCasterMediaPackTest {
    private val prefix = "zz_spell_assets/957/957/assets/"
    private val clip = byteArrayOf(1, 2, 3, 4) // Hash/transport fixture, not decodable media.
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun bundle(files: Map<String, ByteArray>, manifestFiles: Map<String, ByteArray> = files): Pair<ByteArray, String> {
        val manifest = manifestFiles.entries.joinToString("\n", postfix = "\n") { (name, raw) -> sha(raw) + "  " + name }.toByteArray()
        val raw = ByteArrayOutputStream()
        ZipOutputStream(raw).use { zip ->
            for ((name, bytes) in files + ("SHA256SUMS.txt" to manifest)) {
                zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry()
            }
        }
        return raw.toByteArray() to sha(manifest)
    }
    private fun temp(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("mmbr-media-test-").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }
    @Test fun validatesEveryEntryAndStoresOnlyMediaUnderGeneratedNames() = temp { root ->
        val (zip, pin) = bundle(mapOf(prefix + "lumos_video_payoff.mp4" to clip, "spellbook.json" to byteArrayOf(7)))
        val result = OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin)
        assertEquals(3, result.entries)
        assertEquals(sha(zip), result.archiveSha256)
        assertEquals(1, result.media.size)
        val item = result.media.single()
        assertEquals(OpenCasterMediaPack.Kind.SPELL_VIDEO, item.kind)
        assertEquals("lumos", item.subject)
        assertContentEquals(clip, item.file.readBytes())
        assertTrue(item.file.name.matches(Regex("[0-9a-f]{64}\\.mp4")))
        assertFalse(File(root, "$pin/spellbook.json").exists())
        assertFails { OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin) }
        assertContentEquals(clip, item.file.readBytes())
    }
    @Test fun rejectsPinnedManifestMismatchAndCleansStaging() = temp { root ->
        val (zip, _) = bundle(mapOf(prefix + "lumos_video_payoff.mp4" to clip))
        assertFails { OpenCasterMediaPack(root).install(ByteArrayInputStream(zip)) }
        assertTrue(root.listFiles()!!.isEmpty())
    }
    @Test fun rejectsTamperedMediaAndTamperedNonMedia() = temp { root ->
        val files = mapOf(prefix + "lumos_video_payoff.mp4" to clip, "spellbook.json" to byteArrayOf(7))
        for (name in files.keys) {
            val (zip, pin) = bundle(files + (name to byteArrayOf(99)), files)
            assertFails { OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin) }
            assertTrue(root.listFiles()!!.isEmpty())
        }
    }
    @Test fun rejectsUnlistedFileAndTraversalAndCaseCollision() = temp { root ->
        val files = mapOf(prefix + "lumos_video_payoff.mp4" to clip)
        val variants = listOf(bundle(files + ("extra.txt" to clip), files),
            bundle(files + ("../escape.mp4" to clip)), bundle(files + (prefix + "LUMOS_VIDEO_PAYOFF.MP4" to clip)))
        for ((zip, pin) in variants) {
            assertFails { OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin) }
            assertTrue(root.listFiles()!!.isEmpty())
        }
    }
    @Test fun cancellationDoesNotPublishPartialInstall() = temp { root ->
        val (zip, pin) = bundle(mapOf(prefix + "lumos_video_payoff.mp4" to clip))
        var cancel = false
        assertFailsWith<OpenCasterMediaPack.Cancelled> {
            OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin, { cancel }) { cancel = true }
        }
        assertTrue(root.listFiles()!!.isEmpty())
    }
    @Test fun reopensCatalogAndVerifiesSelectedFileWithoutReadingArchiveAgain() = temp { root ->
        val (zip, pin) = bundle(mapOf(prefix + "lumos_video_payoff.mp4" to clip))
        val first = OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin)
        val restored = OpenCasterMediaPack(root)
        val catalog = assertNotNull(restored.installedPinned(pin))
        assertEquals(first, catalog)
        val item = catalog.media.single()
        assertTrue(restored.verifyPinned(item, pin))
        item.file.writeBytes(byteArrayOf(4, 3, 2, 1))
        assertFalse(restored.verifyPinned(item, pin))
        item.file.delete()
        assertNull(restored.installedPinned(pin))
    }
    @Test fun cancellationDuringExpansionLeavesNoInstalledFiles() = temp { root ->
        val (zip, pin) = bundle(mapOf(prefix + "lumos_video_payoff.mp4" to clip))
        var cancel = false
        assertFailsWith<OpenCasterMediaPack.Cancelled> {
            OpenCasterMediaPack(root).installPinned(ByteArrayInputStream(zip), pin, { cancel }) {
                if (it > zip.size) cancel = true
            }
        }
        assertTrue(root.listFiles()!!.isEmpty())
    }
    @Test fun categoriesAndCanonicalMappingDoNotConfuseVariants() {
        val kinds = mapOf("sfx_lumos_cast_01.mp3" to OpenCasterMediaPack.Kind.SPELL_SOUND,
            "lumos_video_payoff.mp4" to OpenCasterMediaPack.Kind.SPELL_VIDEO,
            "sfx_patronus_otter.mp4" to OpenCasterMediaPack.Kind.PATRONUS,
            "spellcasting_mishap_1.mp4" to OpenCasterMediaPack.Kind.MISHAP,
            "payoff_maxlevel.mp4" to OpenCasterMediaPack.Kind.CELEBRATION,
            "tutorial_end_transition.mp4" to OpenCasterMediaPack.Kind.DUEL_INTRO,
            "sfx_wandawake_long.mp3" to OpenCasterMediaPack.Kind.WAKE,
            "sfx_wandmovement_generalloop.mp3" to OpenCasterMediaPack.Kind.MOVEMENT,
            "ui_choose_house_ravenclaw.mp3" to OpenCasterMediaPack.Kind.HOUSE,
            "unknown.mp4" to OpenCasterMediaPack.Kind.SUPPLEMENTAL)
        kinds.forEach { (name, kind) -> assertEquals(kind, OpenCasterMediaPack.route(prefix + name)?.kind) }
        assertNull(OpenCasterMediaPack.route(prefix + "nested/unknown.mp4"))
        assertNull(OpenCasterMediaPack.route(prefix + "execute.exe"))
        val ids = mapOf("lumos" to setOf("Lumos"), "lumos_maxima" to setOf("Lumos Maxima"))
        assertEquals("lumos", OpenCasterMediaPack.canonicalId("Lumos", ids))
        assertEquals("lumos_maxima", OpenCasterMediaPack.canonicalId("lumos-maxima", ids))
        assertNull(OpenCasterMediaPack.canonicalId("lumos_maximum", ids))
        assertNull(OpenCasterMediaPack.canonicalId("lumos", ids + ("other" to setOf("Lumos"))))
    }
}

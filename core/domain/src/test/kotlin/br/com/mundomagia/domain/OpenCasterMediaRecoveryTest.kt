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

class OpenCasterMediaRecoveryTest {
    private val member = "zz_spell_assets/957/957/assets/lumos_video_payoff.mp4"
    private val clip = byteArrayOf(1, 2, 3, 4)
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun bundle(bytes: ByteArray = clip): Pair<ByteArray, String> {
        val manifest = (sha(clip) + "  " + member + "\n").toByteArray()
        val raw = ByteArrayOutputStream()
        ZipOutputStream(raw).use { zip ->
            for ((name, data) in mapOf(member to bytes, "SHA256SUMS.txt" to manifest)) {
                zip.putNextEntry(ZipEntry(name)); zip.write(data); zip.closeEntry()
            }
        }
        return raw.toByteArray() to sha(manifest)
    }
    private fun temp(block: (File) -> Unit) {
        val root = Files.createTempDirectory("mmbr-media-recovery-").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }
    @Test fun explicitRepairReplacesCorruptOrMissingMediaWithAuthenticatedBytes() = temp { root ->
        val (zip, pin) = bundle()
        val pack = OpenCasterMediaPack(root)
        val item = pack.installPinned(ByteArrayInputStream(zip), pin).media.single()
        item.file.writeBytes(byteArrayOf(4, 3, 2, 1))
        assertFalse(pack.verifyPinned(item, pin))
        assertEquals(item, pack.repairPinned(ByteArrayInputStream(zip), pin).media.single())
        assertTrue(pack.verifyPinned(item, pin))
        item.file.delete()
        assertNull(pack.installedPinned(pin))
        assertEquals(item, pack.repairPinned(ByteArrayInputStream(zip), pin).media.single())
        assertTrue(pack.verifyPinned(item, pin))
        assertEquals(listOf(pin), root.listFiles()!!.map { it.name })
    }
    @Test fun rejectedOrCancelledRepairPreservesExistingLibrary() = temp { root ->
        val (zip, pin) = bundle()
        val pack = OpenCasterMediaPack(root)
        val old = pack.installPinned(ByteArrayInputStream(zip), pin)
        assertFails { pack.repairPinned(ByteArrayInputStream(bundle(byteArrayOf(0)).first), pin) }
        var cancel = false
        assertFailsWith<OpenCasterMediaPack.Cancelled> {
            pack.repairPinned(ByteArrayInputStream(zip), pin, { cancel }) { if (it > zip.size) cancel = true }
        }
        assertEquals(old, pack.installedPinned(pin))
        assertTrue(pack.verifyPinned(old.media.single(), pin))
        assertEquals(listOf(pin), root.listFiles()!!.map { it.name })
    }
    @Test fun interruptionBeforePromotionRestoresPreviousCommittedDirectory() = temp { root ->
        val (zip, pin) = bundle()
        val pack = OpenCasterMediaPack(root)
        val old = pack.installPinned(ByteArrayInputStream(zip), pin)
        Files.move(File(root, pin).toPath(), File(root, ".rollback-$pin").toPath())
        val stage = File(root, ".import-123").apply { mkdir() }
        File(stage, "input.zip").writeBytes(byteArrayOf(0))
        assertEquals(old, OpenCasterMediaPack(root).installedPinned(pin))
        assertTrue(pack.verifyPinned(old.media.single(), pin))
        assertEquals(listOf(pin), root.listFiles()!!.map { it.name })
    }
    @Test fun interruptionAfterPromotionKeepsNewCommittedDirectory() = temp { root ->
        val (zip, pin) = bundle()
        val pack = OpenCasterMediaPack(root)
        val committed = pack.installPinned(ByteArrayInputStream(zip), pin)
        File(root, ".rollback-$pin").mkdir()
        File(root, ".rollback-$pin/old").writeText("old")
        File(root, ".import-123").mkdir()
        assertEquals(committed, OpenCasterMediaPack(root).installedPinned(pin))
        assertTrue(pack.verifyPinned(committed.media.single(), pin))
        assertEquals(listOf(pin), root.listFiles()!!.map { it.name })
    }
    @Test fun recoveryDoesNotFollowLinksOrRemoveUnrelatedFiles() = temp { root ->
        val (zip, pin) = bundle()
        val outside = File(root, "unrelated").apply { mkdir() }
        val sentinel = File(outside, "sentinel").apply { writeText("keep") }
        val stage = File(root, ".import-123").apply { mkdir() }
        Files.createSymbolicLink(File(stage, "redirect").toPath(), outside.toPath())
        val pack = OpenCasterMediaPack(root)
        assertNull(pack.installedPinned(pin))
        assertEquals("keep", sentinel.readText())
        assertFalse(stage.exists())
        pack.installPinned(ByteArrayInputStream(zip), pin)
        assertEquals("keep", sentinel.readText())
    }
    @Test fun malformedRollbackOrActiveLinkFailsClosedWithoutDeletingTarget() = temp { root ->
        val (zip, pin) = bundle()
        val target = File(root, "outside").apply { mkdir() }
        val sentinel = File(target, "sentinel").apply { writeText("keep") }
        val rollback = File(root, ".rollback-$pin")
        Files.createSymbolicLink(rollback.toPath(), target.toPath())
        val pack = OpenCasterMediaPack(root)
        assertNull(pack.installedPinned(pin))
        assertFails { pack.repairPinned(ByteArrayInputStream(zip), pin) }
        Files.delete(rollback.toPath())
        Files.createSymbolicLink(File(root, pin).toPath(), target.toPath())
        assertFails { pack.repairPinned(ByteArrayInputStream(zip), pin) }
        assertEquals("keep", sentinel.readText())
        Files.delete(File(root, pin).toPath())
    }
}

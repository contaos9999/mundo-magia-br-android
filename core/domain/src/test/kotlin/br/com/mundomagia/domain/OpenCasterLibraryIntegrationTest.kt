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

class OpenCasterLibraryIntegrationTest {
    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun bundle(): Pair<ByteArray, String> {
        val name = "zz_spell_assets/957/957/assets/lumos_video_payoff.mp4"
        val clip = byteArrayOf(1,2,3)
        val manifest = (sha(clip)+"  "+name+"\n").toByteArray()
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use { out ->
            for ((n, b) in mapOf(name to clip, "SHA256SUMS.txt" to manifest)) {
                out.putNextEntry(ZipEntry(n)); out.write(b); out.closeEntry()
            }
        }
        return zip.toByteArray() to sha(manifest)
    }
    private fun temp(block: (File) -> Unit) {
        val dir = Files.createTempDirectory("pack-maintenance-").toFile()
        try { block(dir) } finally { dir.deleteRecursively() }
    }
    @Test fun diagnosticUsesPinnedManifestAndReportsMissingMedia() = temp { root ->
        val (zip,pin) = bundle(); val pack = OpenCasterMediaPack(root)
        assertEquals(OpenCasterLibraryMaintenance.State.ABSENT,pack.diagnosticsPinned(pin).state)
        val installed = pack.installPinned(ByteArrayInputStream(zip),pin)
        val info = pack.diagnosticsPinned(pin)
        assertEquals(OpenCasterLibraryMaintenance.State.PRESENT,info.state); assertEquals(1,info.expected)
        installed.media.single().file.delete()
        assertEquals(1,pack.diagnosticsPinned(pin).missing)
        assertEquals(OpenCasterLibraryMaintenance.State.INCOMPLETE,pack.diagnosticsPinned(pin).state)
        assertNull(pack.installedPinned(pin))
        pack.repairPinned(ByteArrayInputStream(zip),pin)
        assertEquals(OpenCasterLibraryMaintenance.State.PRESENT,pack.diagnosticsPinned(pin).state)
        File(root,"$pin/SHA256SUMS.txt").writeText("tampered")
        assertEquals(OpenCasterLibraryMaintenance.State.MANIFEST_INVALID,pack.diagnosticsPinned(pin).state)
    }
    @Test fun removeAndReinstallWithoutRevivingRemovedDirectory() = temp { root ->
        val (zip,pin) = bundle(); val pack = OpenCasterMediaPack(root)
        val installed = pack.installPinned(ByteArrayInputStream(zip),pin)
        assertFalse(pack.removePinned(pin){false}.removed); assertEquals(installed,pack.installedPinned(pin))
        assertTrue(pack.removePinned(pin){true}.removed); assertNull(pack.installedPinned(pin))
        File(root,".removed-$pin").mkdir(); File(root,".removed-$pin/old").writeText("discard")
        assertEquals(OpenCasterLibraryMaintenance.State.ABSENT,pack.diagnosticsPinned(pin).state)
        assertFalse(File(root,".removed-$pin").exists())
        assertEquals(installed,pack.installPinned(ByteArrayInputStream(zip),pin))
    }
}

package br.com.mundomagia.domain

import java.io.File
import java.nio.file.Files
import org.junit.Test
import kotlin.test.*

class OpenCasterLibraryMaintenanceTest {
    private val pin = "a".repeat(64)
    private val one = "b".repeat(64) + ".mp3"
    private val two = "c".repeat(64) + ".mp4"
    private val m = OpenCasterLibraryMaintenance
    private fun temp(block: (File) -> Unit) {
        val root = Files.createTempDirectory("media-maintenance-").toFile()
        try { block(root) } finally { root.deleteRecursively() }
    }
    @Test fun missingAndInvalidFilesAreCountedWithoutClaimingHashProof() = temp { root ->
        assertEquals(OpenCasterLibraryMaintenance.State.ABSENT, m.inspect(root,pin,setOf(one,two)).state)
        val active = File(root,pin).apply { mkdir() }
        File(active,one).writeBytes(byteArrayOf(1,2,3))
        val partial = m.inspect(root,pin,setOf(one,two))
        assertEquals(OpenCasterLibraryMaintenance.State.INCOMPLETE,partial.state); assertEquals(1,partial.missing); assertEquals(3L,partial.presentBytes)
        File(active,two).createNewFile()
        assertEquals(1,m.inspect(root,pin,setOf(one,two)).invalid)
        File(active,two).writeText("clip")
        assertEquals(OpenCasterLibraryMaintenance.State.PRESENT,m.inspect(root,pin,setOf(one,two)).state)
    }
    @Test fun removalOnlyTouchesPinnedDirectoryAndPreservesOtherFiles() = temp { root ->
        File(root,pin).mkdir(); File(root,"$pin/$one").writeText("clip")
        val other = File(root,"preferences").apply { writeText("keep") }
        assertEquals(OpenCasterLibraryMaintenance.Removal(true,false),m.remove(root,pin){true})
        assertFalse(File(root,pin).exists()); assertEquals("keep",other.readText())
        assertEquals(OpenCasterLibraryMaintenance.Removal(false,false),m.remove(root,pin){true})
    }
    @Test fun revocationBeforeCommitPreservesPack() = temp { root ->
        File(root,pin).mkdir(); var checks = 0
        assertFalse(m.remove(root,pin){++checks == 1}.removed)
        assertTrue(File(root,pin).isDirectory)
    }
    @Test fun cleanupAfterInterruptedRemovalNeverRestoresOrFollowsLinks() = temp { root ->
        val outside = File(root,"keep").apply { mkdir() }; File(outside,"file").writeText("sentinel")
        val trash = File(root,".removed-$pin").apply { mkdir() }
        Files.createSymbolicLink(File(trash,"link").toPath(),outside.toPath())
        m.cleanup(root,pin)
        assertFalse(trash.exists()); assertFalse(File(root,pin).exists()); assertEquals("sentinel",File(outside,"file").readText())
    }
    @Test fun forgedPathsAndDirectoryLinksAreRejected() = temp { root ->
        assertFails { m.inspect(root,pin,setOf("../secret.mp3")) }
        assertFails { m.remove(root,"../escape"){true} }
        val outside = File(root,"outside").apply { mkdir() }; File(outside,"sentinel").writeText("keep")
        Files.createSymbolicLink(File(root,pin).toPath(),outside.toPath())
        assertEquals(OpenCasterLibraryMaintenance.State.MANIFEST_INVALID,m.inspect(root,pin,setOf(one)).state)
        assertFails { m.remove(root,pin){true} }; assertEquals("keep",File(outside,"sentinel").readText())
    }
}

package br.com.mundomagia.domain

import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

/** Storage operations only. Caller owns the pack lock, manifest verification and session policy. */
object OpenCasterLibraryMaintenance {
    data class Diagnostics(val state: State, val expected: Int, val missing: Int, val invalid: Int,
                           val presentBytes: Long, val freeBytes: Long)
    enum class State { ABSENT, MANIFEST_INVALID, INCOMPLETE, PRESENT }
    data class Removal(val removed: Boolean, val cleanupPending: Boolean)
    private val PIN = Regex("[0-9a-f]{64}")
    private val MEDIA = Regex("[0-9a-f]{64}\\.(mp3|mp4)")
    private const val MAX_MEMBER = 256L * 1024 * 1024

    private fun checkedRoot(root: File, pin: String) {
        require(PIN.matches(pin) && Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
    }
    fun unavailable(state: State, freeBytes: Long = 0L) = Diagnostics(state, 0, 0, 0, 0, freeBytes.coerceAtLeast(0))

    /** Presence/size diagnostics, never a new SHA or decode proof. */
    fun inspect(root: File, pin: String, names: Set<String>): Diagnostics {
        checkedRoot(root, pin)
        require(names.size in 1..4096 && names.all(MEDIA::matches))
        val active = File(root, pin)
        if (!Files.exists(active.toPath(), NOFOLLOW_LINKS)) return unavailable(State.ABSENT, root.usableSpace)
        if (!Files.isDirectory(active.toPath(), NOFOLLOW_LINKS)) return unavailable(State.MANIFEST_INVALID, root.usableSpace)
        var missing = 0; var invalid = 0; var bytes = 0L
        for (name in names) {
            val file = File(active, name)
            when {
                !Files.exists(file.toPath(), NOFOLLOW_LINKS) -> missing++
                !Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) || file.length() !in 1L..MAX_MEMBER -> invalid++
                else -> bytes += file.length()
            }
        }
        return Diagnostics(if (missing + invalid == 0) State.PRESENT else State.INCOMPLETE,
            names.size, missing, invalid, bytes, root.usableSpace.coerceAtLeast(0))
    }

    /** Explicit removal of just the pinned optional pack. Rename is the commit point. */
    fun remove(root: File, pin: String, allowed: () -> Boolean): Removal {
        checkedRoot(root, pin)
        if (!allowed()) return Removal(false, false)
        val active = File(root, pin)
        val removed = File(root, ".removed-$pin")
        cleanup(root, pin)
        if (!Files.exists(active.toPath(), NOFOLLOW_LINKS)) return Removal(false, false)
        require(Files.isDirectory(active.toPath(), NOFOLLOW_LINKS))
        if (!allowed()) return Removal(false, false)
        Files.move(active.toPath(), removed.toPath(), ATOMIC_MOVE)
        return Removal(true, !runCatching { cleanup(root, pin) }.isSuccess)
    }

    /** A crash after commit must not restore a deliberately removed pack. Never follows links. */
    fun cleanup(root: File, pin: String) {
        checkedRoot(root, pin)
        val removed = File(root, ".removed-$pin")
        if (!Files.exists(removed.toPath(), NOFOLLOW_LINKS)) return
        require(Files.isDirectory(removed.toPath(), NOFOLLOW_LINKS))
        Files.walk(removed.toPath()).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }
}

package br.com.mundomagia.domain

import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.security.MessageDigest

/** Optional presentation preferences only; neither a gesture nor a protected grant. */
class OpenCasterMediaPreferences(private val root: File) {
    enum class PatronusMode { NONE, RANDOM, FIXED }
    data class Value(
        val spellVideos: Boolean = true,
        val patronusMode: PatronusMode = PatronusMode.NONE,
        val patronusKey: String? = null,
        val mishapVideos: Boolean = false,
        /** The animal this profile chose for the app's own Patronus; null while it has not chosen. */
        val animal: PatronusAnimal? = null,
    ) {
        init { require(if (patronusMode == PatronusMode.FIXED) patronusKey?.matches(HEX) == true else patronusKey == null) }
    }

    fun read(profileId: String?): Value = if (!validProfile(profileId)) Value(spellVideos = false) else runCatching{readStored(profileId)?:Value()}.getOrDefault(Value(spellVideos = false))

    /** Distinguish absent settings from an explicit default. Corrupt local data must not be replaced by import. */
    fun readStored(profileId:String?):Value? = synchronized(LOCK) {
        if(!validProfile(profileId))return@synchronized null
        if(!Files.exists(root.toPath(),NOFOLLOW_LINKS))return@synchronized null
        require(Files.isDirectory(root.toPath(),NOFOLLOW_LINKS))
        val file=profileFile(checkNotNull(profileId))
        if(!Files.exists(file.toPath(),NOFOLLOW_LINKS))return@synchronized null
        require(Files.isRegularFile(file.toPath(),NOFOLLOW_LINKS) && file.length() in 1L..256L)
            val rows = file.readLines(Charsets.UTF_8)
            require(rows[1] in setOf("0", "1"))
            val mishaps = when {
                rows.size == 4 && rows[0] == "1" -> false
                (rows.size == 5 && rows[0] == "2" || rows.size == 6 && rows[0] == "3") && rows[4] in setOf("0", "1") -> rows[4] == "1"
                else -> error("Unsupported preference format")
            }
        Value(rows[1] == "1", PatronusMode.valueOf(rows[2]), rows[3].takeUnless { it == "-" }, mishaps, rows.getOrNull(5)?.let(PatronusAnimal::byId))
    }

    /** Caller still owns session policy; a stale caller may not commit its pending preference. */
    fun save(profileId: String, value: Value, stillAllowed: () -> Boolean = { true }): Boolean = synchronized(LOCK) {
        require(validProfile(profileId))
        if (!stillAllowed()) return@synchronized false
        require(root.mkdirs() || Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
        require(!Files.isSymbolicLink(root.toPath()))
        val target = profileFile(profileId)
        require(!Files.exists(target.toPath(), NOFOLLOW_LINKS) || Files.isRegularFile(target.toPath(), NOFOLLOW_LINKS))
        val temp = Files.createTempFile(root.toPath(), ".profile-", ".tmp")
        try {
            val text = "${if (value.animal == null) 2 else 3}\n${if (value.spellVideos) 1 else 0}\n${value.patronusMode.name}\n${value.patronusKey ?: "-"}\n${if (value.mishapVideos) 1 else 0}\n" + value.animal?.let { it.id + "\n" }.orEmpty()
            FileOutputStream(temp.toFile()).use { stream ->
                stream.write(text.toByteArray(Charsets.UTF_8))
                stream.fd.sync()
            }
            if (!stillAllowed()) return@synchronized false
            Files.move(temp, target.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } finally { Files.deleteIfExists(temp) }
    }

    private fun profileFile(id: String) = File(root, digest("profile-v1\u0000" + id) + ".prefs")

    companion object {
        private val LOCK = Any()
        private val HEX = Regex("[0-9a-f]{64}")
        private fun validProfile(id: String?) = id != null && id.isNotBlank() && id.length <= 128 && id.none { it.isISOControl() }
        private fun digest(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        /** Include identity and bytes so a later pack cannot silently replace a selected Patronus. */
        fun patronusKey(media: OpenCasterMediaPack.Media): String {
            require(media.kind == OpenCasterMediaPack.Kind.PATRONUS && HEX.matches(media.sha256))
            return digest(media.member + "\u0000" + media.sha256)
        }
        /** Only a rejected trace in a live training session may request this optional presentation. */
        fun practiceMishap(catalog: OpenCasterMediaCatalog, value: Value, motionAllowed: Boolean): OpenCasterMediaPack.Media? =
            if (value.mishapVideos && motionAllowed)
                OpenCasterEventMedia.select(catalog, OpenCasterEventMedia.Event.MISHAP, variant = 0)
            else null

        /** No effects are emitted here. The caller must separately validate the actual session. */
        fun presentation(catalog: OpenCasterMediaCatalog, canonicalId: String, value: Value,
                         motionAllowed: Boolean, randomIndex: Int = -1): OpenCasterMediaCatalog.Payoff {
            if (!value.spellVideos || !motionAllowed) return OpenCasterMediaCatalog.Payoff(null, null)
            val patronus = if (canonicalId != "expecto_patronum") null else when (value.patronusMode) {
                PatronusMode.NONE -> null
                PatronusMode.RANDOM -> catalog.randomPatronus(randomIndex)
                PatronusMode.FIXED -> catalog.patronuses.singleOrNull { patronusKey(it) == value.patronusKey }
            }
            return catalog.payoff(canonicalId, patronus?.subject)
        }
    }
}

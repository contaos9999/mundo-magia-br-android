package br.com.mundomagia.domain

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipFile

/** Optional local media only. This import never emits a gesture, grant, or device command. */
class OpenCasterMediaPack(private val root: File) {
    enum class Kind { SPELL_SOUND, SPELL_VIDEO, PATRONUS, MISHAP, CELEBRATION, DUEL_INTRO, WAKE, MOVEMENT, HOUSE, SUPPLEMENTAL }
    data class Media(val member: String, val sha256: String, val file: File, val kind: Kind, val subject: String)
    data class Installed(val archiveSha256: String, val entries: Int, val media: List<Media>)
    data class Route(val kind: Kind, val subject: String)
    class Cancelled : IllegalStateException("Importação cancelada")

    fun install(input: InputStream, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): Installed =
        installPinned(input, MANIFEST_SHA256, cancelled, progress)

    /** Explicit repair of the same authenticated package; never silently replace a library. */
    fun repair(input: InputStream, cancelled: () -> Boolean = { false }, progress: (Long) -> Unit = {}): Installed =
        repairPinned(input, MANIFEST_SHA256, cancelled, progress)

    internal fun repairPinned(input: InputStream, expected: String, cancelled: () -> Boolean = { false },
                              progress: (Long) -> Unit = {}): Installed =
        installInternal(input, expected, true, cancelled, progress)

    // The production entry point always pins the audited manifest. Internal override is for fixtures.
    internal fun installPinned(input: InputStream, expected: String, cancelled: () -> Boolean = { false },
                               progress: (Long) -> Unit = {}): Installed =
        installInternal(input, expected, false, cancelled, progress)

    private fun installInternal(input: InputStream, expected: String, replaceExisting: Boolean,
                                cancelled: () -> Boolean, progress: (Long) -> Unit): Installed = synchronized(LOCK) {
        require(HEX.matches(expected))
        require(root.mkdirs() || Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
        require(Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
        recover(expected)
        val active = File(root, expected)
        val existing = Files.exists(active.toPath(), NOFOLLOW_LINKS)
        require(!existing || (replaceExisting && Files.isDirectory(active.toPath(), NOFOLLOW_LINKS))) {
            "Pacote já instalado; preserve a versão existente"
        }
        val stage = Files.createTempDirectory(root.toPath(), ".import-").toFile()
        try {
            val archive = File(stage, "input.zip")
            val archiveSha = archive.outputStream().use { copy(input, it, MAX_ARCHIVE, cancelled, progress).sha }
            val content = File(stage, "verified").also { require(it.mkdir()) }
            val media = mutableListOf<Media>()
            var count: Int
            ZipFile(archive).use { zip ->
                val all = zip.entries().asSequence().take(MAX_ENTRIES + 1).toList()
                count = all.size
                require(count in 1..MAX_ENTRIES)
                require(all.all { safeName(it.name, it.isDirectory) }) { "Caminho ZIP inválido" }
                require(all.map { it.name.trimEnd('/').lowercase(Locale.ROOT) }.toSet().size == count) { "Entrada duplicada" }
                val files = all.filterNot { it.isDirectory }
                val manifest = files.single { it.name == MANIFEST }
                require(manifest.size in 1..MAX_MANIFEST.toLong())
                val raw = zip.getInputStream(manifest).use { stream ->
                    val out = java.io.ByteArrayOutputStream()
                    val proof = copy(stream, out, MAX_MANIFEST.toLong(), cancelled)
                    require(proof.sha == expected && proof.crc == manifest.crc && proof.bytes == manifest.size)
                    out.toByteArray()
                }
                val sums = parse(raw)
                require(sums.keys == files.filter { it.name != MANIFEST }.map { it.name }.toSet()) { "Inventário divergente" }
                var expanded = 0L
                for (entry in files.filter { it.name != MANIFEST }) {
                    require(entry.size in 0..MAX_MEMBER && entry.crc >= 0)
                    require(entry.size <= MAX_EXPANDED - expanded) { "Expansão excessiva" }
                    expanded += entry.size
                }
                require(content.usableSpace >= expanded + RESERVE) { "Espaço insuficiente" }
                var extracted = 0L
                for (entry in files.filter { it.name != MANIFEST }) {
                    if (cancelled()) throw Cancelled()
                    val route = route(entry.name)
                    val target = route?.let { File(content, storageName(entry.name)) }
                    val sink = target?.outputStream()
                    val proof = try {
                        zip.getInputStream(entry).use { stream ->
                            copy(stream, sink, entry.size, cancelled) { progress(archive.length() + extracted + it) }
                        }
                    } finally { sink?.close() }
                    require(proof.bytes == entry.size && proof.crc == entry.crc && proof.sha == sums.getValue(entry.name)) { "Mídia ou entrada adulterada" }
                    extracted += proof.bytes
                    if (route != null && target != null) {
                        require(proof.bytes > 0) { "Mídia vazia" }
                        media += Media(entry.name, proof.sha, File(active, target.name), route.kind, route.subject)
                    }
                }
                require(media.isNotEmpty()) { "Nenhuma mídia compatível identificada" }
                File(content, MANIFEST).writeBytes(raw)
                File(content, "archive.sha256").writeText(archiveSha + "\n")
                File(content, "entry-count.txt").writeText(count.toString() + "\n")
            }
            if (cancelled()) throw Cancelled()
            // No copy fallback. The rollback directory represents the previously committed version.
            // All writes are inside the app's storage; the process-wide lock excludes concurrent imports.
            val rollback = File(root, ".rollback-" + expected)
            if (existing) Files.move(active.toPath(), rollback.toPath(), ATOMIC_MOVE)
            try {
                Files.move(content.toPath(), active.toPath(), ATOMIC_MOVE)
            } catch (e: Exception) {
                if (existing && !Files.exists(active.toPath(), NOFOLLOW_LINKS)) {
                    try { Files.move(rollback.toPath(), active.toPath(), ATOMIC_MOVE) }
                    catch (restore: Exception) { e.addSuppressed(restore) }
                }
                throw e
            }
            // A failed cleanup is recoverable at the next open, not a failed commit.
            if (existing) runCatching { removeTree(rollback) }
            Installed(archiveSha, count, media.toList())
        } finally { runCatching { removeTree(stage) } }
    }

    /** Recover process interruption only; not a guarantee against device/storage power loss. */
    private fun recover(expected: String) {
        require(Files.isDirectory(root.toPath(), NOFOLLOW_LINKS))
        val active = File(root, expected)
        val rollback = File(root, ".rollback-" + expected)
        if (Files.exists(rollback.toPath(), NOFOLLOW_LINKS)) {
            require(Files.isDirectory(rollback.toPath(), NOFOLLOW_LINKS))
            if (!Files.exists(active.toPath(), NOFOLLOW_LINKS)) {
                Files.move(rollback.toPath(), active.toPath(), ATOMIC_MOVE)
            } else {
                require(Files.isDirectory(active.toPath(), NOFOLLOW_LINKS))
                removeTree(rollback)
            }
        }
        OpenCasterLibraryMaintenance.cleanup(root, expected)
        // Only transaction directories created by this importer; never follow symbolic links.
        root.listFiles()?.filter { STAGING.matches(it.name) }?.forEach(::removeTree)
    }

    private fun removeTree(file: File) {
        if (!Files.exists(file.toPath(), NOFOLLOW_LINKS)) return
        Files.walk(file.toPath()).use { paths ->
            paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
        }
    }

    fun diagnostics(): OpenCasterLibraryMaintenance.Diagnostics = diagnosticsPinned(MANIFEST_SHA256)

    internal fun diagnosticsPinned(expected: String): OpenCasterLibraryMaintenance.Diagnostics = synchronized(LOCK) {
        val maintenance = OpenCasterLibraryMaintenance
        val invalid = OpenCasterLibraryMaintenance.State.MANIFEST_INVALID
        val absent = OpenCasterLibraryMaintenance.State.ABSENT
        if (!HEX.matches(expected)) return@synchronized maintenance.unavailable(invalid)
        if (!Files.exists(root.toPath(), NOFOLLOW_LINKS))
            return@synchronized maintenance.unavailable(absent, root.parentFile?.usableSpace ?: 0L)
        if (!Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) return@synchronized maintenance.unavailable(invalid)
        runCatching {
            recover(expected)
            val active = File(root, expected)
            if (!Files.exists(active.toPath(), NOFOLLOW_LINKS)) return@synchronized maintenance.unavailable(absent, root.usableSpace)
            require(Files.isDirectory(active.toPath(), NOFOLLOW_LINKS))
            val mf = File(active, MANIFEST)
            require(Files.isRegularFile(mf.toPath(), NOFOLLOW_LINKS) && mf.length() in 1..MAX_MANIFEST.toLong())
            val raw = mf.readBytes()
            require(hash(raw) == expected)
            val names = parse(raw).keys.filter { route(it) != null }.map(::storageName).toSet()
            val info = maintenance.inspect(root, expected, names)
            if (info.state == OpenCasterLibraryMaintenance.State.PRESENT && installedPinned(expected) == null)
                info.copy(state = invalid) else info
        }.getOrElse { maintenance.unavailable(invalid, root.usableSpace) }
    }

    /** The caller must obtain the existing parent/session authorization and stop optional playback. */
    fun remove(allowed: () -> Boolean): OpenCasterLibraryMaintenance.Removal = removePinned(MANIFEST_SHA256, allowed)

    internal fun removePinned(expected: String, allowed: () -> Boolean): OpenCasterLibraryMaintenance.Removal = synchronized(LOCK) {
        require(HEX.matches(expected))
        if (!allowed() || !Files.exists(root.toPath(), NOFOLLOW_LINKS))
            return@synchronized OpenCasterLibraryMaintenance.Removal(false, false)
        recover(expected)
        OpenCasterLibraryMaintenance.remove(root, expected, allowed)
    }

    /** Reopen only the pinned installed version. Availability is not a new integrity proof. */
    fun installed(): Installed? = installedPinned(MANIFEST_SHA256)

    internal fun installedPinned(expected: String): Installed? = synchronized(LOCK) {
        if (!HEX.matches(expected) || !Files.isDirectory(root.toPath(), NOFOLLOW_LINKS)) return@synchronized null
        val active = File(root, expected)
        runCatching {
            recover(expected)
            require(Files.isDirectory(active.toPath(), NOFOLLOW_LINKS))
            val mf = File(active, MANIFEST)
            require(Files.isRegularFile(mf.toPath(), NOFOLLOW_LINKS) && mf.length() in 1..MAX_MANIFEST.toLong())
            val raw = mf.readBytes()
            require(hash(raw) == expected)
            val media = parse(raw).mapNotNull { (member, sha) ->
                route(member)?.let { r ->
                    val file = File(active, storageName(member))
                    require(Files.isRegularFile(file.toPath(), NOFOLLOW_LINKS) && file.length() in 1..MAX_MEMBER)
                    Media(member, sha, file, r.kind, r.subject)
                }
            }
            val shaFile = File(active, "archive.sha256")
            val countFile = File(active, "entry-count.txt")
            require(Files.isRegularFile(shaFile.toPath(), NOFOLLOW_LINKS) && Files.isRegularFile(countFile.toPath(), NOFOLLOW_LINKS))
            require(shaFile.length() == 65L && countFile.length() in 2..6)
            val sha = shaFile.readText().trim()
            val count = countFile.readText().trim().toInt()
            require(HEX.matches(sha) && count in 1..MAX_ENTRIES && media.isNotEmpty())
            Installed(sha, count, media)
        }.getOrNull()
    }

    /** Run off the UI thread before allowing preview. Never called to authorize a spell. */
    fun verify(media: Media): Boolean = verifyPinned(media, MANIFEST_SHA256)

    internal fun verifyPinned(media: Media, expected: String): Boolean = synchronized(LOCK) {
        val catalog = installedPinned(expected) ?: return@synchronized false
        val entry = catalog.media.firstOrNull { it == media } ?: return@synchronized false
        runCatching { entry.file.inputStream().use { copy(it, null, MAX_MEMBER, { false }).sha == entry.sha256 } }.getOrDefault(false)
    }

    companion object {
        const val MANIFEST_SHA256 = "8aee1a66f0f6a2db85c84e29cb84a2ec5590189f6618a4b06d6017a49bacf0f3"
        private const val MANIFEST = "SHA256SUMS.txt"
        private const val PREFIX = "zz_spell_assets/957/957/assets/"
        private const val MAX_ENTRIES = 4096
        private const val MAX_MANIFEST = 1024 * 1024
        private const val MAX_ARCHIVE = 640L * 1024 * 1024
        private const val MAX_MEMBER = 256L * 1024 * 1024
        private const val MAX_EXPANDED = 2L * 1024 * 1024 * 1024
        private const val RESERVE = 32L * 1024 * 1024
        private val HEX = Regex("[0-9a-f]{64}")
        private val STAGING = Regex("\\.import-[0-9]+")
        private val LOCK = Any()
        private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
        private fun ByteArray.hex() = joinToString("") { "%02x".format(it.toInt() and 255) }
        private fun safeName(name: String, dir: Boolean = false): Boolean {
            val path = if (dir) name.removeSuffix("/") else name
            return path.length in 1..512 && path.none { it == '\\' || it == ':' || it.isISOControl() } &&
                path.split('/').all { it.isNotEmpty() && it != "." && it != ".." && it.length <= 255 }
        }
        private fun parse(raw: ByteArray): Map<String, String> {
            val sums = linkedMapOf<String, String>()
            for (line in Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(raw)).toString().lineSequence().filter { it.isNotEmpty() }) {
                require(line.length >= 67 && line.substring(64, 66) == "  ")
                val digest = line.substring(0, 64)
                val name = line.substring(66)
                require(HEX.matches(digest) && safeName(name) && name != MANIFEST && sums.put(name, digest) == null)
                require(sums.size <= MAX_ENTRIES)
            }
            require(sums.isNotEmpty())
            return sums
        }
        private fun storageName(member: String) = hash(member.toByteArray(Charsets.UTF_8)) + "." + member.substringAfterLast('.').lowercase(Locale.ROOT)
        private data class Proof(val sha: String, val crc: Long, val bytes: Long)
        private fun copy(input: InputStream, out: OutputStream?, limit: Long, cancelled: () -> Boolean,
                         progress: (Long) -> Unit = {}): Proof {
            val md = MessageDigest.getInstance("SHA-256")
            val crc = CRC32()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                if (cancelled()) throw Cancelled()
                val n = input.read(buffer)
                if (n < 0) break
                require(n > 0 && n <= limit - total) { "Limite de entrada excedido" }
                md.update(buffer, 0, n); crc.update(buffer, 0, n); out?.write(buffer, 0, n)
                total += n
                progress(total)
            }
            return Proof(md.digest().hex(), crc.value, total)
        }
        fun route(member: String): Route? {
            if (!safeName(member) || !member.startsWith(PREFIX)) return null
            val name = member.removePrefix(PREFIX).lowercase(Locale.ROOT)
            if ('/' in name || !name.endsWith(".mp3") && !name.endsWith(".mp4")) return null
            val stem = name.substringBeforeLast('.')
            val sound = Regex("sfx_(.+)_cast_0[1-5]").matchEntire(stem)
            val payoff = Regex("(.+)_video_payoff").matchEntire(stem)
            return when {
                name.endsWith(".mp3") && sound != null -> Route(Kind.SPELL_SOUND, sound.groupValues[1])
                name.endsWith(".mp4") && payoff != null -> Route(Kind.SPELL_VIDEO, payoff.groupValues[1])
                name.endsWith(".mp4") && stem.startsWith("sfx_patronus_") -> Route(Kind.PATRONUS, stem.removePrefix("sfx_patronus_"))
                name.endsWith(".mp4") && stem.startsWith("spellcasting_mishap_") -> Route(Kind.MISHAP, stem)
                name == "payoff_maxlevel.mp4" -> Route(Kind.CELEBRATION, stem)
                name == "tutorial_end_transition.mp4" -> Route(Kind.DUEL_INTRO, stem)
                name == "sfx_wandawake_long.mp3" -> Route(Kind.WAKE, stem)
                name == "sfx_wandmovement_generalloop.mp3" -> Route(Kind.MOVEMENT, stem)
                name.endsWith(".mp3") && stem.startsWith("ui_choose_house_") -> Route(Kind.HOUSE, stem.removePrefix("ui_choose_house_"))
                else -> Route(Kind.SUPPLEMENTAL, stem)
            }
        }
        /** No substring matching: ambiguous normalized names must remain supplemental. */
        fun canonicalId(subject: String, namesById: Map<String, Set<String>>): String? {
            fun key(s: String) = s.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
            val wanted = key(subject)
            if (wanted.isBlank()) return null
            return namesById.filter { (id, names) -> (names + id).any { key(it) == wanted } }.keys.singleOrNull()
        }
    }
}

package br.com.mundomagia.domain

import java.util.Locale

/** Read-only index of authenticated local assets. No recognition, progression or device grants. */
class OpenCasterMediaCatalog(installed: OpenCasterMediaPack.Installed, namesById: Map<String, Set<String>>) {
    data class Item(val media: OpenCasterMediaPack.Media, val spellId: String?)
    data class Page(val items: List<Item>, val total: Int, val offset: Int)
    data class Payoff(val video: OpenCasterMediaPack.Media?, val patronus: OpenCasterMediaPack.Media?)
    private val ids = namesById.keys.toSet()
    val items: List<Item> = installed.media.sortedBy { it.member }.map { media ->
        val spell = when (media.kind) {
            OpenCasterMediaPack.Kind.SPELL_SOUND, OpenCasterMediaPack.Kind.SPELL_VIDEO ->
                OpenCasterMediaPack.canonicalId(media.subject, namesById)
            else -> null
        }
        Item(media, spell)
    }
    private val bySpell = items.filter { it.spellId != null }.groupBy { it.spellId }
    private val byKind = items.groupBy { it.media.kind }
    val patronuses: List<OpenCasterMediaPack.Media> = byKind[OpenCasterMediaPack.Kind.PATRONUS].orEmpty()
        .map { it.media }.groupBy { normalize(it.subject) }.values.mapNotNull { it.singleOrNull() }
        .sortedBy { it.subject }
    fun count(kind: OpenCasterMediaPack.Kind) = byKind[kind].orEmpty().size
    fun browse(kind: OpenCasterMediaPack.Kind?, query: String = "", offset: Int = 0, limit: Int = 30): Page {
        require(offset >= 0 && limit in 1..100 && query.length <= 128)
        val q = normalize(query)
        val candidates = (if (kind == null) items else byKind[kind].orEmpty()).filter {
            q.isEmpty() || normalize(it.media.subject).contains(q) || normalize(it.spellId.orEmpty()).contains(q)
        }
        return Page(candidates.drop(offset).take(limit), candidates.size, offset)
    }
    /** Exact book route, not a substring search or a spell execution. */
    fun browseSpell(spellId: String, kind: OpenCasterMediaPack.Kind? = null, query: String = "",
                    offset: Int = 0, limit: Int = 30): Page {
        require(offset >= 0 && limit in 1..100 && query.length <= 128)
        if (spellId !in ids) return Page(emptyList(), 0, offset)
        val linked = bySpell[spellId].orEmpty() + if (spellId == "expecto_patronum")
            patronuses.map { Item(it, null) } else emptyList()
        val q = normalize(query)
        val candidates = linked.filter { (kind == null || it.media.kind == kind) &&
            (q.isEmpty() || normalize(it.media.subject).contains(q) || normalize(it.spellId.orEmpty()).contains(q)) }
        return Page(candidates.drop(offset).take(limit), candidates.size, offset)
    }
    fun variants(spellId: String): List<OpenCasterMediaPack.Media> = bySpell[spellId].orEmpty()
        .filter { it.media.kind == OpenCasterMediaPack.Kind.SPELL_SOUND }.map { it.media }
    /** A duplicate payoff or ambiguous spell never wins by arbitrary file order. */
    fun payoff(spellId: String, patronusSubject: String? = null): Payoff {
        if (spellId !in ids) return Payoff(null, null)
        val video = bySpell[spellId].orEmpty().filter { it.media.kind == OpenCasterMediaPack.Kind.SPELL_VIDEO }.singleOrNull()?.media
        val patronus = if (spellId == "expecto_patronum" && patronusSubject != null)
            patronuses.singleOrNull { normalize(it.subject) == normalize(patronusSubject) } else null
        return Payoff(video, patronus)
    }
    /** Caller supplies bounded randomness; no profile data is persisted by this index. */
    fun randomPatronus(index: Int): OpenCasterMediaPack.Media? = patronuses.getOrNull(index)
    private fun normalize(value: String) = value.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}

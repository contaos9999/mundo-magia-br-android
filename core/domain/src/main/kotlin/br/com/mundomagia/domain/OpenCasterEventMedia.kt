package br.com.mundomagia.domain

/** Presentation lookup only. Callers must supply events already accepted by their existing authority. */
object OpenCasterEventMedia {
    enum class Event { DUEL_INTRO, DUEL_ATTACK, DUEL_DEFEND, DUEL_REST, DUEL_VICTORY, MASTERY, MISHAP, WAKE, MOVEMENT, HOUSE }
    data class Cue(val serial: Int, val event: Event)
    fun select(catalog: OpenCasterMediaCatalog, event: Event, subject: String? = null, variant: Int = -1): OpenCasterMediaPack.Media? {
        fun exact(kind: OpenCasterMediaPack.Kind, stem: String) = catalog.items.map { it.media }
            .singleOrNull { it.kind == kind && it.subject == stem }
        return when (event) {
            Event.DUEL_INTRO -> exact(OpenCasterMediaPack.Kind.DUEL_INTRO, "tutorial_end_transition")
            Event.DUEL_ATTACK -> catalog.payoff("stupefy").video
            Event.DUEL_DEFEND -> catalog.payoff("protego").video
            Event.DUEL_REST -> catalog.payoff("episkey").video
            Event.DUEL_VICTORY, Event.MASTERY -> exact(OpenCasterMediaPack.Kind.CELEBRATION, "payoff_maxlevel")
            Event.MISHAP -> catalog.items.map { it.media }.filter { it.kind == OpenCasterMediaPack.Kind.MISHAP }
                .sortedBy { it.member }.getOrNull(variant)
            Event.WAKE -> exact(OpenCasterMediaPack.Kind.WAKE, "sfx_wandawake_long")
            Event.MOVEMENT -> exact(OpenCasterMediaPack.Kind.MOVEMENT, "sfx_wandmovement_generalloop")
            Event.HOUSE -> subject?.takeIf { it in setOf("gryffindor", "hufflepuff", "ravenclaw", "slytherin") }
                ?.let { exact(OpenCasterMediaPack.Kind.HOUSE, it) }
        }
    }
}

/** One cursor per duel, never a scoring engine or a transport credential. */
class OpenCasterDuelMediaCursor {
    private var lastTurn = -1
    private var terminal = false
    private var ended = false
    fun start(): OpenCasterEventMedia.Cue? {
        if (lastTurn != -1 || ended) return null
        lastTurn = 0
        return OpenCasterEventMedia.Cue(0, OpenCasterEventMedia.Event.DUEL_INTRO)
    }
    fun round(turn: Int, event: OpenCasterEventMedia.Event, finalRound: Boolean): OpenCasterEventMedia.Cue? {
        if (lastTurn < 0 || ended || terminal || turn !in 1..20 || turn != lastTurn + 1 || event !in ROUND_EVENTS) return null
        lastTurn = turn
        terminal = finalRound
        return OpenCasterEventMedia.Cue(turn, event)
    }
    /** Call only after the existing game finalization, not merely after the last wire frame. */
    fun finish(won: Boolean): OpenCasterEventMedia.Cue? {
        if (ended || !terminal) return null
        ended = true
        return if (won) OpenCasterEventMedia.Cue(21, OpenCasterEventMedia.Event.DUEL_VICTORY) else null
    }
    fun cancel() { ended = true }
    companion object {
        private val ROUND_EVENTS = setOf(OpenCasterEventMedia.Event.DUEL_ATTACK, OpenCasterEventMedia.Event.DUEL_DEFEND, OpenCasterEventMedia.Event.DUEL_REST)
    }
}

package br.com.mundomagia.domain

/** Why Android says the app ended without being asked to. */
enum class AppClosingReason(val words: String) {
    ERROR("um erro do aplicativo"),
    NATIVE_ERROR("um erro interno"),
    FROZEN("o aplicativo parou de responder"),
    MEMORY("faltou memória no celular"),
    START_FAILURE("o aplicativo não conseguiu abrir"),
}

/** One unwanted end. Only the kind of failure and where in the code it was: never its message, which may carry personal data. */
@ConsistentCopyVisibility
data class AppClosing private constructor(val reason: AppClosingReason, val at: Long, val error: String?, val place: List<String>) {
    companion object {
        const val MAX = 5
        const val MAX_PLACE = 6
        private val name = Regex("[A-Za-z0-9_.$]{1,120}")
        private val spot = Regex("[A-Za-z0-9_.$<>-]{1,140}:[0-9]{1,6}")
        fun create(reason: AppClosingReason, at: Long, error: String? = null, place: List<String> = emptyList()) =
            AppClosing(reason, at.coerceAtLeast(0), error?.takeIf(name::matches), place.filter(spot::matches).take(MAX_PLACE))
    }
}

/** The last error of the app, written by the app itself while it ends. One line each: time, error, places. */
data class CrashNote(val at: Long, val error: String, val place: List<String>) {
    fun encode() = (listOf(at.toString(), error) + place).joinToString("\n")
    companion object {
        fun of(failure: Throwable, at: Long, own: String): CrashNote {
            var cause = failure
            repeat(10) { cause = cause.cause ?: return@repeat }
            val frames = cause.stackTrace.ifEmpty { failure.stackTrace }
            // Where our own code was is what helps; without it, the first lines of the system.
            val chosen = frames.filter { it.className.startsWith(own) }.ifEmpty { frames.toList() }
            return CrashNote(at, cause.javaClass.name, chosen.take(AppClosing.MAX_PLACE)
                .map { it.className.removePrefix("$own.") + "." + it.methodName + ":" + it.lineNumber.coerceAtLeast(0) })
        }
        fun decode(text: String): CrashNote? {
            val lines = text.lines()
            val at = lines.firstOrNull()?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            val error = lines.getOrNull(1)?.takeIf { it.isNotBlank() } ?: return null
            return CrashNote(at, error, lines.drop(2).filter { it.isNotBlank() })
        }
    }
}

object AppClosings {
    private const val SAME_EVENT_MS = 30_000L
    /** Joins what Android recorded with what the app wrote about its own error. Newest first. */
    fun merge(system: List<Pair<AppClosingReason, Long>>, note: CrashNote?): List<AppClosing> {
        val matched = note?.let { n -> system.filter { it.first == AppClosingReason.ERROR && kotlin.math.abs(it.second - n.at) <= SAME_EVENT_MS }
            .minByOrNull { kotlin.math.abs(it.second - n.at) } }
        val rows = system.map { row ->
            if (row === matched) AppClosing.create(row.first, row.second, note.error, note.place) else AppClosing.create(row.first, row.second)
        }
        val own = if (note != null && matched == null) listOf(AppClosing.create(AppClosingReason.ERROR, note.at, note.error, note.place)) else emptyList()
        return (rows + own).sortedByDescending { it.at }.take(AppClosing.MAX)
    }
}

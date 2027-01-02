package br.com.mundomagia.domain

/** What a nearby Bluetooth device says it is. The name only sorts the list:
 * identity still comes from the services read after the connection. */
enum class NearbyKind { WAND, BOX, OTHER }

object NearbyDevices {
    const val UNNAMED = "Aparelho sem nome"

    /** The exact name the device announces, without control characters; null when it announces none. */
    fun name(announced: String?): String? =
        announced?.filterNot { it.isISOControl() }?.trim()?.take(80)?.ifBlank { null }

    fun kind(name: String?): NearbyKind = when {
        name == null -> NearbyKind.OTHER
        name.startsWith("MCW-", ignoreCase = true) -> NearbyKind.WAND
        name.startsWith("MCB-", ignoreCase = true) -> NearbyKind.BOX
        else -> NearbyKind.OTHER
    }

    /** Some devices only say their name in a later answer: a known name is never lost to a silent one. */
    fun better(current: String?, announced: String?): String? {
        val next = name(announced) ?: return current
        return if (current != null && current.length > next.length && current.startsWith(next)) current else next
    }

    /** From 0 (nothing) to 4 bars. */
    fun signalBars(rssi: Int?): Int = when {
        rssi == null || rssi !in -126..20 -> 0
        rssi >= -60 -> 4
        rssi >= -70 -> 3
        rssi >= -80 -> 2
        else -> 1
    }

    fun signalWords(rssi: Int?): String = when (signalBars(rssi)) {
        0 -> "Sinal ainda não medido"
        1 -> "Está longe. Chegue mais perto."
        2 -> "O sinal está fraco."
        3 -> "O sinal está bom."
        else -> "Está bem pertinho."
    }

    fun batteryWords(percent: Int?): String = when {
        percent == null || percent !in 0..100 -> "Bateria ainda não medida"
        percent <= 15 -> "Bateria no fim. Hora de carregar."
        percent <= 40 -> "Bateria pela metade ou menos."
        else -> "Bateria boa."
    }
}

/** One sentence that tells what a scene or a schedule does, built from the same data that will be saved. */
object HomeSentences {
    fun clock(minute: Int): String = "%02d:%02d".format(minute / 60, minute % 60)

    fun hours(window: SceneWindow): String = "das ${clock(window.startMinute)} às ${clock(window.endMinute)}"

    fun deviceName(resource: String): String {
        val body = resource.substringAfter('.').replace('_', ' ').trim()
        return when {
            body.isEmpty() -> "aparelho"
            // An identifier or a node number means nothing to a child.
            body.any(Char::isDigit) && (body.length > 20 || body.none(Char::isLetter)) -> "luz " + body.takeLast(4)
            else -> body
        }
    }

    private fun isTv(resource: String) = resource.startsWith("media_player.")
    private fun action(step: ResidentialStep): String {
        val name = deviceName(step.resource)
        val verb = if (isTv(step.resource)) if (step.on) "ligar" else "desligar" else if (step.on) "acender" else "apagar"
        return "$verb “$name”"
    }

    private fun joined(parts: List<String>) =
        if (parts.size < 2) parts.joinToString("") else parts.dropLast(1).joinToString(", ") + " e " + parts.last()

    fun scene(steps: List<ResidentialStep>, spell: String?, from: String, until: String): String {
        if (steps.isEmpty()) return "Esta cena ainda não faz nada."
        val start = if (spell == null) "Esta cena vai " else "Com o feitiço $spell, esta cena vai "
        return start + joined(steps.map(::action)) + ". Vale das $from às $until. Um adulto confirma antes."
    }

    private val dayNames = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")

    fun schedule(step: ResidentialStep, hour: String, days: Set<Int>): String {
        val chosen = days.filter { it in 1..7 }.sorted()
        val whenText = when {
            chosen.isEmpty() -> return "Escolha pelo menos um dia."
            chosen.size == 7 -> "todos os dias"
            else -> joined(chosen.map { dayNames[it - 1] })
        }
        return "Vou " + action(step) + " às $hour: $whenText. Dura até sete dias."
    }
}

/** Traffic light of one home device. It never says more than the reading said. */
enum class HomeHealth { GREEN, YELLOW, RED;
    companion object {
        /** [answered] is a trusted answer from the device; [active] is false when it says it is off or waiting. */
        fun of(answered: Boolean, active: Boolean): HomeHealth = if (!answered) RED else if (active) GREEN else YELLOW
    }
}

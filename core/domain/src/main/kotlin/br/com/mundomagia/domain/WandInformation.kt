package br.com.mundomagia.domain

/** Facts the wand or the box tells about itself. Reading them never lights, shakes or moves anything. */
enum class WandInfoStep(val title: String) {
    BATTERY("Bateria"),
    FIRMWARE("Firmware"),
    MODEL("Modelo"),
    PRODUCT("Código do produto"),
    SERIAL("Número de série"),
    BOX_ADDRESS("Caixa pareada"),
    BOX_STATE("Tampa e varinha"),
    BOX_CABLE("Cabo da caixa");

    /** Null for the battery, which has its own Bluetooth service. */
    fun request(): ByteArray? = when (this) {
        BATTERY -> null
        FIRMWARE -> CasterProtocol.firmware()
        MODEL -> byteArrayOf(0x0e, 0x04)
        PRODUCT -> byteArrayOf(0x0e, 0x02)
        SERIAL -> byteArrayOf(0x0e, 0x01)
        BOX_ADDRESS -> byteArrayOf(0x09)
        BOX_STATE -> byteArrayOf(0x10)
        BOX_CABLE -> byteArrayOf(0x13)
    }

    companion object {
        fun forKind(kind: CasterKind): List<WandInfoStep> = when (kind) {
            CasterKind.WAND -> listOf(BATTERY, FIRMWARE, MODEL, PRODUCT, SERIAL, BOX_ADDRESS)
            CasterKind.BOX -> listOf(BATTERY, FIRMWARE, BOX_STATE, BOX_CABLE)
        }

        fun answeredBy(report: CasterReport): WandInfoStep? = when (report) {
            is CasterReport.Firmware -> FIRMWARE
            is CasterReport.Product -> report.step
            is CasterReport.BoxAddress -> BOX_ADDRESS
            is CasterReport.BoxStatus -> if (report.usbConnected != null) BOX_CABLE else BOX_STATE
            else -> null
        }
    }
}

/** Asks one fact at a time. A silent answer is asked twice and then left as not informed: it never ends the connection. */
class WandInfoPlan(kind: CasterKind) {
    private val waiting = ArrayDeque(WandInfoStep.forKind(kind))
    private var current: WandInfoStep? = null
    private var askedAt = 0L
    private var attempts = 0
    private var batteryAt: Long? = null

    /** The fact to ask now, or null when an answer is still expected or nothing is due. */
    fun due(now: Long): WandInfoStep? {
        current?.let { step ->
            if (now - askedAt < ANSWER_MS) return null
            if (attempts < 2) return ask(step, attempts + 1, now)
            current = null
        }
        waiting.removeFirstOrNull()?.let { return ask(it, 1, now) }
        val measured = batteryAt ?: return null
        return if (now - measured >= BATTERY_MS) ask(WandInfoStep.BATTERY, 1, now) else null
    }

    fun answered(step: WandInfoStep, now: Long) {
        if (step == WandInfoStep.BATTERY) batteryAt = now
        if (current == step) current = null
    }

    /** This device has no such fact; do not wait for it. */
    fun absent(step: WandInfoStep) { if (current == step) current = null }

    private fun ask(step: WandInfoStep, attempt: Int, now: Long): WandInfoStep {
        current = step; attempts = attempt; askedAt = now
        // A battery that failed once is still asked again a minute later.
        if (step == WandInfoStep.BATTERY) batteryAt = now
        return step
    }

    companion object {
        const val ANSWER_MS = 2_000L
        const val BATTERY_MS = 60_000L
    }
}

object WandModel {
    private val names = mapOf("DF" to "Defiant", "LY" to "Loyal", "HR" to "Heroic", "HN" to "Honourable", "AV" to "Adventurous", "WS" to "Wise")
    /** The two letters before the last one of the device code name the model. An unknown code is never guessed. */
    fun name(code: String?): String? = code?.takeIf { it.length >= 3 }?.dropLast(1)?.takeLast(2)?.let(names::get)
}

/** Identifiers stay partly hidden until the person asks to see them. */
fun maskedIdentifier(value: String): String = if (value.length <= 4) "••••" else "•••• " + value.takeLast(4)

/** Five automatic attempts, each after a longer wait. A connection that held well starts the count again. */
class WandReconnect {
    private var used = 0
    private var connectedAt: Long? = null

    fun connected(now: Long) { connectedAt = now }

    fun lost(now: Long): Long? {
        connectedAt?.let { if (now - it >= STABLE_MS) used = 0 }
        connectedAt = null
        return WAITS.getOrNull(used)?.also { used++ }
    }

    val attempt get() = used

    fun reset() { used = 0; connectedAt = null }

    companion object {
        val WAITS = listOf(1_000L, 2_000L, 4_000L, 8_000L, 15_000L)
        const val STABLE_MS = 30_000L
    }
}

enum class WandEventCause(val title: String) {
    CONNECTED("Conectou"),
    TURNED_OFF("A varinha encerrou a conexão ou desligou"),
    OUT_OF_REACH("A varinha parou de responder"),
    WEAK_SIGNAL("O sinal estava fraco e a conexão caiu"),
    CONNECT_FAILED("Não deu para conectar"),
    NOT_READY("O aparelho não respondeu ao começar"),
    STUCK("O envio travou; a conexão foi refeita"),
    TOO_MANY_MESSAGES("Chegaram avisos demais de uma vez"),
    BLUETOOTH_OFF("O Bluetooth desligou ou perdeu a permissão"),
    BACKGROUND("O aplicativo ficou fechado por mais de dois minutos"),
    CLOSED("O aplicativo foi fechado"),
    USER("Você desconectou"),
    EMERGENCY("Parada de emergência");

    companion object {
        /** Android's status for a closed link: 8 is silence for too long, 19 is the other side closing. */
        fun ofLoss(status: Int, rssi: Int?): WandEventCause = when {
            status == 19 -> TURNED_OFF
            rssi != null && rssi <= -85 -> WEAK_SIGNAL
            status == 8 -> OUT_OF_REACH
            status == 0 -> TURNED_OFF
            else -> CONNECT_FAILED.takeIf { status == 133 || status == 62 || status == 147 } ?: OUT_OF_REACH
        }
    }
}

/** One line of the history. It holds no name, address, serial number or profile. */
data class WandEvent(val at: Long, val cause: WandEventCause, val seconds: Int? = null, val rssi: Int? = null, val battery: Int? = null, val status: Int? = null) {
    fun encode() = listOf(at, cause.name, seconds ?: "", rssi ?: "", battery ?: "", status ?: "").joinToString("|")
    companion object {
        fun decode(line: String): WandEvent? = runCatching {
            val p = line.split("|"); require(p.size == 6)
            fun number(i: Int) = p[i].ifEmpty { null }?.toInt()
            WandEvent(p[0].toLong(), WandEventCause.valueOf(p[1]), number(2), number(3), number(4), number(5))
        }.getOrNull()
    }
}

class WandHistory(lines: List<String> = emptyList()) {
    private val rows = ArrayDeque(lines.mapNotNull(WandEvent::decode).takeLast(LIMIT))
    fun add(event: WandEvent) { if (rows.size == LIMIT) rows.removeFirst(); rows.addLast(event) }
    fun events(): List<WandEvent> = rows.toList()
    fun encode(): List<String> = rows.map(WandEvent::encode)
    companion object { const val LIMIT = 50 }
}

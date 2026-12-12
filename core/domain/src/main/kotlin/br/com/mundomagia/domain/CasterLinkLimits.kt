package br.com.mundomagia.domain

object CasterAtt {
    const val DEFAULT_MTU = 23
    const val DEFAULT_PAYLOAD = DEFAULT_MTU - 3
    const val IMU_BATCH_MTU = 4 + 19 * 12 + 3

    fun effectiveMtu(reportedMtu: Int, succeeded: Boolean): Int? =
        reportedMtu.takeIf { succeeded && it in DEFAULT_MTU..517 }

    fun payload(mtu: Int): Int =
        effectiveMtu(mtu, true)?.let { (it - 3).coerceAtMost(CasterProtocol.MAX_ATTRIBUTE_BYTES) }
            ?: DEFAULT_PAYLOAD
}

/** One instance per connected, authorized lab. Returning true conveys no grant. */
class CasterKeepalive {
    private var lastReplyAt: Long? = null

    fun shouldReply(report: CasterReport, receivedAt: Long, now: Long): Boolean {
        if (report != CasterReport.KeepaliveChallenge || receivedAt < 0 ||
            now < receivedAt || now - receivedAt > 500
        ) return false
        val previous = lastReplyAt
        if (previous != null && (now < previous || now - previous < 750)) return false
        lastReplyAt = now
        return true
    }

    fun reset() { lastReplyAt = null }
}

enum class CasterNotificationAdmission { ACCEPT, OVERFLOW, CLOSED }

/** Per callback generation. Overflow is terminal; a truncated stream cannot classify. */
class CasterNotificationBudget(private val capacity: Int = 64) {
    private var pending = 0
    private var closed = false

    init { require(capacity in 1..256) }

    @Synchronized
    fun enter(): CasterNotificationAdmission {
        if (closed) return CasterNotificationAdmission.CLOSED
        if (pending == capacity) {
            closed = true
            return CasterNotificationAdmission.OVERFLOW
        }
        pending++
        return CasterNotificationAdmission.ACCEPT
    }

    @Synchronized
    fun leave() {
        check(pending > 0)
        pending--
    }
}

enum class ImuSilence { WAIT, RECOVER, CLOSE }

/** Monotonic receipt times, separate from sensor time. One recovery per explicit stream. */
class ImuStreamWatchdog {
    private var lastPacketAt: Long? = null
    private var retried = false

    fun start(now: Long, recovery: Boolean = false) {
        require(now >= 0)
        if (!recovery) retried = false
        lastPacketAt = now
    }

    fun packet(receivedAt: Long) {
        val previous = lastPacketAt ?: return
        if (receivedAt >= previous) lastPacketAt = receivedAt
    }

    fun stop() { lastPacketAt = null }

    fun poll(now: Long): ImuSilence {
        val previous = lastPacketAt ?: return ImuSilence.WAIT
        if (now < previous) {
            stop()
            return ImuSilence.CLOSE
        }
        if (now - previous < 1500) return ImuSilence.WAIT
        stop()
        if (retried) return ImuSilence.CLOSE
        retried = true
        return ImuSilence.RECOVER
    }
}

data class ImuReceiptHeader(val elapsedMs: Long, val firstIndex: Int, val sampleCount: Int)

/** Keeps header facts even when the recognizer rejects the sequence. No samples or IDs. */
class ImuHeaderTrace {
    private val headers = ArrayList<ImuReceiptHeader>(128)
    private var startedAt = 0L
    var truncated: Boolean = false
        private set

    fun reset(streamStartedAt: Long = 0) {
        headers.clear()
        truncated = false
        startedAt = streamStartedAt
    }

    fun record(packet: CasterReport.Imu, receivedAt: Long) {
        if (receivedAt < startedAt || packet.firstIndex !in 0..65535 ||
            packet.samples.size !in 1..(CasterProtocol.MAX_ATTRIBUTE_BYTES - 4) / 12
        ) return
        if (headers.size == 128) {
            truncated = true
            return
        }
        val elapsedMs = receivedAt - startedAt
        if (elapsedMs < (headers.lastOrNull()?.elapsedMs ?: 0)) return
        headers.add(ImuReceiptHeader(elapsedMs, packet.firstIndex, packet.samples.size))
    }

    fun snapshot(): List<ImuReceiptHeader> = headers.toList()
}

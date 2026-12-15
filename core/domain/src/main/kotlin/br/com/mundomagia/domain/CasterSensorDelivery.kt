package br.com.mundomagia.domain

/** Observation-only contract. A report is never a gesture receipt, grant or physical capability.
 * The transport boundary fixes its own origin and checks its live connection before delivery. */
data class CasterSensorEvent internal constructor(
    val source: Source,
    val connection: Long,
    val receivedAtMs: Long,
    val report: CasterReport,
    val schemaVersion: Int = 1,
)

fun interface CasterSensorConsumer {
    fun receive(event: CasterSensorEvent)
}

/** Synchronous delivery, shared by the GATT and virtual boundaries. No writes or replay. */
object CasterSensorDelivery {
    fun deliver(
        driver: DriverDescriptor, bytes: ByteArray, limit: Int, source: Source,
        connection: Long, receivedAtMs: Long, consumer: CasterSensorConsumer,
        admit: (CasterReport) -> Boolean = { true },
    ): Boolean {
        if (receivedAtMs < 0 || bytes.size > limit || limit !in 1..CasterProtocol.MAX_ATTRIBUTE_BYTES) return false
        val report = driver.decode(bytes) ?: return false
        if (!admit(report)) return false
        consumer.receive(CasterSensorEvent(source, connection, receivedAtMs, report))
        return true
    }
}

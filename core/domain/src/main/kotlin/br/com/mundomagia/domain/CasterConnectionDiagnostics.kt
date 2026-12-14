package br.com.mundomagia.domain

enum class CasterLinkFailure(val title: String) {
    CONNECTION_REFUSED("Conexão recusada"),
    LINK_LOST("Conexão perdida"),
    GATT_ERROR("Falha GATT"),
    DISCOVERY_FAILED("Descoberta indisponível"),
    CONNECTION_TIMEOUT("Tempo de conexão excedido"),
    MTU_TIMEOUT("Tempo de negociação MTU excedido"),
    NOTIFICATION_OVERFLOW("Fila de notificações excedida"),
    BLUETOOTH_UNAVAILABLE("Bluetooth ou permissão indisponível"),
}

/** Volatile counters. No address, profile, payload or authorization enters the report. */
data class CasterConnectionDiagnostics(
    val reconnectAttempts: Int = 0,
    val failures: Map<CasterLinkFailure, Int> = emptyMap(),
) {
    fun reconnected() = copy(reconnectAttempts = (reconnectAttempts + 1).coerceAtMost(255))
    fun failed(reason: CasterLinkFailure) =
        copy(failures = failures + (reason to ((failures[reason] ?: 0) + 1).coerceAtMost(255)))
}

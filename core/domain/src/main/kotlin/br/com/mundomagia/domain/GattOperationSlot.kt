package br.com.mundomagia.domain

enum class GattOperation { NEGOTIATE_MTU, SUBSCRIBE, READ_BATTERY, WRITE_COMMAND }

/** Main-thread operation slot. Android callbacks identify a GATT link and kind,
 * not a unique write ID. After timeout the owner must close the link. */
class GattOperationSlot {
    class Ticket internal constructor(internal val link: Any, internal val kind: GattOperation)
    private var pending: Ticket? = null

    fun begin(link: Any, kind: GattOperation): Ticket? {
        if (pending != null) return null
        return Ticket(link, kind).also { pending = it }
    }

    fun complete(link: Any, kind: GattOperation): Boolean {
        val ticket = pending ?: return false
        if (ticket.link !== link || ticket.kind != kind) return false
        pending = null
        return true
    }

    fun expire(ticket: Ticket): Boolean {
        if (pending !== ticket) return false
        pending = null
        return true
    }

    fun clear() { pending = null }
}

package br.com.mundomagia.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import br.com.mundomagia.domain.*
import java.io.File
import java.util.UUID

/** A wand that only exists in the tests. It answers like the documented protocol and can fall, delay or refuse. */
internal class PretendWand : WandDialer {
    val main = Handler(Looper.getMainLooper())
    val calls = mutableListOf<Call>()
    val last get() = calls.last()
    /** Requests that receive no answer although the phone delivered them. */
    val silent = mutableSetOf<WandInfoStep>()
    var refuseWrites = false
    var refuseBattery = false
    var holdWrites = false
    var recognized = true
    var answersMtu = true
    var battery = 82

    override fun dial(device: android.bluetooth.BluetoothDevice?, caster: CasterLab, events: WandGattEvents): WandGatt =
        Call(events).also { call -> calls.add(call); main.post { events.connection(call, 0, true) } }

    inner class Call(private val events: WandGattEvents) : WandGatt, CasterGattLink {
        val writes = mutableListOf<ByteArray>()
        var closed = false
        private lateinit var lab: CasterLab
        override val driver = DriverRegistry.builtIn.candidates().single { it.kind == CasterKind.WAND }
        override val hasBattery = true
        override fun address() = "02:00:00:00:00:01"
        private fun later(action: () -> Unit) = main.post { if (!closed) action() }

        override fun discover(): Boolean { later { events.services(this, 0) }; return true }
        override fun requestMtu(): Boolean { if (answersMtu) later { events.mtu(this, 247, 0) }; return true }
        override fun readSignal() { later { events.signal(this, -52) } }
        override fun known() = recognized
        override fun inventory() = listOf("Serviço de teste")
        override fun attach(caster: CasterLab, mtu: Int?) { lab = caster; if (recognized) caster.attach(this, mtu) }
        override fun close() { closed = true }

        override fun subscribe(): Boolean { later { lab.onSubscribed(this, true) }; return true }
        override fun readBattery(): Boolean {
            later { lab.onBattery(this, byteArrayOf(battery.toByte()), !refuseBattery) }
            return true
        }
        override fun write(value: ByteArray): Boolean {
            if (refuseWrites) return false
            writes.add(value.copyOf())
            if (!holdWrites) later { lab.onWritten(this, true); answer(value)?.let { lab.onNotification(this, it) } }
            return true
        }
        private fun answer(request: ByteArray): ByteArray? {
            val step = WandInfoStep.forKind(CasterKind.WAND).firstOrNull { it.request()?.contentEquals(request) == true } ?: return null
            if (step in silent) return null
            return when (step) {
                WandInfoStep.FIRMWARE -> byteArrayOf(0, 2, 5, 1)
                WandInfoStep.MODEL -> byteArrayOf(0x0e, 4) + "WNDLYA".encodeToByteArray()
                WandInfoStep.PRODUCT -> byteArrayOf(0x0e, 2) + "MCW-01".encodeToByteArray()
                WandInfoStep.SERIAL -> byteArrayOf(0x0e, 1, 0x4e, 0x61, 0xbc.toByte(), 0)
                WandInfoStep.BOX_ADDRESS -> byteArrayOf(9, 6, 5, 4, 3, 2, 1)
                else -> null
            }
        }

        fun say(vararg packet: Int) = lab.onNotification(this, ByteArray(packet.size) { packet[it].toByte() })
        fun acknowledge() = lab.onWritten(this, true)
        fun fall(status: Int) = events.connection(this, status, false)
        fun wrote(vararg packet: Int) = writes.count { it.contentEquals(ByteArray(packet.size) { i -> packet[i].toByte() }) }
    }

    companion object {
        const val SERIAL = "12345678"
        const val BOX = "01:02:03:04:05:06"
        fun lab(authority: ProtectedSessionAuthority, wand: PretendWand, backgroundMs: Long = 120_000L, bluetoothOn: () -> Boolean = { true }): BleLab {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val file = "wand-test-" + UUID.randomUUID()
            return BleLab(context, authority, wand, WandLog(context, file), backgroundMs, bluetoothOn).also { File(context.noBackupFilesDir, file).deleteOnExit() }
        }
        fun choice() = BleLab.Peripheral(null, "MCW-TESTE", -50)
    }
}

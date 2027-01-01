package br.com.mundomagia.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import br.com.mundomagia.domain.*

/** One attempt to reach the wand or the box. Closing it is final; another attempt is another object. */
internal interface WandGatt {
    fun discover(): Boolean
    fun requestMtu(): Boolean
    fun readSignal()
    fun known(): Boolean
    fun inventory(): List<String>
    fun attach(caster: CasterLab, mtu: Int?)
    fun close()
}

/** What the attempt tells, always on the main thread. Status zero means that it went well. */
internal interface WandGattEvents {
    fun connection(from: WandGatt, status: Int, connected: Boolean)
    fun services(from: WandGatt, status: Int)
    fun mtu(from: WandGatt, value: Int, status: Int)
    fun signal(from: WandGatt, rssi: Int)
    fun tooManyMessages(from: WandGatt)
}

internal fun interface WandDialer { fun dial(device: BluetoothDevice?, caster: CasterLab, events: WandGattEvents): WandGatt? }

/**
 * One direct Bluetooth Low Energy connection. Both ways answer on the system's own thread, and the message
 * size stays a request of ours.
 */
@SuppressLint("MissingPermission")
internal fun BluetoothDevice.connectLowEnergy(context: Context, answers: BluetoothGattCallback): BluetoothGatt? =
    if (Build.VERSION.SDK_INT >= 37) {
        val settings = BluetoothGattConnectionSettings.Builder().setAutoConnectEnabled(false).setAutomaticMtuEnabled(false)
            .setTransport(BluetoothDevice.TRANSPORT_LE).build()
        connectGatt(settings, Runnable::run, answers)
    } else @Suppress("DEPRECATION") connectGatt(context, false, answers, BluetoothDevice.TRANSPORT_LE)

@SuppressLint("MissingPermission")
internal class AndroidWandDialer(private val context: Context) : WandDialer {
    override fun dial(device: BluetoothDevice?, caster: CasterLab, events: WandGattEvents): WandGatt? {
        val attempt = Attempt(caster, events)
        val gatt = device?.connectLowEnergy(context, attempt) ?: return null
        attempt.gatt = gatt
        return attempt
    }

    private class Attempt(private val caster: CasterLab, private val events: WandGattEvents) : BluetoothGattCallback(), WandGatt {
        private val main = Handler(Looper.getMainLooper())
        private val budget = CasterNotificationBudget()
        @Volatile private var closed = false
        lateinit var gatt: BluetoothGatt
        // Every event waits for the main thread, where the attempt is already complete.
        private fun tell(action: () -> Unit) = main.post { if (!closed) action() }

        override fun discover() = gatt.discoverServices()
        // Android 14+ may request 517; the callback is the only source of the effective MTU.
        override fun requestMtu() = gatt.requestMtu(CasterAtt.IMU_BATCH_MTU)
        override fun readSignal() { gatt.readRemoteRssi() }
        override fun known() = DriverRegistry.builtIn.resolve(gatt.services.map { it.uuid }.toSet()) != null
        override fun inventory() = gatt.services.flatMap { service ->
            listOf("Serviço ${service.uuid}") + service.characteristics.map { "  Característica ${it.uuid} | propriedades ${it.properties}" }
        }
        override fun attach(caster: CasterLab, mtu: Int?) = caster.attach(gatt, mtu)
        override fun close() {
            closed = true
            try { gatt.disconnect() } catch (_: SecurityException) {}
            try { gatt.close() } catch (_: SecurityException) {}
        }

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            val connected = status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED
            // On this thread: a command must not leave after the loss.
            if (status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) caster.onTransportLost(g)
            if (connected || status != BluetoothGatt.GATT_SUCCESS || newState == BluetoothProfile.STATE_DISCONNECTED) tell { events.connection(this, status, connected) }
        }
        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) { tell { events.services(this, status) } }
        override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) { tell { events.mtu(this, mtu, status) } }
        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) { if (status == BluetoothGatt.GATT_SUCCESS) tell { events.signal(this, rssi) } }
        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) { tell { caster.onDescriptor(g, d, status) } }
        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) { tell { caster.onWrite(g, c, status) } }
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) { val p = value.copyOf(); tell { caster.onRead(g, c, p, status) } }
        @Deprecated("Android before 13") @Suppress("DEPRECATION") override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) { val p = c.value?.copyOf() ?: byteArrayOf(); tell { caster.onRead(g, c, p, status) } }
        }
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = notification(g, c, value)
        @Deprecated("Android before 13") @Suppress("DEPRECATION") override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) notification(g, c, c.value ?: byteArrayOf())
        }

        private fun notification(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            val received = SystemClock.elapsedRealtime()
            when (budget.enter()) {
                CasterNotificationAdmission.CLOSED -> Unit
                CasterNotificationAdmission.OVERFLOW -> { caster.onTransportLost(g); tell { events.tooManyMessages(this) } }
                CasterNotificationAdmission.ACCEPT -> {
                    val packet = value.copyOf(value.size.coerceAtMost(CasterProtocol.MAX_ATTRIBUTE_BYTES + 1))
                    val posted = main.post { try { if (!closed) caster.onNotification(g, c, packet, received) } finally { budget.leave() } }
                    if (!posted) budget.leave()
                }
            }
        }
    }
}

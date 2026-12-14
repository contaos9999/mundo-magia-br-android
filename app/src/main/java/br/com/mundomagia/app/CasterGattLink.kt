package br.com.mundomagia.app

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothStatusCodes
import android.os.Build
import br.com.mundomagia.domain.CasterProtocol
import br.com.mundomagia.domain.DriverDescriptor

internal interface CasterGattLink {
    val driver: DriverDescriptor
    val hasBattery: Boolean
    fun address(): String
    fun subscribe(): Boolean
    fun readBattery(): Boolean
    fun write(value: ByteArray): Boolean
}

@SuppressLint("MissingPermission")
internal class AndroidCasterGattLink private constructor(
    val gatt: BluetoothGatt,
    override val driver: DriverDescriptor,
    val command: BluetoothGattCharacteristic,
    val notification: BluetoothGattCharacteristic,
    private val descriptor: BluetoothGattDescriptor,
    val battery: BluetoothGattCharacteristic?,
) : CasterGattLink {
    override val hasBattery: Boolean get() = battery != null
    override fun address(): String = gatt.device.address

    @Suppress("DEPRECATION")
    override fun subscribe(): Boolean {
        if (!gatt.setCharacteristicNotification(notification, true)) return false
        val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
        if (Build.VERSION.SDK_INT >= 33) return gatt.writeDescriptor(descriptor, enable) == BluetoothStatusCodes.SUCCESS
        descriptor.value = enable
        return gatt.writeDescriptor(descriptor)
    }

    override fun readBattery(): Boolean = battery?.let(gatt::readCharacteristic) == true

    @Suppress("DEPRECATION")
    override fun write(value: ByteArray): Boolean {
        val type = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        if (Build.VERSION.SDK_INT >= 33) return gatt.writeCharacteristic(command, value, type) == BluetoothStatusCodes.SUCCESS
        command.writeType = type
        command.value = value
        return gatt.writeCharacteristic(command)
    }

    companion object {
        fun resolve(gatt: BluetoothGatt, driver: DriverDescriptor): AndroidCasterGattLink? {
            val service = gatt.getService(driver.service) ?: return null
            val command = service.getCharacteristic(driver.command) ?: return null
            val notification = service.getCharacteristic(driver.notification) ?: return null
            val descriptor = notification.getDescriptor(CasterProtocol.cccd) ?: return null
            if (command.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE == 0 ||
                notification.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY == 0
            ) return null
            val battery = gatt.getService(CasterProtocol.batteryService)
                ?.getCharacteristic(CasterProtocol.batteryCharacteristic)
                ?.takeIf { it.properties and BluetoothGattCharacteristic.PROPERTY_READ != 0 }
            return AndroidCasterGattLink(gatt, driver, command, notification, descriptor, battery)
        }
    }
}

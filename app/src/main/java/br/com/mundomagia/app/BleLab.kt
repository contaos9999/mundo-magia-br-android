package br.com.mundomagia.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*

// Read-only GATT laboratory: no unverified vendor UUIDs, writes or firmware changes.
@SuppressLint("MissingPermission")
class BleLab(private val context: Context) {
    val caster = CasterLab { disconnect() }
    data class Peripheral(val label: String, val device: BluetoothDevice)
    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var timeout: Runnable? = null
    private var scanTimeout: Runnable? = null
    private val seen = mutableSetOf<String>()
    val devices = mutableStateListOf<Peripheral>()
    var state by mutableStateOf("Desconectado"); private set
    var inventory by mutableStateOf<List<String>>(emptyList()); private set
    private fun allowed() = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private val scanCallback = object: ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) { main.post {
            if(scanner == null || !allowed()) return@post
            if (seen.add(result.device.address)) {
                val label = result.scanRecord?.deviceName ?: "Dispositivo BLE ${devices.size+1}"
                devices.add(Peripheral(label.take(80),result.device))
            }
        } }
        override fun onScanFailed(errorCode: Int) { main.post { stopScan(); state="Busca falhou ($errorCode)" } }
    }
    fun scan() {
        disconnect(); devices.clear(); seen.clear(); inventory=emptyList()
        if (!allowed()) { state="Permissões Bluetooth necessárias"; return }
        try {
            scanner=adapter?.bluetoothLeScanner
            if(scanner==null){state="Bluetooth desligado ou indisponível";return}
            state="Buscando dispositivos por 12 segundos"; scanner?.startScan(scanCallback)
            scanTimeout=Runnable { if(scanner!=null){stopScan();state="Busca concluída: selecione a varinha"} }; main.postDelayed(scanTimeout!!,12000)
        } catch(_:SecurityException){scanner=null;state="Permissão revogada"} catch(_:IllegalStateException){scanner=null;state="Bluetooth indisponível"}
    }
    private fun stopScan(){ scanTimeout?.let(main::removeCallbacks);scanTimeout=null;val old=scanner; scanner=null; try{old?.stopScan(scanCallback)}catch(_:SecurityException){}catch(_:IllegalStateException){} }
    private fun cancelTimeout(){timeout?.let(main::removeCallbacks);timeout=null}
    private fun closeGatt(){caster.reset();cancelTimeout();val old=gatt;gatt=null;try{old?.disconnect()}catch(_:SecurityException){};try{old?.close()}catch(_:SecurityException){} }
    fun connect(peripheral: Peripheral){
        disconnect(); inventory=emptyList()
        if(!allowed()){state="Permissão revogada";return}
        state="Conectando ao dispositivo selecionado"
        try {
            val connection=peripheral.device.connectGatt(context,false,object:BluetoothGattCallback(){
                override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int){main.post{
                    if(gatt!==g)return@post
                    if(status!=BluetoothGatt.GATT_SUCCESS || newState==BluetoothProfile.STATE_DISCONNECTED){closeGatt();state="Conexão encerrada (status $status)";return@post}
                    if(newState==BluetoothProfile.STATE_CONNECTED){state="Descobrindo serviços GATT";try{if(!g.discoverServices()){closeGatt();state="Descoberta recusada"}}catch(_:SecurityException){closeGatt();state="Permissão revogada"}}
                }}
                override fun onDescriptorWrite(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int){main.post{caster.onDescriptor(g,d,status)}}
                override fun onCharacteristicWrite(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){main.post{caster.onWrite(g,c,status)}}
                override fun onCharacteristicRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray,status:Int){val p=value.copyOf();main.post{caster.onRead(g,c,p,status)}}
                @Suppress("DEPRECATION") override fun onCharacteristicRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){if(android.os.Build.VERSION.SDK_INT<33){val p=c.value?.copyOf()?:byteArrayOf();main.post{caster.onRead(g,c,p,status)}}}
                override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray){val p=value.copyOf();main.post{caster.onNotification(g,c,p)}}
                @Suppress("DEPRECATION") override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic){if(android.os.Build.VERSION.SDK_INT<33){val p=c.value?.copyOf()?:byteArrayOf();main.post{caster.onNotification(g,c,p)}}}
                override fun onServicesDiscovered(g:BluetoothGatt,status:Int){main.post{
                    if(gatt!==g)return@post
                    cancelTimeout()
                    if(status!=BluetoothGatt.GATT_SUCCESS){closeGatt();state="Falha na descoberta ($status)";return@post}
                    inventory=g.services.flatMap{s->listOf("Serviço ${s.uuid}")+s.characteristics.map{c->"  Característica ${c.uuid} | propriedades ${c.properties}"}}
                    state="GATT descoberto · compatibilidade física pendente";caster.attach(g)
                }}
            },BluetoothDevice.TRANSPORT_LE)
            gatt=connection
            if(connection==null){state="Não foi possível conectar";return}
            timeout=Runnable{closeGatt();state="Tempo de conexão/descoberta excedido"};main.postDelayed(timeout!!,15000)
        }catch(_:SecurityException){closeGatt();state="Permissão revogada"}
    }
    fun disconnect(){stopScan();closeGatt();inventory=emptyList();state="Desconectado"}
}

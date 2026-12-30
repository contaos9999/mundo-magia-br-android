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
import br.com.mundomagia.domain.*

// GATT discovery and explicitly authorized laboratory commands.
@SuppressLint("MissingPermission")
class BleLab(private val context: Context,private val authority:ProtectedSessionAuthority) {
    val caster = CasterLab(authority,{contextLive()&&allowed()&&bluetoothReady()}) { disconnect() }
    private var linkContext:SecurityContext?=null
    private fun contextLive()=authority.decisionForLocalContext(linkContext)==PolicyDecision.LOCAL_ONLY
    private val guard=object:Runnable{
        override fun run(){
            if(!contextLive()){disconnect();state="Contexto Bluetooth revogado";return}
            if(!allowed()||!bluetoothReady()){
                val observed = diagnostics.failed(CasterLinkFailure.BLUETOOTH_UNAVAILABLE)
                disconnect()
                diagnostics = observed
                state="Bluetooth indisponível"
                return
            }
            if(scanning||gatt!=null||retryTask!=null)main.postDelayed(this,100)
        }
    }
    private fun watch(){main.removeCallbacks(guard);main.postDelayed(guard,100)}
    /** The name may arrive after the first answer, so it and the signal are updated in place. */
    class Peripheral internal constructor(val device: BluetoothDevice, name: String?, rssi: Int?) {
        var name by mutableStateOf(name); internal set
        var rssi by mutableStateOf(rssi); internal set
        val kind get() = NearbyDevices.kind(name)
        val label get() = name ?: NearbyDevices.UNNAMED
    }
    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private fun bluetoothReady() = runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var discovering = false
    private var negotiatingMtu = false
    private val negotiation = GattOperationSlot()
    private var timeout: Runnable? = null
    private var scanTimeout: Runnable? = null
    private val seen = mutableSetOf<String>()
    val devices = mutableStateListOf<Peripheral>()
    var state by mutableStateOf("Desconectado"); private set
    var inventory by mutableStateOf<List<String>>(emptyList()); private set
    private fun allowed() = listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private var activeCallback: ScanCallback? = null
    private var retryTask: Runnable? = null
    private val scanGuard = br.com.mundomagia.domain.ScanGuard()
    var scanning by mutableStateOf(false); private set
    private var previous:Peripheral?=null
    var canReconnect by mutableStateOf(false); private set
    var connecting by mutableStateOf(false); private set
    fun reconnect(){val p=previous?:return;if(canReconnect && !connecting)connect(p,isRetry=true)}
    var diagnostics by mutableStateOf(CasterConnectionDiagnostics()); private set
    var lastScanError: Int? by mutableStateOf(null); private set
    var lastGattStatus: Int? by mutableStateOf(null); private set
    /** Strength of the open connection, only after it was measured. */
    var linkRssi: Int? by mutableStateOf(null); private set
    /** What the last connection told, kept only while the app is open: leaving a page always disconnects. */
    class LastSeen internal constructor(val kind: CasterKind, val name: String?, val battery: Int?, val rssi: Int?, val firmware: String,
        val diagnostics: CasterConnectionDiagnostics, val inventory: List<String>)
    var lastSeen: LastSeen? by mutableStateOf(null); private set
    /** The device chosen for the open connection. */
    val linked: Peripheral? get() = previous
    fun hasPermissions() = allowed()
    fun measureSignal() {
        if (connecting || caster.capturing || !contextLive() || !allowed()) return
        try { gatt?.readRemoteRssi() } catch (_: SecurityException) {}
    }
    internal fun acquisitionIdle()=!scanning&&!connecting&&!discovering&&!negotiatingMtu&&scanner==null&&activeCallback==null&&
        gatt==null&&retryTask==null&&scanTimeout==null&&timeout==null&&caster.acquisitionIdle()
    private fun failScan(callback: ScanCallback, errorCode: Int) {
        if(activeCallback !== callback||!contextLive()||!allowed()) return
        lastScanError=errorCode
        val retry = scanGuard.shouldRetry(errorCode)
        stopScan()
        if(retry && contextLive() && allowed() && adapter?.isEnabled == true) {
            scanning=true
            state="Android não registrou a busca (2). Nova tentativa única em 5 segundos."
            val task=Runnable { retryTask=null; scanning=false; beginScan() }
            retryTask=task; main.postDelayed(task,5000)
        } else {
            state=br.com.mundomagia.domain.ScanGuard.message(errorCode)
        }
    }
    fun scan() {
        if(scanning)return
        disconnect()
        scanAuthorized(authority.securityContext())
    }
    internal fun scanAuthorized(security:SecurityContext?) {
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){state="Contexto Bluetooth indisponível";return}
        if(scanning) return
        val now=android.os.SystemClock.elapsedRealtime()
        if(!scanGuard.begin(now)){state="Aguarde alguns segundos antes de buscar novamente.";return}
        disconnect(); devices.clear(); seen.clear(); inventory=emptyList();lastScanError=null;lastGattStatus=null
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){state="Contexto Bluetooth revogado";return}
        linkContext=security;beginScan();watch()
    }
    private fun beginScan() {
        if(!contextLive()){state="Contexto Bluetooth revogado";return}
        if(!allowed()){state="Um adulto precisa permitir Dispositivos próximos nas configurações do celular.";return}
        try {
            if(adapter?.isEnabled != true){state="O Bluetooth está desligado. Peça a um adulto para ligar.";return}
            val s=adapter?.bluetoothLeScanner
            if(s==null){state="Scanner BLE indisponível; desligue e reative o Bluetooth.";return}
            val callback=object: ScanCallback(){
                override fun onScanResult(callbackType:Int,result:ScanResult){main.post{
                    if(activeCallback!==this || !allowed() || !contextLive())return@post
                    try {
                        val announced=result.scanRecord?.deviceName?:result.device.name
                        if(seen.add(result.device.address))devices.add(Peripheral(result.device,NearbyDevices.name(announced),result.rssi))
                        else devices.firstOrNull{it.device.address==result.device.address}?.let{known->
                            known.name=NearbyDevices.better(known.name,announced)
                            known.rssi=result.rssi
                        }
                    } catch(_:SecurityException){stopScan();state="Permissão Bluetooth revogada"}
                }}
                override fun onScanFailed(errorCode:Int){main.post{failScan(this,errorCode)}}
            }
            scanner=s;activeCallback=callback;scanning=true
            state="Procurando aparelhos por perto..."
            val settings=ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_POWER).build()
            if(!contextLive()||!allowed()){stopScan();state="Contexto Bluetooth revogado";return}
            s.startScan(null,settings,callback)
            val task=Runnable{if(activeCallback===callback){stopScan();state=if(devices.isEmpty())"Não achei nenhum aparelho. Veja se a varinha está carregada e bem perto." else "Procura terminada."}}
            scanTimeout=task;main.postDelayed(task,12000)
        } catch(_:SecurityException){stopScan();state="Permissão Bluetooth revogada"}
          catch(_:IllegalStateException){stopScan();state="Bluetooth indisponível; desligue e reative."}
    }
    private fun stopScan(){
        retryTask?.let(main::removeCallbacks);retryTask=null
        scanTimeout?.let(main::removeCallbacks);scanTimeout=null
        val old=scanner; val callback=activeCallback
        scanner=null;activeCallback=null;scanning=false
        if(old!=null && callback!=null)try{old.stopScan(callback)}catch(_:SecurityException){}catch(_:IllegalStateException){}
    }
    private fun cancelTimeout(){timeout?.let(main::removeCallbacks);timeout=null}
    private fun closeGatt(){
        caster.kind?.let{lastSeen=LastSeen(it,previous?.name,caster.batteryPercent,linkRssi,caster.firmware,diagnostics,inventory)}
        connecting=false;linkRssi=null;discovering=false;negotiatingMtu=false;negotiation.clear();caster.reset();cancelTimeout();val old=gatt;gatt=null;try{old?.disconnect()}catch(_:SecurityException){};try{old?.close()}catch(_:SecurityException){} }

    private fun attachDiscovered(g: BluetoothGatt, mtu: Int?) {
        if (gatt !== g || !connecting) return
        if (!contextLive() || !allowed() || !bluetoothReady()) { disconnect(); return }
        cancelTimeout()
        discovering = false
        negotiatingMtu = false
        connecting = false
        inventory = g.services.flatMap { service ->
            listOf("Serviço ${service.uuid}") + service.characteristics.map {
                "  Característica ${it.uuid} | propriedades ${it.properties}"
            }
        }
        caster.attach(g, linkContext, mtu)
        state = "Conectado."
    }
    // The selected device belongs to the original scan/connection context.
    // Cleanup may revoke a Caster grant and advance the central generation.
    internal fun resetLinkForConnection(selectedContext:SecurityContext?):Boolean{
        val observed = diagnostics.takeIf { linkContext == selectedContext } ?: CasterConnectionDiagnostics()
        disconnect()
        if(authority.decisionForLocalContext(selectedContext)!=PolicyDecision.LOCAL_ONLY){
            state="Seleção Bluetooth expirada; busque novamente.";return false
        }
        diagnostics = observed
        linkContext=selectedContext
        return true
    }
    fun connect(peripheral: Peripheral) = connect(peripheral, isRetry = false)
    private fun connect(peripheral: Peripheral, isRetry: Boolean){
        if(connecting)return
        val selectedContext=linkContext
        if(!contextLive()||!allowed()||(peripheral !in devices&&peripheral!==previous)){state="Seleção Bluetooth expirada; busque novamente.";return}
        if(!resetLinkForConnection(selectedContext))return
        if(!contextLive()||!allowed()){disconnect();state="Permissão revogada";return}
        if(isRetry) diagnostics = diagnostics.reconnected()
        previous=peripheral;connecting=true;canReconnect=false
        state="Conectando..."
        try {
            val connection=peripheral.device.connectGatt(context,false,object:BluetoothGattCallback(){
                private val notificationBudget = CasterNotificationBudget()

                private fun postNotification(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                    val received = android.os.SystemClock.elapsedRealtime()
                    when (notificationBudget.enter()) {
                        CasterNotificationAdmission.CLOSED -> Unit
                        CasterNotificationAdmission.OVERFLOW -> {
                            caster.onTransportLost(g)
                            main.post {
                                if (gatt !== g) return@post
                                diagnostics = diagnostics.failed(CasterLinkFailure.NOTIFICATION_OVERFLOW)
                                closeGatt()
                                canReconnect = contextLive() && previous != null
                                if (!canReconnect) main.removeCallbacks(guard)
                                state = "Notificações acima do limite; conexão encerrada"
                            }
                        }
                        CasterNotificationAdmission.ACCEPT -> {
                            val packet = value.copyOf(value.size.coerceAtMost(CasterProtocol.MAX_ATTRIBUTE_BYTES + 1))
                            val posted = main.post {
                                try { if (gatt === g) caster.onNotification(g,c,packet,received) }
                                finally { notificationBudget.leave() }
                            }
                            if (!posted) notificationBudget.leave()
                        }
                    }
                }
                override fun onConnectionStateChange(g:BluetoothGatt,status:Int,newState:Int){
                    if(status!=BluetoothGatt.GATT_SUCCESS||newState==BluetoothProfile.STATE_DISCONNECTED)caster.onTransportLost(g)
                    main.post{
                    if(gatt!==g)return@post
                    lastGattStatus=status
                    if(status!=BluetoothGatt.GATT_SUCCESS || newState==BluetoothProfile.STATE_DISCONNECTED){
                        val reason = if (status == BluetoothGatt.GATT_SUCCESS) CasterLinkFailure.LINK_LOST else CasterLinkFailure.GATT_ERROR
                        diagnostics = diagnostics.failed(reason)
                        closeGatt()
                        canReconnect=contextLive()&&previous!=null
                        if(!canReconnect)main.removeCallbacks(guard)
                        state=if(canReconnect) "A conexão caiu. Toque em Conectar de novo." else "A conexão caiu. Procure de novo."
                        return@post
                    }
                    if(!contextLive()||!allowed()){disconnect();return@post}
                    if(newState==BluetoothProfile.STATE_CONNECTED&&connecting&&!discovering&&!negotiatingMtu){
                        discovering=true;state="Conhecendo o aparelho..."
                        try {
                            if(!g.discoverServices()){diagnostics=diagnostics.failed(CasterLinkFailure.DISCOVERY_FAILED);closeGatt();state="Descoberta recusada"}
                        } catch(_:SecurityException){diagnostics=diagnostics.failed(CasterLinkFailure.BLUETOOTH_UNAVAILABLE);closeGatt();state="Permissão revogada"}
                    }
                }}
                override fun onReadRemoteRssi(g:BluetoothGatt,rssi:Int,status:Int){main.post{if(gatt===g&&contextLive()&&status==BluetoothGatt.GATT_SUCCESS)linkRssi=rssi}}
                override fun onDescriptorWrite(g:BluetoothGatt,d:BluetoothGattDescriptor,status:Int){main.post{caster.onDescriptor(g,d,status)}}
                override fun onCharacteristicWrite(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){main.post{caster.onWrite(g,c,status)}}
                override fun onCharacteristicRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray,status:Int){val p=value.copyOf();main.post{caster.onRead(g,c,p,status)}}
                @Suppress("DEPRECATION") override fun onCharacteristicRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,status:Int){if(android.os.Build.VERSION.SDK_INT<33){val p=c.value?.copyOf()?:byteArrayOf();main.post{caster.onRead(g,c,p,status)}}}
                override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray) {
                    postNotification(g,c,value)
                }
                @Suppress("DEPRECATION")
                override fun onCharacteristicChanged(g:BluetoothGatt,c:BluetoothGattCharacteristic) {
                    if(android.os.Build.VERSION.SDK_INT<33)postNotification(g,c,c.value?:byteArrayOf())
                }
                override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                    main.post {
                        if (gatt !== g || !negotiation.complete(g, GattOperation.NEGOTIATE_MTU)) return@post
                        attachDiscovered(g, CasterAtt.effectiveMtu(mtu, status == BluetoothGatt.GATT_SUCCESS))
                    }
                }
                override fun onServicesDiscovered(g:BluetoothGatt,status:Int){main.post{
                    if(gatt!==g||!connecting||!discovering)return@post
                    if(!contextLive()||!allowed()){disconnect();return@post}
                    cancelTimeout();discovering=false
                    if(status!=BluetoothGatt.GATT_SUCCESS){diagnostics=diagnostics.failed(CasterLinkFailure.DISCOVERY_FAILED);closeGatt();canReconnect=contextLive()&&previous!=null;state="Falha na descoberta ($status)";return@post}
                    if (DriverRegistry.builtIn.resolve(g.services.map { it.uuid }.toSet()) == null) {
                        attachDiscovered(g, null); return@post
                    }
                    // Android 14+ may request 517; the callback is the only source of the effective MTU.
                    val ticket = negotiation.begin(g, GattOperation.NEGOTIATE_MTU) ?: run { disconnect(); return@post }
                    val accepted = try { g.requestMtu(CasterAtt.IMU_BATCH_MTU) }
                    catch (_: SecurityException) { disconnect(); return@post }
                    catch (_: IllegalStateException) { false }
                    if (!accepted) {
                        negotiation.expire(ticket)
                        attachDiscovered(g, null)
                        return@post
                    }
                    negotiatingMtu = true
                    state = "Quase pronto..."
                    val task = Runnable {
                        if (gatt === g && negotiation.expire(ticket)) {
                            diagnostics = diagnostics.failed(CasterLinkFailure.MTU_TIMEOUT)
                            closeGatt()
                            canReconnect = previous != null
                            state = "Negociação MTU excedeu o prazo; reconecte"
                        }
                    }
                    timeout = task
                    main.postDelayed(task, 4000)
                }}
            },BluetoothDevice.TRANSPORT_LE)
            gatt=connection;watch()
            if(connection==null){diagnostics=diagnostics.failed(CasterLinkFailure.CONNECTION_REFUSED);connecting=false;canReconnect=previous!=null;state="Não foi possível conectar";return}
            timeout=Runnable{if(gatt===connection&&connecting){diagnostics=diagnostics.failed(CasterLinkFailure.CONNECTION_TIMEOUT);closeGatt();canReconnect=contextLive()&&previous!=null;state="Demorou demais para conectar. Chegue mais perto e tente de novo."}};main.postDelayed(timeout!!,15000)
        }catch(_:SecurityException){diagnostics=diagnostics.failed(CasterLinkFailure.BLUETOOTH_UNAVAILABLE);closeGatt();state="Permissão revogada"}
    }
    fun requestDisconnect(){if(!caster.closeGracefully())disconnect()}
    fun disconnect(){main.removeCallbacks(guard);linkContext=null;stopScan();closeGatt();previous=null;canReconnect=false;devices.clear();seen.clear();inventory=emptyList();diagnostics=CasterConnectionDiagnostics();state="Desconectado"}
}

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
class BleLab internal constructor(private val context: Context,private val authority:ProtectedSessionAuthority,private val dialer:WandDialer,
    private val log:WandLog=WandLog(context),private val backgroundMs:Long=120_000L,private val bluetoothOn:(()->Boolean)?=null) {
    constructor(context: Context,authority:ProtectedSessionAuthority):this(context,authority,AndroidWandDialer(context))
    val caster = CasterLab(authority,{gatt!=null&&allowed()&&bluetoothReady()},::lineStuck) { disconnect() }
    /** Only the search and the choice of a device belong to a page and a profile. The open link does not:
     * it ends by the person, the emergency, two minutes in the background, Bluetooth off or a loss. */
    private var searchContext:SecurityContext?=null
    private fun contextLive()=authority.decisionForLocalContext(searchContext)==PolicyDecision.LOCAL_ONLY
    private val guard=object:Runnable{
        override fun run(){
            if(scanning&&!contextLive()){endSearch();state="Procura encerrada."}
            if((scanning||gatt!=null||reconnectTask!=null)&&(!allowed()||!bluetoothReady())){
                lost(WandEventCause.BLUETOOTH_OFF,CasterLinkFailure.BLUETOOTH_UNAVAILABLE)
                stopScan()
                state="O Bluetooth está desligado. Peça a um adulto para ligar."
                return
            }
            if(gatt!=null&&!inBackground&&now()-signalAt>=5000)measureSignal()
            if(scanning||gatt!=null||retryTask!=null||reconnectTask!=null)main.postDelayed(this,if(scanning)100 else 500)
        }
    }
    private fun now()=android.os.SystemClock.elapsedRealtime()
    private fun watch(){main.removeCallbacks(guard);main.postDelayed(guard,100)}
    val events get()=log.events
    /** How many times the link fell by itself since the application opened. */
    var drops by mutableIntStateOf(0); private set
    private val retries=WandReconnect()
    private var reconnectTask:Runnable?=null
    var reconnecting by mutableStateOf(false); private set
    private var signalAt=0L
    private var inBackground=false
    private var leaving=false
    private val backgroundEnd=Runnable{
        if(gatt!=null||reconnectTask!=null){
            val known=previous
            record(WandEventCause.BACKGROUND);stopReconnecting();closeGatt();previous=known
            canReconnect=known!=null;state="A varinha descansou enquanto o aplicativo estava fechado."
        }
    }
    /** Another application or a locked phone: the link waits two minutes. */
    fun onBackground(){inBackground=true;main.removeCallbacks(backgroundEnd);main.postDelayed(backgroundEnd,backgroundMs)}
    fun onForeground(){inBackground=false;main.removeCallbacks(backgroundEnd)}
    private fun record(cause:WandEventCause,status:Int?=null){
        val seconds=caster.connectedSince.takeIf{it>0}?.let{((now()-it)/1000).toInt()}
        log.add(WandEvent(System.currentTimeMillis(),cause,seconds,linkRssi,caster.batteryPercent,status))
    }
    private fun lineStuck(){
        if(leaving){disconnect();return}
        lost(caster.fault?:WandEventCause.STUCK,CasterLinkFailure.GATT_ERROR)
    }
    /** Every unwanted end comes here: it is written down and, when it makes sense, tried again without a new search. */
    private fun lost(cause:WandEventCause,failure:CasterLinkFailure,status:Int?=null){
        if(gatt==null&&reconnectTask==null)return
        val known=previous
        val wasLinked=caster.kind!=null
        diagnostics=diagnostics.failed(failure)
        record(cause,status)
        if(wasLinked)drops++
        stopReconnecting();closeGatt();previous=known
        if(leaving){disconnect();return}
        val wait=if(known!=null&&allowed()&&bluetoothReady())retries.lost(now()) else null
        if(wait==null){
            retries.reset();canReconnect=known!=null
            state=if(wasLinked)"A conexão caiu. Toque em Conectar de novo." else "Não deu para conectar. Chegue mais perto e tente de novo."
            return
        }
        reconnecting=true;state="Reconectando sozinho: tentativa ${retries.attempt} de ${WandReconnect.WAITS.size}..."
        val task=Runnable{reconnectTask=null;open(checkNotNull(known),true)}
        reconnectTask=task;main.postDelayed(task,wait);watch()
    }
    private fun stopReconnecting(){reconnectTask?.let(main::removeCallbacks);reconnectTask=null;reconnecting=false}
    /** The name may arrive after the first answer, so it and the signal are updated in place. */
    class Peripheral internal constructor(val device: BluetoothDevice?, name: String?, rssi: Int?) {
        var name by mutableStateOf(name); internal set
        var rssi by mutableStateOf(rssi); internal set
        val kind get() = NearbyDevices.kind(name)
        val label get() = name ?: NearbyDevices.UNNAMED
    }
    private val main = Handler(Looper.getMainLooper())
    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter
    private fun bluetoothReady() = bluetoothOn?.invoke() ?: runCatching { adapter?.isEnabled == true }.getOrDefault(false)
    private var scanner: BluetoothLeScanner? = null
    private var gatt: WandGatt? = null
    private var discovering = false
    private var negotiatingMtu = false
    private val negotiation = GattOperationSlot()
    private var timeout: Runnable? = null
    private var scanTimeout: Runnable? = null
    private val seen = mutableSetOf<String>()
    val devices = mutableStateListOf<Peripheral>()
    var state by mutableStateOf("Desconectado"); private set
    var inventory by mutableStateOf<List<String>>(emptyList()); private set
    private fun allowed() = bluetoothOn != null || listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT).all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    private var activeCallback: ScanCallback? = null
    private var retryTask: Runnable? = null
    private val scanGuard = br.com.mundomagia.domain.ScanGuard()
    var scanning by mutableStateOf(false); private set
    private var previous:Peripheral?=null
    var canReconnect by mutableStateOf(false); private set
    var connecting by mutableStateOf(false); private set
    fun reconnect(){val p=previous?:return;if(canReconnect && !connecting){retries.reset();open(p,true)}}
    var diagnostics by mutableStateOf(CasterConnectionDiagnostics()); private set
    var lastScanError: Int? by mutableStateOf(null); private set
    var lastGattStatus: Int? by mutableStateOf(null); private set
    /** Strength of the open connection, only after it was measured. */
    var linkRssi: Int? by mutableStateOf(null); private set
    /** What the last connection told, kept only while the app is open. */
    class LastSeen internal constructor(val kind: CasterKind, val name: String?, val battery: Int?, val rssi: Int?, val firmware: String,
        val diagnostics: CasterConnectionDiagnostics, val inventory: List<String>, val facts: Map<WandInfoStep, String>, val mtu: Int?)
    var lastSeen: LastSeen? by mutableStateOf(null); private set
    /** The device chosen for the open connection. */
    val linked: Peripheral? get() = previous
    fun hasPermissions() = allowed()
    fun permissionRefused(canAskAgain:Boolean){
        state=if(canAskAgain)"Sem essa permissão eu não acho a varinha. Toque de novo e escolha Permitir."
            else "Um adulto precisa permitir Dispositivos próximos nas configurações do celular."
    }
    fun measureSignal() {
        signalAt = now()
        if (connecting || caster.capturing || !allowed()) return
        try { gatt?.readSignal() } catch (_: SecurityException) {}
    }
    internal fun acquisitionIdle()=!scanning&&!connecting&&!discovering&&!negotiatingMtu&&scanner==null&&activeCallback==null&&
        gatt==null&&retryTask==null&&reconnectTask==null&&scanTimeout==null&&timeout==null&&caster.acquisitionIdle()
    private fun failScan(callback: ScanCallback, errorCode: Int) {
        if(activeCallback !== callback||!contextLive()||!allowed()) return
        lastScanError=errorCode
        val retry = scanGuard.shouldRetry(errorCode)
        stopScan()
        if(retry && contextLive() && allowed() && adapter?.isEnabled == true) {
            scanning=true
            state="O celular não começou a busca. Tento de novo em 5 segundos."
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
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){state="A busca não começou. Tente de novo.";return}
        if(scanning) return
        val now=android.os.SystemClock.elapsedRealtime()
        if(!scanGuard.begin(now)){state="Aguarde alguns segundos antes de buscar novamente.";return}
        disconnect(); devices.clear(); seen.clear(); inventory=emptyList();lastScanError=null;lastGattStatus=null
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){state="A busca parou. Toque em buscar de novo.";return}
        searchContext=security;beginScan();watch()
    }
    private fun beginScan() {
        if(!contextLive()){state="A busca parou. Toque em buscar de novo.";return}
        if(!allowed()){state="Um adulto precisa permitir Dispositivos próximos nas configurações do celular.";return}
        try {
            if(adapter?.isEnabled != true){state="O Bluetooth está desligado. Peça a um adulto para ligar.";return}
            val s=adapter?.bluetoothLeScanner
            if(s==null){state="O Bluetooth não respondeu. Desligue e ligue o Bluetooth do celular.";return}
            val callback=object: ScanCallback(){
                override fun onScanResult(callbackType:Int,result:ScanResult){main.post{
                    if(activeCallback!==this || !allowed() || !contextLive())return@post
                    try {
                        val announced=result.scanRecord?.deviceName?:result.device.name
                        if(seen.add(result.device.address))devices.add(Peripheral(result.device,NearbyDevices.name(announced),result.rssi))
                        else devices.firstOrNull{it.device?.address==result.device.address}?.let{known->
                            known.name=NearbyDevices.better(known.name,announced)
                            known.rssi=result.rssi
                        }
                    } catch(_:SecurityException){stopScan();state="A permissão de Dispositivos próximos foi desligada. Um adulto pode ligar nas configurações do celular."}
                }}
                override fun onScanFailed(errorCode:Int){main.post{failScan(this,errorCode)}}
            }
            scanner=s;activeCallback=callback;scanning=true
            state="Procurando aparelhos por perto..."
            val settings=ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
            if(!contextLive()||!allowed()){stopScan();state="A busca parou. Toque em buscar de novo.";return}
            s.startScan(null,settings,callback)
            val task=Runnable{if(activeCallback===callback){stopScan();state=if(devices.isEmpty())"Não achei nenhum aparelho. Veja se a varinha está carregada e bem perto." else "Procura terminada."}}
            scanTimeout=task;main.postDelayed(task,12000)
        } catch(_:SecurityException){stopScan();state="A permissão de Dispositivos próximos foi desligada. Um adulto pode ligar nas configurações do celular."}
          catch(_:IllegalStateException){stopScan();state="O Bluetooth não respondeu. Desligue e ligue o Bluetooth do celular."}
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
        caster.kind?.let{lastSeen=LastSeen(it,previous?.name,caster.batteryPercent,linkRssi,caster.firmware,diagnostics,inventory,caster.facts,caster.negotiatedMtu)}
        connecting=false;linkRssi=null;discovering=false;negotiatingMtu=false;negotiation.clear();caster.reset();cancelTimeout();val old=gatt;gatt=null;old?.close() }

    private fun attachDiscovered(g: WandGatt, mtu: Int?) {
        if (gatt !== g || !connecting) return
        if (!allowed() || !bluetoothReady()) { lost(WandEventCause.BLUETOOTH_OFF,CasterLinkFailure.BLUETOOTH_UNAVAILABLE); return }
        cancelTimeout()
        discovering = false
        negotiatingMtu = false
        connecting = false
        inventory = g.inventory()
        g.attach(caster, mtu)
        if (caster.kind == null) {
            stopReconnecting();closeGatt();previous=null
            state = "Este aparelho não é a varinha nem a caixa. Escolha outro."
            return
        }
        stopReconnecting();retries.connected(now());canReconnect=false;signalAt=0
        devices.clear();seen.clear()
        record(WandEventCause.CONNECTED)
        state = "Conectado."
        caster.startInformation()
    }
    // The selected device belongs to the original scan/connection context.
    // Cleanup may revoke a Caster grant and advance the central generation.
    internal fun resetLinkForConnection(selectedContext:SecurityContext?):Boolean{
        val observed = diagnostics.takeIf { searchContext == selectedContext } ?: CasterConnectionDiagnostics()
        disconnect()
        if(authority.decisionForLocalContext(selectedContext)!=PolicyDecision.LOCAL_ONLY){
            state="Seleção Bluetooth expirada; busque novamente.";return false
        }
        diagnostics = observed
        searchContext=selectedContext
        return true
    }
    fun connect(peripheral: Peripheral){
        if(connecting||reconnecting)return
        val selectedContext=searchContext
        if(!contextLive()||!allowed()||peripheral !in devices){state="Seleção Bluetooth expirada; busque novamente.";return}
        if(!resetLinkForConnection(selectedContext))return
        retries.reset()
        open(peripheral,false)
    }
    internal fun open(peripheral: Peripheral, isRetry: Boolean){
        if(connecting||gatt!=null)return
        leaving=false
        if(!allowed()||!bluetoothReady()){stopReconnecting();previous=peripheral;canReconnect=true;state="O Bluetooth está desligado. Peça a um adulto para ligar.";return}
        if(isRetry) diagnostics = diagnostics.reconnected()
        previous=peripheral;connecting=true;canReconnect=false
        if(!isRetry||!reconnecting)state="Conectando..."
        try {
            val connection=dialer.dial(peripheral.device,caster,link)
            gatt=connection;watch()
            if(connection==null){diagnostics=diagnostics.failed(CasterLinkFailure.CONNECTION_REFUSED);record(WandEventCause.CONNECT_FAILED);stopReconnecting();connecting=false;canReconnect=true;state="Não foi possível conectar";return}
            timeout=Runnable{if(gatt===connection&&connecting)lost(WandEventCause.CONNECT_FAILED,CasterLinkFailure.CONNECTION_TIMEOUT)};main.postDelayed(timeout!!,15000)
        }catch(_:SecurityException){diagnostics=diagnostics.failed(CasterLinkFailure.BLUETOOTH_UNAVAILABLE);stopReconnecting();closeGatt();canReconnect=true;state="Um adulto precisa permitir Dispositivos próximos nas configurações do celular."}
    }
    private val link=object:WandGattEvents{
        override fun connection(from:WandGatt,status:Int,connected:Boolean){
            if(gatt!==from)return
            lastGattStatus=status
            if(!connected){
                val reason=if(status==BluetoothGatt.GATT_SUCCESS)CasterLinkFailure.LINK_LOST else CasterLinkFailure.GATT_ERROR
                lost(if(connecting)WandEventCause.CONNECT_FAILED else WandEventCause.ofLoss(status,linkRssi),reason,status)
            }else if(connecting&&!discovering&&!negotiatingMtu){
                discovering=true;if(!reconnecting)state="Conhecendo o aparelho..."
                try{if(!from.discover())lost(WandEventCause.NOT_READY,CasterLinkFailure.DISCOVERY_FAILED)}
                catch(_:SecurityException){lost(WandEventCause.BLUETOOTH_OFF,CasterLinkFailure.BLUETOOTH_UNAVAILABLE)}
            }
        }
        override fun signal(from:WandGatt,rssi:Int){if(gatt===from)linkRssi=rssi}
        override fun tooManyMessages(from:WandGatt){if(gatt===from)lost(WandEventCause.TOO_MANY_MESSAGES,CasterLinkFailure.NOTIFICATION_OVERFLOW)}
        override fun mtu(from:WandGatt,value:Int,status:Int){
            if(gatt!==from)return
            val effective=CasterAtt.effectiveMtu(value,status==BluetoothGatt.GATT_SUCCESS)
            if(negotiation.complete(from,GattOperation.NEGOTIATE_MTU))attachDiscovered(from,effective)
            else if(effective!=null)caster.updateMtu(effective)
        }
        override fun services(from:WandGatt,status:Int){
            if(gatt!==from||!connecting||!discovering)return
            cancelTimeout();discovering=false
            if(status!=BluetoothGatt.GATT_SUCCESS){lost(WandEventCause.NOT_READY,CasterLinkFailure.DISCOVERY_FAILED,status);return}
            if(!from.known()){attachDiscovered(from,null);return}
            val ticket=negotiation.begin(from,GattOperation.NEGOTIATE_MTU)?:run{lost(WandEventCause.NOT_READY,CasterLinkFailure.DISCOVERY_FAILED);return}
            val accepted=try{from.requestMtu()}
                catch(_:SecurityException){lost(WandEventCause.BLUETOOTH_OFF,CasterLinkFailure.BLUETOOTH_UNAVAILABLE);return}
                catch(_:IllegalStateException){false}
            if(!accepted){negotiation.expire(ticket);attachDiscovered(from,null);return}
            negotiatingMtu=true
            if(!reconnecting)state="Quase pronto..."
            val task=Runnable{
                if(gatt===from&&negotiation.expire(ticket)){
                    // Small messages work too: a late answer is still used when it comes.
                    diagnostics=diagnostics.failed(CasterLinkFailure.MTU_TIMEOUT)
                    attachDiscovered(from,null)
                }
            }
            timeout=task;main.postDelayed(task,4000)
        }
    }
    /** Leaves the wand still and dark when the line is free; otherwise ends at once. Never reconnects by itself. */
    fun requestDisconnect(){leaving=true;if(!caster.closeGracefully())disconnect()}
    fun disconnect(cause:WandEventCause=WandEventCause.USER){
        if(caster.kind!=null||reconnectTask!=null)record(cause)
        main.removeCallbacks(guard);main.removeCallbacks(backgroundEnd);stopReconnecting();retries.reset()
        searchContext=null;stopScan();closeGatt();previous=null;canReconnect=false;leaving=false
        devices.clear();seen.clear();inventory=emptyList();diagnostics=CasterConnectionDiagnostics();state="Desconectado"
    }
    private fun endSearch(){stopScan();searchContext=null;devices.clear();seen.clear()}
    /** Another page or another profile: the search and the commands end, the wand stays connected. */
    fun endSession(){
        endSearch()
        if(gatt==null&&!reconnecting&&!canReconnect)state="Desconectado"
        caster.revoke()
    }
}

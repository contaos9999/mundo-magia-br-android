package br.com.mundomagia.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

/** Explicit lab session; no raw writes or replay. Main owns UI state; transport loss may revoke from GATT callback. */
@SuppressLint("MissingPermission")
class CasterLab(internal val authority:ProtectedSessionAuthority,private val transportLive:()->Boolean,private val abort: () -> Unit) {
    private val main=Handler(Looper.getMainLooper())
    private val security=LabSecurity()
    private var centralGrant:ProtectedSessionAuthority.Grant?=null
    private var centralTarget:String?=null
    private var centralWatch:AutoCloseable?=null
    private var connectionContext:SecurityContext?=null
    private var centralContext:SecurityContext?=null
    private class ObservedLink(val gatt:BluetoothGatt,val fence:PhysicalLinkFence)
    @Volatile private var observedLink:ObservedLink?=null
    private enum class ImuStream { STOPPED,STARTING,RUNNING,STOPPING }
    private var imuStream=ImuStream.STOPPED
    private var imuWrite:LabAction?=null
    internal var pendingSceneIntent by mutableStateOf<PhysicalGestureIntent?>(null); private set
    private var pendingBinding:WandBinding?=null
    private var pendingModelVersion:Int?=null
    private var sceneGrant:ProtectedSessionAuthority.Grant?=null
    fun authorizationContext()=authority.securityContext()
    internal fun gestureLinkActive(profile: String, connection: Long): Boolean =
        kind == CasterKind.WAND && connectionToken == connection && subscribed && authorized &&
            centralContext?.profileId == profile && centralActive() && security.active(now())

    internal fun gestureLinkContext(profile: String, connection: Long): SecurityContext? =
        centralContext.takeIf { gestureLinkActive(profile, connection) }

    internal fun discardSceneIntent(expected:PhysicalGestureIntent?=pendingSceneIntent){
        if(expected==null||pendingSceneIntent!==expected)return
        authority.discardPhysicalGesture(expected)
        pendingSceneIntent=null;pendingBinding=null;pendingModelVersion=null
    }

    internal fun cancelSceneHandoff(){
        discardSceneIntent()
        if(sceneGrant!=null)revoke()
    }

    internal fun openGestureSession(binding:WandBinding, model:PhysicalTemplateModel, spells:List<PersonalSpell>?):GestureSpellSession?{
        discardSceneIntent()
        val context=gestureLinkContext(binding.profileId,connectionToken)?:return null
        if(model.calibration==null)return null
        return if(spells==null)GestureSpellSession.physicalOfficial(authority,context,now(),.85,centralGrant,
            centralTarget?:return null,connectionToken,binding.modelScope,model.version,model)
        else GestureSpellSession.physicalPersonal(authority,context,now(),.85,centralGrant,
            centralTarget?:return null,connectionToken,binding.modelScope,model.version,model,spells)
    }

    internal fun finishOfficialGesture(attempt:GestureSpellSession,binding:WandBinding,modelVersion:Int,
        onRecognized:(GestureAudioReceipt)->Unit={}):String?{
        discardSceneIntent()
        val context=gestureLinkContext(binding.profileId,connectionToken)?:return null
        if(busy||capturing||imuStream!=ImuStream.STOPPED||imuWrite!=null)return null
        val intent=attempt.finishPhysical(now())?:return null
        if(!intent.matchesLink(context,connectionToken,binding.modelScope,modelVersion)){
            authority.discardPhysicalGesture(intent);return null
        }
        if(intent.spellId in SceneSpellPolicy.supported||intent.personalSpell!=null){
            pendingBinding=binding;pendingModelVersion=modelVersion;pendingSceneIntent=intent
        }else authority.discardPhysicalGesture(intent)
        // Sound is local feedback; neither its absence nor its failure changes intent authorization.
        intent.audioReceipt?.let{receipt->runCatching{onRecognized(receipt)}}
        return intent.spellId
    }

    internal fun authorizeScene(intent:PhysicalGestureIntent,binding:WandBinding,scene:ResidentialScene,
        certificate:String,verified:Boolean,currentPersonal:List<PersonalSpell>?=null):ProtectedSessionAuthority.Grant?{
        val version=pendingModelVersion?:return null
        if(pendingSceneIntent!==intent||pendingBinding!=binding||busy||capturing||imuStream!=ImuStream.STOPPED||imuWrite!=null||
            !gestureLinkActive(binding.profileId,connectionToken)){discardSceneIntent(intent);return null}
        val next=authority.handoffPhysicalScene(intent,scene,certificate,connectionToken,binding.modelScope,version,verified,true,System.currentTimeMillis(),personalEnabled=intent.personalSpell!=null,currentPersonal=currentPersonal)
        discardSceneIntent(intent)
        if(next==null)return null
        // Authority already replaced the old grant. Keep the same BLE link only
        // as a revocation source; it cannot acquire or send further Caster commands.
        centralWatch?.close();centralWatch=null
        centralGrant=next;sceneGrant=next;centralTarget=residentialExecutionTarget(scene,false,certificate)
        authorized=false;security.revoke()
        expiry?.let(main::removeCallbacks);expiry=null
        if(observedLink?.fence?.live()!=true||!transportLive()||authority.decisionForContext(next,ProtectedScope.RESIDENTIAL_SCENE,checkNotNull(centralTarget),centralContext)!=PolicyDecision.ALLOW){revoke();return null}
        return next
    }

    internal fun revalidatePersonalCatalogue(rows:List<PersonalSpell>?){
        val current=sceneGrant?:return
        if(!authority.revalidatePersonalScene(current,true,rows)&&sceneGrant===current)revoke()
    }

    internal fun finishScene(grant:ProtectedSessionAuthority.Grant){
        if(sceneGrant===grant)revoke() else authority.revoke(grant)
    }

    /** Invoked on the GATT callback thread before posting disconnect to main.
     * The immutable origin grant lets the authority order loss against handoff.
     */
    internal fun onTransportLost(g:BluetoothGatt){
        val link=observedLink?.takeIf{it.gatt===g}?:return
        link.fence.lose()
    }

    private fun centralActive()=observedLink?.let{it.gatt===gatt&&it.fence.live()}==true&&transportLive()&&centralTarget?.let{authority.decisionForContext(centralGrant,ProtectedScope.CASTER_LAB,it,centralContext)==PolicyDecision.ALLOW}==true
    private fun clearCentral(){
        discardSceneIntent()
        val grant=centralGrant;centralGrant=null;centralTarget=null;centralContext=null;sceneGrant=null
        centralWatch?.close();centralWatch=null;authority.revoke(grant)
    }
    private var expiry:Runnable?=null
    var connectionToken by mutableStateOf(0L); private set
    private fun now()=android.os.SystemClock.elapsedRealtime()
    private var gatt: BluetoothGatt?=null
    private var command: BluetoothGattCharacteristic?=null
    private var notify: BluetoothGattCharacteristic?=null
    private var battery: BluetoothGattCharacteristic?=null
    private var pending: Runnable?=null
    private val operationSlot = GattOperationSlot()
    private var driver: DriverDescriptor? = null
    private var capture:IndexedImuCapture?=null
    private var captureStart=0L
    private var captureDeadline:Runnable?=null
    private fun cancelCaptureDeadline(){captureDeadline?.let(main::removeCallbacks);captureDeadline=null}
    var capturedCount by mutableIntStateOf(0);private set
    var capturing by mutableStateOf(false);private set
    private var contacts=false
    fun beginExample():Boolean{
        discardSceneIntent()
        if(kind!=CasterKind.WAND||!authorized||!subscribed||busy||capturing||imuStream!=ImuStream.STOPPED||!(centralActive()&&security.active(now())))return false
        capture=IndexedImuCapture();captureStart=now();capturedCount=0;capturing=true;startImu()
        // A synchronous failure may reset the link; do not advertise a capture
        // when the start command was not accepted by the Android transport.
        if(!busy||!authorized||!subscribed||!capturing){capture=null;capturing=false;capturedCount=0;return false}
        val task=Runnable{if(capturing){if(busy)abort() else discardExample();status="Captura encerrada por tempo excedido"}}
        captureDeadline=task;main.postDelayed(task,10000);return true
    }
    fun finishExample(calibration: PhysicalImuCalibration): ImuFeature? =
        finishCapture { it.finish(calibration) }

    internal fun finishGesture(calibration: PhysicalImuCalibration): TimedImuFeature? =
        finishCapture { it.finishTimed(calibration) }

    fun finishCalibration(): PhysicalImuCalibration? = finishCapture(IndexedImuCapture::finishStationary)

    private fun <T> finishCapture(consume: (IndexedImuCapture) -> T?): T? {
        if(!capturing)return null
        cancelCaptureDeadline()
        val eligible=capturing&&authorized&&subscribed&&contacts&&!busy&&imuStream==ImuStream.RUNNING&&(centralActive()&&security.active(now()))&&now()-captureStart in 0..10000
        val f=if(eligible)capture?.let(consume) else null
        capture=null;capturing=false;capturedCount=0
        // A pending GATT write cannot be followed by a reliable stop command.
        // Tear down the lab session rather than leave an unowned IMU stream.
        if(busy||!authorized||!(centralActive()&&security.active(now()))){if(gatt!=null)abort()}else stopImu()
        return f
    }
    fun discardExample(){
        val wasCapturing=capturing
        cancelCaptureDeadline();capture=null;capturing=false;capturedCount=0
        if(!wasCapturing)return
        if(busy||!authorized||!subscribed||!(centralActive()&&security.active(now()))){
            if(gatt!=null)abort()
        }else stopImu()
    }
    var kind: CasterKind? by mutableStateOf(null); private set
    var status by mutableStateOf("Protocolo não identificado"); private set
    var subscribed by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var authorized by mutableStateOf(false); private set
    var batteryPercent: Int? by mutableStateOf(null); private set
    var firmware by mutableStateOf("Não consultado"); private set
    var touch by mutableStateOf("Sem amostra"); private set
    var spell by mutableStateOf("Sem evento"); private set
    var imu by mutableStateOf("Sem amostra"); private set
    var lid by mutableStateOf("Desconhecida"); private set
    var presence by mutableStateOf("Desconhecida"); private set
    var usb by mutableStateOf("Desconhecido"); private set
    internal fun acquisitionIdle()=!capturing&&capture==null&&captureDeadline==null&&imuStream==ImuStream.STOPPED&&imuWrite==null&&!busy&&gatt==null
    private fun clearPending() { pending?.let(main::removeCallbacks); pending=null; operationSlot.clear(); busy=false }
    fun reset() {
        clearCentral();connectionContext=null
        expiry?.let(main::removeCallbacks);expiry=null;connectionToken=security.bind(null);clearPending(); observedLink?.fence?.lose();observedLink=null;gatt=null;imuStream=ImuStream.STOPPED;imuWrite=null; command=null; notify=null; battery=null; kind=null; driver=null
        cancelCaptureDeadline();capture=null;capturing=false;capturedCount=0;contacts=false;subscribed=false; authorized=false; batteryPercent=null; firmware="Não consultado"
        touch="Sem amostra"; spell="Sem evento"; imu="Sem amostra"
        lid="Desconhecida"; presence="Desconhecida"; usb="Desconhecido"; status="Protocolo não identificado"
    }
    fun attach(g: BluetoothGatt,context:SecurityContext?) {
        reset()
        if(!transportLive()||authority.decisionForLocalContext(context)!=PolicyDecision.LOCAL_ONLY){status="Contexto Bluetooth indisponível";return}
        connectionContext=context
        val driver=DriverRegistry.builtIn.resolve(g.services.map{it.uuid}.toSet())
        if(driver==null){status="Serviço incompatível ou ambíguo; nenhum comando permitido";return}
        val k=driver.kind
        val s=g.getService(driver.service)?:return
        val c=s.getCharacteristic(driver.command);val n=s.getCharacteristic(driver.notification)
        if(c==null||n==null||(c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)==0||
            (n.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY)==0||n.getDescriptor(CasterProtocol.cccd)==null){
            status="Características incompatíveis; nenhum comando permitido";return
        }
        gatt=g;observedLink=ObservedLink(g,PhysicalLinkFence(authority)); this.driver=driver; kind=k; connectionToken=security.bind(k); command=c; notify=n
        battery=g.getService(CasterProtocol.batteryService)?.getCharacteristic(CasterProtocol.batteryCharacteristic)?.takeIf {
            (it.properties and BluetoothGattCharacteristic.PROPERTY_READ)!=0
        }
        status="Serviço identificado; confirme seu dispositivo e habilite notificações"
    }
    internal fun wandAddress():String?=if(kind==CasterKind.WAND)runCatching{gatt?.device?.address}.getOrNull()else null
    fun grant(token:Long,verified:Boolean,context:SecurityContext?):Boolean {
        val device=gatt?:return false
        val link=observedLink?.takeIf{it.gatt===device&&it.fence.live()}?:return false
        if(authorized||sceneGrant!=null||token!=connectionToken||!transportLive()||context!=connectionContext||authority.decisionForLocalContext(context)!=PolicyDecision.LOCAL_ONLY)return false
        val expectedGeneration=checkNotNull(context).generation
        val target=protectedActionTarget("caster",device.device.address,token.toString(),kind?.name.orEmpty())
        val grant=authority.issue(expectedGeneration,ProtectedScope.CASTER_LAB,target,verified,true)?:return false
        if(!link.fence.bind(grant)||!security.grant(token,verified,now())){authority.revoke(grant);return false}
        centralGrant=grant;centralTarget=target;centralContext=context
        centralWatch=authority.watchForContext(grant,ProtectedScope.CASTER_LAB,target,context){main.post{if(centralGrant===grant)revoke()}}
        if(centralWatch==null||!link.fence.live()){clearCentral();security.revoke();return false}
        authorized=true;expiry?.let(main::removeCallbacks)
        val task=Runnable{revoke()};expiry=task;main.postDelayed(task,300000)
        return true
    }
    fun revoke(){clearCentral();security.revoke();authorized=false;if(gatt!=null)abort()}
    private fun permitted(action:LabAction):Boolean {
        if(!(centralActive()&&security.active(now()))){if(authorized)revoke();return false}
        return driver?.supports(action)==true && security.allow(action,Source.REAL,now(),subscribed)
    }
    private fun start(type:GattOperation, message:String, operation:()->Boolean):Boolean {
        val link=gatt?:return false
        if(busy || !authorized || !centralActive()) return false
        val ticket=operationSlot.begin(link,type)?:return false
        busy=true; status=message
        val ok=try { centralTarget?.let{authority.dispatchForContext(centralGrant,ProtectedScope.CASTER_LAB,it,centralContext){transportLive()&&operation()}}==true } catch(_:SecurityException){false} catch(_:IllegalStateException){false}
        if(!ok){clearPending(); abort(); status="Operação recusada; reconecte";return false}
        pending=Runnable {if(operationSlot.expire(ticket)){clearPending();abort();status="Tempo excedido; reconecte sem repetir automaticamente"}}
        main.postDelayed(pending!!,5000)
        return true
    }
    private fun finish(ok:Boolean,message:String) { clearPending(); if(!ok){abort();status="Falha GATT; reconecte"} else status=message }
    fun subscribe() {
        val g=gatt?:return; val n=notify?:return;val d=n.getDescriptor(CasterProtocol.cccd)?:return
        if(subscribed || !permitted(LabAction.SUBSCRIBE))return
        start(GattOperation.SUBSCRIBE,"Habilitando notificações") {
            if(!g.setCharacteristicNotification(n,true)) false
            else if(Build.VERSION.SDK_INT>=33) g.writeDescriptor(d,BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)==BluetoothStatusCodes.SUCCESS
            else { @Suppress("DEPRECATION") d.value=BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; @Suppress("DEPRECATION") g.writeDescriptor(d) }
        }
    }
    fun onDescriptor(g:BluetoothGatt,d:BluetoothGattDescriptor,code:Int) {
        if(g!==gatt || !centralActive() || !busy || d.uuid!=CasterProtocol.cccd || d.characteristic!==notify||!operationSlot.complete(g,GattOperation.SUBSCRIBE))return
        subscribed=code==BluetoothGatt.GATT_SUCCESS
        finish(subscribed,"Notificações habilitadas; ainda sem homologação")
    }
    fun readBattery() {
        if(!permitted(LabAction.BATTERY))return
        val g=gatt?:return; val c=battery?:run{status="Serviço padrão de bateria não disponível";return}
        start(GattOperation.READ_BATTERY,"Consultando bateria"){g.readCharacteristic(c)}
    }
    fun onRead(g:BluetoothGatt,c:BluetoothGattCharacteristic,value:ByteArray,code:Int) {
        if(g!==gatt || !centralActive() || !busy || c!==battery||!operationSlot.complete(g,GattOperation.READ_BATTERY))return
        batteryPercent=if(code==BluetoothGatt.GATT_SUCCESS) CasterProtocol.battery(value) else null
        finish(code==BluetoothGatt.GATT_SUCCESS,"Bateria: "+(batteryPercent?.let{"$it%"}?:"formato não reconhecido"))
    }
    private fun send(action:LabAction,boxOpcode:Int?=null):Boolean {
        val g=gatt?:return false;val c=command?:return false
        val p=driver?.payload(action,boxOpcode)
        if(busy || !subscribed || p==null || !permitted(action))return false
        return start(GattOperation.WRITE_COMMAND,"Enviando comando de laboratório") {
            if(Build.VERSION.SDK_INT>=33) g.writeCharacteristic(c,p,BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE)==BluetoothStatusCodes.SUCCESS
            else { @Suppress("DEPRECATION") c.writeType=BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE; @Suppress("DEPRECATION") c.value=p; @Suppress("DEPRECATION") g.writeCharacteristic(c) }
        }
    }
    fun onWrite(g:BluetoothGatt,c:BluetoothGattCharacteristic,code:Int) {
        if(g!==gatt || !centralActive() || !busy || c!==command||!operationSlot.complete(g,GattOperation.WRITE_COMMAND))return
        val success=code==BluetoothGatt.GATT_SUCCESS
        if(success){
            when(imuWrite){
                LabAction.IMU_START->imuStream=ImuStream.RUNNING
                LabAction.IMU_STOP->imuStream=ImuStream.STOPPED
                else->Unit
            }
        }
        imuWrite=null
        finish(success,"Envio concluído no Android; efeito físico não confirmado")
    }
    fun firmwareQuery(){send(LabAction.FIRMWARE)}
    fun startImu(){
        discardSceneIntent()
        if(imuStream!=ImuStream.STOPPED)return
        if(send(LabAction.IMU_START)){imuStream=ImuStream.STARTING;imuWrite=LabAction.IMU_START}
    }
    fun stopImu(){
        if(imuStream!=ImuStream.RUNNING)return
        if(send(LabAction.IMU_STOP)){imuStream=ImuStream.STOPPING;imuWrite=LabAction.IMU_STOP}
    }
    fun boxQuery(op:Int){send(LabAction.BOX_STATUS,op)}
    fun ledProbe(){send(LabAction.LED_PROBE)}
    fun clearLed(){send(LabAction.LED_CLEAR)}
    fun vibrate(){send(LabAction.VIBRATION)}
    fun onNotification(g:BluetoothGatt,c:BluetoothGattCharacteristic,p:ByteArray,receivedAt:Long=now()) {
        if(g!==gatt || c!==notify || !subscribed || !authorized || !(centralActive()&&security.active(now())))return
        val codec=driver?:return
        when(val report=codec.decode(p)){
            is CasterReport.Firmware -> firmware=report.version
            is CasterReport.Touch -> {contacts=report.all;touch="Máscara "+report.mask+"; quatro contatos: "+(if(report.all)"sim" else "não");if(!contacts&&capturedCount>0)capture?.invalidate()}
            is CasterReport.NativeSpell -> spell=report.label+" (nativo, somente diagnóstico)"
            is CasterReport.Imu -> {imu="Índice "+report.firstIndex+"; "+report.samples.size+" amostra(s); "+report.samples.last();capture?.let{if(receivedAt<captureStart||imuStream!=ImuStream.RUNNING)return@let;if(receivedAt>now()||receivedAt-captureStart>10000){it.invalidate()}else if(contacts||capturedCount>0){it.append(report,contacts,receivedAt)};capturedCount=it.count()}}
            is CasterReport.BoxStatus -> {report.lidRemoved?.let{lid=if(it)"Aberta" else "Fechada"};report.wandPresent?.let{presence=if(it)"Presente" else "Ausente"};report.usbConnected?.let{usb=if(it)"Conectado" else "Desconectado"}}
            null -> if (p.firstOrNull()?.toInt() == 0x2c && capturing && receivedAt >= captureStart) {
                capture?.invalidate()
                capturedCount=0
            } else Unit
        }
    }
}

package br.com.mundomagia.app

import android.annotation.SuppressLint
import android.bluetooth.*
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

/** The link and what the device tells about itself need no session. Light, vibration, motion and spells run in a
 * session that opens by itself while a wand page is open. No raw writes or replay.
 * Main owns UI state; transport loss may revoke from GATT callback. */
@SuppressLint("MissingPermission")
class CasterLab(internal val authority:ProtectedSessionAuthority,private val transportLive:()->Boolean,
    private val abort: () -> Unit,private val closed: () -> Unit = abort) {
    private val main=Handler(Looper.getMainLooper())
    private val security=LabSecurity()
    private var centralGrant:ProtectedSessionAuthority.Grant?=null
    private var centralTarget:String?=null
    private var centralWatch:AutoCloseable?=null
    private var centralContext:SecurityContext?=null
    private class ObservedLink(val port:CasterGattLink,val fence:PhysicalLinkFence)
    @Volatile private var observedLink:ObservedLink?=null
    private enum class ImuStream { STOPPED,STARTING,RUNNING,STOPPING }
    private var imuStream by mutableStateOf(ImuStream.STOPPED)
    private var imuWrite:LabAction?=null
    private val keepalive = CasterKeepalive()
    private val watchdog = ImuStreamWatchdog()
    private val headerTrace = ImuHeaderTrace()
    private var probeInFlight: LabAction? = null
    private var activeMacro: CasterMacroSequence? = null
    private var effectWindowEndsAt = 0L
    private var closing = false
    private var stopDue = false
    private var clearDue = false
    private var keepaliveDue = false
    private var plan: WandInfoPlan? = null
    private var passive by mutableStateOf(false)
    private var stalls = 0
    /** Set before the link is given up, so the history can say why. */
    internal var fault: WandEventCause? = null; private set
    private fun fail(cause: WandEventCause = WandEventCause.STUCK) { fault = cause; abort() }
    private fun linkLive() = observedLink?.let { it.port === port && it.fence.live() } == true && transportLive()
    private val informationTick = object : Runnable {
        override fun run() {
            if (plan == null || port == null) return
            askInformation()
            main.postDelayed(this, 300)
        }
    }
    private var streamReadyAt = 0L
    private var resumeAfterStop = false
    private var stopAfterRecovery = false
    private var startingRecovery = false
    private var recoveryTask: Runnable? = null
    private val streamWatch = object : Runnable {
        override fun run() {
            if (imuStream != ImuStream.RUNNING || !authorized || !centralActive()) return
            val silence = if (busy) ImuSilence.WAIT else watchdog.poll(now())
            when (silence) {
                ImuSilence.WAIT -> main.postDelayed(this, 200)
                ImuSilence.CLOSE -> {
                    dropCapture(ImuRejection.TIMEOUT)
                    fail()
                    status = "IMU sem notificações após recuperação"
                }
                ImuSilence.RECOVER -> {
                    val wasCapturing = capturing
                    dropCapture(ImuRejection.TIMEOUT)
                    discardSceneIntent()
                    stopAfterRecovery = wasCapturing
                    resumeAfterStop = true
                    if (!requestStop()) {
                        endImu()
                        status = "IMU interrompida"
                    }
                }
            }
        }
    }

    private fun clearStreamTimers() {
        watchdog.stop()
        main.removeCallbacks(streamWatch)
        recoveryTask?.let(main::removeCallbacks)
        recoveryTask = null
        resumeAfterStop = false
        stopAfterRecovery = false
        startingRecovery = false
    }

    private fun scheduleRecovery() {
        val origin = connectionToken
        val task = Runnable {
            recoveryTask = null
            if (origin != connectionToken || !authorized || !centralActive()) return@Runnable
            if (!requestStart(recovery = true)) {
                status = "Reinício de IMU recusado"
            }
        }
        recoveryTask = task
        main.postDelayed(task, 250)
        status = "IMU interrompida; preparando uma tentativa de recuperação"
    }
    internal var pendingSceneIntent by mutableStateOf<PhysicalGestureIntent?>(null); private set
    private var pendingBinding:WandBinding?=null
    private var pendingModelVersion:Int?=null
    private var sceneGrant:ProtectedSessionAuthority.Grant?=null
    private var duelCapture=false
    internal fun gestureLinkActive(profile: String, connection: Long): Boolean =
        kind == CasterKind.WAND && connectionToken == connection && subscribed && authorized &&
            centralContext?.profileId == profile && centralActive() && security.active(now())

    internal fun gestureLinkContext(profile: String, connection: Long): SecurityContext? =
        centralContext.takeIf { gestureLinkActive(profile, connection) }

    internal fun modelWriteGate(profile: String, connection: Long): ((() -> Unit) -> Boolean)? {
        val context = gestureLinkContext(profile, connection) ?: return null
        val link = observedLink ?: return null
        val grant = centralGrant ?: return null
        val target = centralTarget ?: return null
        return { enqueue ->
            authority.dispatchForContext(grant, ProtectedScope.CASTER_LAB, target, context) {
                // Admission shares the authority monitor with physical loss and profile changes.
                if (link.fence.live() && transportLive()) {
                    enqueue()
                    true
                } else false
            }
        }
    }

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
        onRecognized:(GestureAudioReceipt)->Unit={}):String? =
        finishGestureIntent(attempt,binding,modelVersion,null,onRecognized)

    internal fun finishDuelGesture(attempt:GestureSpellSession,binding:WandBinding,modelVersion:Int,
        submit:(PhysicalGestureIntent)->Boolean,onRecognized:(GestureAudioReceipt)->Unit):Boolean =
        finishGestureIntent(attempt,binding,modelVersion,submit,onRecognized)!=null

    private fun finishGestureIntent(attempt:GestureSpellSession,binding:WandBinding,modelVersion:Int,
        duelSubmit:((PhysicalGestureIntent)->Boolean)?,onRecognized:(GestureAudioReceipt)->Unit):String?{
        discardSceneIntent()
        if(duelCapture!=(duelSubmit!=null))return null
        val context=gestureLinkContext(binding.profileId,connectionToken)?:return null
        if(busy||capturing||imuStream!=ImuStream.STOPPED||imuWrite!=null)return null
        val intent=attempt.finishPhysical(now())?:return null
        if(!intent.matchesLink(context,connectionToken,binding.modelScope,modelVersion)){
            authority.discardPhysicalGesture(intent);return null
        }
        if(duelSubmit!=null){
            val accepted=try { duelSubmit(intent) } finally { authority.discardPhysicalGesture(intent) }
            if(!accepted)return null
        }else if(intent.spellId in SceneSpellPolicy.supported||intent.personalSpell!=null){
            pendingBinding=binding;pendingModelVersion=modelVersion;pendingSceneIntent=intent
        }else authority.discardPhysicalGesture(intent)
        // Sound is local feedback; neither its absence nor its failure changes intent authorization.
        intent.audioReceipt?.let { receipt ->
            runCatching { onRecognized(receipt) }
            physicalFeedback(receipt.spellId)
        }
        return intent.spellId
    }

    internal fun authorizeScene(intent:PhysicalGestureIntent,binding:WandBinding,scene:ResidentialScene,
        certificate:String,currentPersonal:List<PersonalSpell>?=null):ProtectedSessionAuthority.Grant?{
        val version=pendingModelVersion?:return null
        if(pendingSceneIntent!==intent||pendingBinding!=binding||busy||capturing||imuStream!=ImuStream.STOPPED||imuWrite!=null||
            !gestureLinkActive(binding.profileId,connectionToken)){discardSceneIntent(intent);return null}
        val next=authority.handoffPhysicalScene(intent,scene,certificate,connectionToken,binding.modelScope,version,true,System.currentTimeMillis(),personalEnabled=intent.personalSpell!=null,currentPersonal=currentPersonal)
        discardSceneIntent(intent)
        if(next==null)return null
        // Authority already replaced the old grant. Keep the same BLE link only
        // as a revocation source; it cannot acquire or send further Caster commands.
        centralWatch?.close();centralWatch=null
        centralGrant=next;sceneGrant=next;centralTarget=residentialExecutionTarget(scene,false,certificate)
        authorized=false;security.revoke()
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
        val link=observedLink?.takeIf{(it.port as? AndroidCasterGattLink)?.gatt===g}?:return
        link.fence.lose()
    }

    private fun centralActive()=observedLink?.let{it.port===port&&it.fence.live()}==true&&transportLive()&&centralTarget?.let{authority.decisionForContext(centralGrant,ProtectedScope.CASTER_LAB,it,centralContext)==PolicyDecision.ALLOW}==true
    private fun clearCentral(){
        discardSceneIntent()
        val grant=centralGrant;centralGrant=null;centralTarget=null;centralContext=null;sceneGrant=null;duelCapture=false
        centralWatch?.close();centralWatch=null;authority.revoke(grant)
    }
    var connectionToken by mutableLongStateOf(0L); private set
    /** The lesson in progress and the wand it belongs to. It outlives the connection, so a lost signal does not start it over. */
    internal var keptLesson by mutableStateOf<Pair<String, WandLesson>?>(null)
    private fun now()=android.os.SystemClock.elapsedRealtime()
    private var port: CasterGattLink?=null
    private var pending: Runnable?=null
    private val operationSlot = GattOperationSlot()
    private var driver: DriverDescriptor? = null
    private var capture:IndexedImuCapture?=null
    private var captureStart=0L
    private var captureDeadline:Runnable?=null
    private fun cancelCaptureDeadline(){captureDeadline?.let(main::removeCallbacks);captureDeadline=null}
    var capturedCount by mutableIntStateOf(0);private set
    var capturing by mutableStateOf(false);private set
    var negotiatedMtu by mutableStateOf<Int?>(null); private set
    var lastCaptureMetrics by mutableStateOf<ImuCaptureMetrics?>(null); private set
    var lastStreamHeaders by mutableStateOf<List<ImuReceiptHeader>>(emptyList()); private set
    var lastStreamHeadersTruncated by mutableStateOf(false); private set
    var streamRecoveries by mutableIntStateOf(0); private set
    private var contacts=false
    /** Set by the page that started a movement with the hand on the wand. */
    internal var onRelease:(()->Unit)?=null
    /** The four points are being held now. */
    internal val held get()=contactMask?.let{it and 15==15}==true
    /** The light of a spell made in a game, only after an adult saw the light work on this wand. */
    internal fun castLight(spellId:String){if(authorized&&kind==CasterKind.WAND)whenFree{if(authorized&&!capturing)physicalFeedback(spellId)}}
    fun beginExample():Boolean{
        discardSceneIntent()
        if(kind!=CasterKind.WAND||!authorized||!subscribed||busy||capturing||recoveryTask!=null||
            imuStream!=ImuStream.STOPPED||!(centralActive()&&security.active(now())))return false
        capture=IndexedImuCapture();captureStart=now();capturedCount=0;capturing=true;startImu()
        // A synchronous failure may reset the link; do not advertise a capture
        // when the start command was not accepted by the Android transport.
        if(!busy||!authorized||!subscribed||!capturing||imuStream!=ImuStream.STARTING){capture=null;capturing=false;capturedCount=0;return false}
        val task=Runnable {
            if (capturing) {
                dropCapture(ImuRejection.TIMEOUT)
                endImu()
                status="Captura encerrada por tempo excedido"
            }
        }
        captureDeadline=task;main.postDelayed(task,IndexedImuCapture.MAX_DURATION_MS);return true
    }
    fun finishExample(calibration: PhysicalImuCalibration): ImuFeature? =
        finishCapture { it.finish(calibration) }

    internal fun finishGesture(calibration: PhysicalImuCalibration): TimedImuFeature? =
        finishCapture { it.finishTimed(calibration) }

    fun finishCalibration(): PhysicalImuCalibration? = finishCapture(IndexedImuCapture::finishStationary)

    private fun <T> finishCapture(consume: (IndexedImuCapture) -> T?): T? {
        if(!capturing)return null
        cancelCaptureDeadline()
        // An answer to the wand on its way does not spoil the movement.
        val eligible=authorized&&subscribed&&contacts&&(!busy||passive)&&imuStream==ImuStream.RUNNING&&
            (centralActive()&&security.active(now()))&&now()-captureStart in 0..IndexedImuCapture.MAX_DURATION_MS
        val f=if(eligible)capture?.let(consume) else null
        if (!eligible) capture?.invalidate()
        lastCaptureMetrics = capture?.metrics()
        capture=null;capturing=false;capturedCount=0
        // The keepalive reply may still be on its way: the stop waits for it instead of dropping the link.
        endImu()
        return f
    }
    private fun dropCapture(reason: ImuRejection) {
        capture?.let { it.invalidate(reason); lastCaptureMetrics = it.metrics() }
        cancelCaptureDeadline();capture=null;capturing=false;capturedCount=0
    }
    fun discardExample(){
        val wasCapturing=capturing
        dropCapture(ImuRejection.CANCELLED)
        if(!wasCapturing)return
        endImu()
    }
    var kind: CasterKind? by mutableStateOf(null); private set
    var status by mutableStateOf("Protocolo não identificado"); private set
    var subscribed by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var authorized by mutableStateOf(false); private set
    var batteryPercent: Int? by mutableStateOf(null); private set
    /** Model, product, serial number and paired box, exactly as the device answered. */
    var facts by mutableStateOf<Map<WandInfoStep, String>>(emptyMap()); private set
    var lastSpell: String? by mutableStateOf(null); private set
    var contactMask: Int? by mutableStateOf(null); private set
    var connectedSince by mutableLongStateOf(0L); private set
    internal val sceneRunning get() = sceneGrant != null
    var firmware by mutableStateOf("Não consultado"); private set
    var ledProbeAccepted by mutableStateOf(false); private set
    var motorProbeAccepted by mutableStateOf(false); private set
    var effectCapabilities by mutableStateOf(CasterEffectCapabilities()); private set
    var touch by mutableStateOf("Sem amostra"); private set
    var spell by mutableStateOf("Sem evento"); private set
    var imu by mutableStateOf("Sem amostra"); private set
    var lid by mutableStateOf("Desconhecida"); private set
    var presence by mutableStateOf("Desconhecida"); private set
    var usb by mutableStateOf("Desconhecido"); private set
    internal fun acquisitionIdle()=!capturing&&capture==null&&captureDeadline==null&&recoveryTask==null&&imuStream==ImuStream.STOPPED&&imuWrite==null&&!busy&&port==null
    /** A question of the child or of a page. The quiet readings of the connection never turn the buttons off. */
    internal val occupied get()=busy&&!passive
    /** The motion sensor is on, whether or not a movement is being captured. */
    val streaming get()=imuStream!=ImuStream.STOPPED
    private var waiting:Pair<Long,()->Unit>?=null
    /** Runs now or as soon as the reading on its way ends, and never later than three seconds after the touch. */
    internal fun whenFree(action:()->Unit){
        waiting=null
        if(!busy&&!stopDue&&imuStream!=ImuStream.STOPPING){action();return}
        if(busy&&!passive&&imuStream!=ImuStream.STOPPING)return
        waiting=now()+3_000L to action
    }
    private fun runWaiting():Boolean{
        val (until,action)=waiting?:return false
        if(imuStream==ImuStream.STOPPING||stopDue)return false
        waiting=null
        if(now()<=until)action()
        return busy
    }
    private fun clearPending() { pending?.let(main::removeCallbacks); pending=null; operationSlot.clear(); busy=false; passive=false }
    fun reset() {
        clearCentral()
        main.removeCallbacks(informationTick)
        waiting = null; plan = null; stopDue = false; clearDue = false; keepaliveDue = false; stalls = 0; fault = null
        facts = emptyMap(); lastSpell = null; contactMask = null; connectedSince = 0
        clearStreamTimers()
        keepalive.reset()
        headerTrace.reset()
        resetEffectCapabilities()
        activeMacro?.cancel()
        activeMacro = null
        effectWindowEndsAt = 0
        closing = false
        connectionToken=security.bind(null);clearPending(); observedLink?.fence?.lose();observedLink=null;port=null;imuStream=ImuStream.STOPPED;imuWrite=null; kind=null; driver=null
        cancelCaptureDeadline();capture=null;capturing=false;capturedCount=0;contacts=false;subscribed=false; authorized=false; batteryPercent=null; firmware="Não consultado"
        touch="Sem amostra"; spell="Sem evento"; imu="Sem amostra"
        lid="Desconhecida"; presence="Desconhecida"; usb="Desconhecido"; status="Protocolo não identificado"
        negotiatedMtu = null; lastCaptureMetrics = null; streamRecoveries = 0
        lastStreamHeaders = emptyList(); lastStreamHeadersTruncated = false
    }
    fun attach(g: BluetoothGatt, mtu: Int? = null) {
        if (!transportLive()) {
            reset()
            status = "Bluetooth indisponível"
            return
        }
        val descriptor = DriverRegistry.builtIn.resolve(g.services.map { it.uuid }.toSet())
        val link = descriptor?.let { AndroidCasterGattLink.resolve(g, it) }
        if (link == null) {
            reset()
            status = if (descriptor == null) "Serviço incompatível ou ambíguo; nenhum comando permitido"
                else "Características incompatíveis; nenhum comando permitido"
            return
        }
        attach(link, mtu)
    }

    internal fun attach(link: CasterGattLink, mtu: Int?) {
        reset()
        if (!transportLive()) {
            status = "Bluetooth indisponível"
            return
        }
        port = link
        connectedSince = now()
        observedLink = ObservedLink(link, PhysicalLinkFence(authority))
        driver = link.driver
        kind = link.driver.kind
        connectionToken = security.bind(link.driver.kind)
        negotiatedMtu = mtu?.let { CasterAtt.effectiveMtu(it, true) }
        status = "Serviço identificado"
    }

    /** A late answer about the size of the messages still counts. */
    internal fun updateMtu(mtu: Int) {
        if (port != null) negotiatedMtu = CasterAtt.effectiveMtu(mtu, true) ?: negotiatedMtu
    }

    /** Listens from the first moment, answers the wand and asks what it knows about itself. Nothing here is a command. */
    internal fun startInformation() {
        val device = kind ?: return
        if (plan != null) return
        plan = WandInfoPlan(device)
        subscribe()
        main.postDelayed(informationTick, 300)
    }

    internal fun askInformation() {
        if (busy || closing || !linkLive()) return
        if (!subscribed) { subscribe(); return }
        // A stop that was refused is asked again here.
        if (pump() || capturing || imuStream != ImuStream.STOPPED || recoveryTask != null) return
        val waiting = plan ?: return
        val step = waiting.due(now()) ?: return
        val link = port ?: return
        val request = step.request()
        if (request != null) writePayload(request, "Lendo: ${step.title}", quiet = true)
        else if (link.hasBattery) startPassive(GattOperation.READ_BATTERY, "Consultando bateria", link::readBattery)
        else waiting.absent(step)
    }

    /** What must happen once the line is free, whether or not a session is open. True when something was sent. */
    private fun pump(): Boolean {
        if (busy || closing || !linkLive() || !subscribed) return false
        if (stopDue) {
            if (imuStream == ImuStream.RUNNING) {
                stopDue = false
                val stop = driver?.payload(LabAction.IMU_STOP) ?: return false
                if (!writePayload(stop, "Parando a leitura", quiet = true)) { stopDue = true; return false }
                imuStream = ImuStream.STOPPING; imuWrite = LabAction.IMU_STOP
                return true
            }
            if (imuStream == ImuStream.STOPPED) stopDue = false
        }
        if (runWaiting()) return true
        if (clearDue) {
            clearDue = false
            if (effectWindowEndsAt > now()) {
                effectWindowEndsAt = 0
                return driver?.payload(LabAction.LED_CLEAR)?.let { writePayload(it, "Apagando a luz", quiet = true) } == true
            }
        }
        if (keepaliveDue) {
            keepaliveDue = false
            if (keepalive.shouldReply(CasterReport.KeepaliveChallenge, now(), now()))
                return CasterProtocol.keepalive(kind ?: return false)?.let { writePayload(it, "Confirmando conexão da varinha", quiet = true) } == true
        }
        return false
    }

    private fun endImu() {
        clearStreamTimers()
        if (imuStream == ImuStream.STOPPED || imuStream == ImuStream.STOPPING) return
        stopDue = true
        pump()
    }

    internal fun wandAddress(): String? =
        if (kind == CasterKind.WAND) runCatching { port?.address() }.getOrNull() else null
    /** Opens by itself while a wand page is visible. A house or duel authorization in use is never replaced. */
    internal fun openSession(duel:ProtectedSessionAuthority.Grant?=null)=grant(connectionToken,authority.securityContext(),duel)

    internal fun grant(token:Long,context:SecurityContext?,duel:ProtectedSessionAuthority.Grant?=null):Boolean {
        val device=port?:return false
        val link=observedLink?.takeIf{it.port===device&&it.fence.live()}?:return false
        if(authorized||closing||sceneGrant!=null||token!=connectionToken||!transportLive()||authority.decisionForLocalContext(context)!=PolicyDecision.LOCAL_ONLY)return false
        val expectedGeneration=checkNotNull(context).generation
        val target=protectedActionTarget("caster",device.address(),token.toString(),kind?.name.orEmpty())
        if(duel!=null&&kind!=CasterKind.WAND)return false
        val grant=if(duel==null)authority.issue(expectedGeneration,ProtectedScope.CASTER_LAB,target,explicit=true)
            else authority.issueDuelCaster(duel,target,context)
        if(grant==null)return false
        if(!link.fence.bind(grant)||!security.open(token,now())){authority.revoke(grant);return false}
        centralGrant=grant;centralTarget=target;centralContext=context;duelCapture=duel!=null
        centralWatch=authority.watchForContext(grant,ProtectedScope.CASTER_LAB,target,context){main.post{if(centralGrant===grant)revoke()}}
        if(centralWatch==null||!link.fence.live()){clearCentral();security.revoke();return false}
        authorized=true
        return true
    }
    /** Ends the commands and leaves the device as it was found. The connection and the information stay. */
    fun revoke(){
        waiting=null;clearCentral();security.revoke();authorized=false
        activeMacro?.cancel();activeMacro=null;probeInFlight=null
        if(capturing)dropCapture(ImuRejection.CANCELLED)
        clearDue=effectWindowEndsAt>now()
        endImu();pump()
    }
    private fun permitted(action:LabAction):Boolean {
        if(!(centralActive()&&security.active(now()))){if(authorized)revoke();return false}
        if(duelCapture&&action!=LabAction.SUBSCRIBE&&action!=LabAction.IMU_START&&action!=LabAction.IMU_STOP)return false
        return driver?.supports(action)==true && security.allow(action,Source.REAL,now(),subscribed)
    }
    private fun start(type:GattOperation, message:String, operation:()->Boolean):Boolean {
        val link=port?:return false
        if(busy || !authorized || !centralActive()) return false
        val ticket=operationSlot.begin(link,type)?:return false
        busy=true; passive=false; status=message
        val ok=try { centralTarget?.let{authority.dispatchForContext(centralGrant,ProtectedScope.CASTER_LAB,it,centralContext){transportLive()&&operation()}}==true } catch(_:SecurityException){false} catch(_:IllegalStateException){false}
        // The phone refused before anything left: the line is kept, and only a line that stays stuck is replaced.
        if(!ok){clearPending();stalled("O celular não enviou agora; toque de novo");return false}
        pending=Runnable {if(operationSlot.expire(ticket)){clearPending();fail();status="Tempo excedido; o comando não será repetido"}}
        main.postDelayed(pending!!,5000)
        return true
    }
    /** Reading, listening and answering. A refusal or silence is tolerated; only a line that stays stuck is replaced. */
    private fun startPassive(type:GattOperation, message:String, operation:()->Boolean):Boolean {
        val link=port?:return false
        if(busy||!linkLive())return false
        val ticket=operationSlot.begin(link,type)?:return false
        busy=true; passive=true; status=message
        val ok=try{operation()}catch(_:SecurityException){false}catch(_:IllegalStateException){false}
        if(!ok){clearPending();stalled("Leitura recusada; tento de novo");return false}
        pending=Runnable{if(operationSlot.expire(ticket)){clearPending();stopUnconfirmed();stalled("Leitura sem resposta; tento de novo")}}
        main.postDelayed(pending!!,5000)
        return true
    }
    /** The wand may still be sending motion: the stop is asked again. */
    private fun stopUnconfirmed(){
        if(imuWrite==LabAction.IMU_STOP){imuStream=ImuStream.RUNNING;stopDue=true}
        imuWrite=null
    }
    private fun stalled(message:String){
        status=message
        if(++stalls>=4){fail();status="A conexão travou"}
    }
    private fun finish(ok:Boolean,message:String) {
        val quiet=passive
        clearPending()
        if(ok){stalls=0;status=message}
        else if(quiet)stalled("Leitura não concluída; tento de novo")
        else {fail();status="Falha GATT"}
    }
    fun subscribe() {
        val link = port ?: return
        if (subscribed) return
        startPassive(GattOperation.SUBSCRIBE, "Habilitando notificações", link::subscribe)
    }

    fun onDescriptor(g: BluetoothGatt, d: BluetoothGattDescriptor, code: Int) {
        val link = platformLink(g)?.takeIf { it.notification === d.characteristic && d.uuid == CasterProtocol.cccd } ?: return
        onSubscribed(link, code == BluetoothGatt.GATT_SUCCESS)
    }

    internal fun onSubscribed(link: CasterGattLink, success: Boolean) {
        if (!complete(link, GattOperation.SUBSCRIBE)) return
        subscribed = success
        finish(success, "Notificações habilitadas")
    }

    fun readBattery() {
        val link = port ?: return
        if (!link.hasBattery) { status = "Serviço padrão de bateria não disponível"; return }
        startPassive(GattOperation.READ_BATTERY, "Consultando bateria", link::readBattery)
    }

    fun onRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, code: Int) {
        val link = platformLink(g)?.takeIf { it.battery === c } ?: return
        onBattery(link, value, code == BluetoothGatt.GATT_SUCCESS)
    }

    internal fun onBattery(link: CasterGattLink, value: ByteArray, success: Boolean) {
        if (!complete(link, GattOperation.READ_BATTERY)) return
        // One failed reading does not erase the last good one.
        if (success) {
            batteryPercent = CasterProtocol.battery(value)
            plan?.answered(WandInfoStep.BATTERY, now())
        }
        finish(success, "Bateria: " + (batteryPercent?.let { "$it%" } ?: "formato não reconhecido"))
        if (success) pump()
    }

    private fun platformLink(gatt: BluetoothGatt): AndroidCasterGattLink? =
        (port as? AndroidCasterGattLink)?.takeIf { it.gatt === gatt }

    private fun complete(link: CasterGattLink, operation: GattOperation): Boolean =
        link === port && linkLive() && busy && operationSlot.complete(link, operation)

    private fun send(action:LabAction,boxOpcode:Int?=null):Boolean {
        val p=driver?.payload(action,boxOpcode)
        if(busy || !subscribed || p==null || !permitted(action))return false
        return writePayload(p,"Enviando comando de laboratório")
    }
    private fun physicalFeedback(spellId: String) {
        if (!effectCapabilities.led || busy || closing) return
        val effect = CasterSpellEffects.find(spellId) ?: return
        val mtuPayload = CasterAtt.payload(negotiatedMtu ?: CasterAtt.DEFAULT_MTU)
        val sequence = effect.sequence(effectCapabilities, mtuPayload)
        val frame = if (spellId == "nox") effect.frame(effectCapabilities, mtuPayload) else sequence?.next()
        if (frame == null) return
        val action = if (spellId == "nox") LabAction.LED_CLEAR else LabAction.SPELL_EFFECT
        if (permitted(action) && writePayload(frame, "Enviando retorno físico da varinha")) {
            activeMacro = sequence
            effectWindowEndsAt = if (action == LabAction.LED_CLEAR) 0 else now() + 2_500
        }
    }

    private fun resetEffectCapabilities() {
        probeInFlight = null
        ledProbeAccepted = false
        motorProbeAccepted = false
        effectCapabilities = CasterEffectCapabilities()
    }

    internal fun setLedObserved(observed: Boolean) {
        if (kind != CasterKind.WAND || !centralActive() || !ledProbeAccepted) return
        effectCapabilities = if (observed) effectCapabilities.copy(led = true) else CasterEffectCapabilities()
    }

    internal fun setMotorObserved(observed: Boolean) {
        if (kind != CasterKind.WAND || !centralActive() || !effectCapabilities.led || !motorProbeAccepted) return
        effectCapabilities = effectCapabilities.copy(vibration = observed)
    }

    internal fun closeGracefully(): Boolean {
        if (closing) return true
        if (busy || !authorized || !subscribed || !centralActive()) return false
        clearStreamTimers()
        dropCapture(ImuRejection.CANCELLED)
        discardSceneIntent()
        closing = true
        val started = if (imuStream == ImuStream.RUNNING) requestStop() else requestCleanup()
        if (!started) closing = false
        return started
    }

    private fun requestCleanup(): Boolean {
        if (effectWindowEndsAt <= now() || !send(LabAction.LED_CLEAR)) return false
        effectWindowEndsAt = 0
        return true
    }

    private fun writePayload(p: ByteArray, message: String, quiet: Boolean = false): Boolean {
        val link = port ?: return false
        if (p.size !in 1..CasterAtt.payload(negotiatedMtu ?: CasterAtt.DEFAULT_MTU)) {
            status = "Comando acima do limite do MTU"
            return false
        }
        val write = { link.write(p) }
        return if (quiet) startPassive(GattOperation.WRITE_COMMAND, message, write) else start(GattOperation.WRITE_COMMAND, message, write)
    }

    fun onWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, code: Int) {
        val link = platformLink(g)?.takeIf { it.command === c } ?: return
        onWritten(link, code == BluetoothGatt.GATT_SUCCESS)
    }

    internal fun onWritten(link: CasterGattLink, success: Boolean) {
        if (!complete(link, GattOperation.WRITE_COMMAND)) return
        val completed = imuWrite
        val probe = probeInFlight
        val sequence = activeMacro
        if (success) imuWrite = null else stopUnconfirmed()
        probeInFlight = null
        finish(success,"Envio concluído no Android; efeito físico não confirmado")
        if (!success) return
        if (sequence != null) {
            if (sequence.acknowledge(true) && now() < effectWindowEndsAt && !closing &&
                effectCapabilities.led && centralActive() && security.active(now())
            ) {
                val next = sequence.next()
                if (next != null && writePayload(next, "Continuando retorno físico")) return
            }
            sequence.cancel()
            activeMacro = null
        }
        if (probe != null && firmware != "Não consultado" && kind == CasterKind.WAND) {
            if (probe == LabAction.LED_PROBE) ledProbeAccepted = true
            if (probe == LabAction.VIBRATION) motorProbeAccepted = true
        }
        when (completed) {
            LabAction.IMU_START -> {
                imuStream = ImuStream.RUNNING
                streamReadyAt = now()
                headerTrace.reset(streamReadyAt)
                main.removeCallbacks(streamWatch)
                if (authorized) {
                    watchdog.start(streamReadyAt, startingRecovery)
                    main.postDelayed(streamWatch, 200)
                } else stopDue = true
                startingRecovery = false
            }
            LabAction.IMU_STOP -> {
                imuStream = ImuStream.STOPPED
                lastStreamHeaders = headerTrace.snapshot()
                lastStreamHeadersTruncated = headerTrace.truncated
                if (resumeAfterStop) {
                    resumeAfterStop = false
                    streamRecoveries++
                    scheduleRecovery()
                }
            }
            else -> Unit
        }
        if (closing) { if (!requestCleanup() && closing) closed() } else pump()
    }
    fun firmwareQuery(){if(subscribed)driver?.payload(LabAction.FIRMWARE)?.let{writePayload(it,"Consultando firmware",quiet=true)}}
    fun startImu(){
        discardSceneIntent()
        if (recoveryTask == null) requestStart()
    }
    private fun requestStart(recovery: Boolean = false): Boolean {
        if (imuStream != ImuStream.STOPPED || !send(LabAction.IMU_START)) return false
        imuStream = ImuStream.STARTING
        imuWrite = LabAction.IMU_START
        startingRecovery = recovery
        return true
    }
    fun stopImu(){
        endImu()
    }
    private fun requestStop(): Boolean {
        if (imuStream != ImuStream.RUNNING || !send(LabAction.IMU_STOP)) return false
        imuStream = ImuStream.STOPPING
        imuWrite = LabAction.IMU_STOP
        return true
    }
    fun boxQuery(op:Int){if(subscribed)driver?.payload(LabAction.BOX_STATUS,op)?.let{writePayload(it,"Consultando a caixa",quiet=true)}}
    private fun probe(action: LabAction) {
        if (send(action)) {
            probeInFlight = action
            if (action == LabAction.LED_PROBE) effectWindowEndsAt = now() + 2_500
        }
    }
    fun ledProbe(){probe(LabAction.LED_PROBE)}
    fun clearLed(){if (send(LabAction.LED_CLEAR)) effectWindowEndsAt = 0}
    fun vibrate(){probe(LabAction.VIBRATION)}
    fun onNotification(g: BluetoothGatt, c: BluetoothGattCharacteristic, p: ByteArray, receivedAt: Long = now()) {
        val link = platformLink(g)?.takeIf { it.notification === c } ?: return
        onNotification(link, p, receivedAt)
    }

    internal fun onNotification(link: CasterGattLink, p: ByteArray, receivedAt: Long = now()) {
        if (link !== port || !subscribed || !linkLive()) return
        val codec=driver?:return
        val limit = CasterAtt.payload(negotiatedMtu ?: CasterAtt.DEFAULT_MTU)
        val packet = if (p.size <= limit) codec.decode(p) else null
        packet?.let(WandInfoStep::answeredBy)?.let { plan?.answered(it, now()) }
        when(val report=packet){
            is CasterReport.Product -> facts = facts + (report.step to report.value)
            is CasterReport.BoxAddress -> facts = facts + (WandInfoStep.BOX_ADDRESS to (report.value ?: "Nenhuma"))
            is CasterReport.Firmware -> {
                if (firmware != report.version) resetEffectCapabilities()
                firmware = report.version
            }
            is CasterReport.Touch -> {
                // Letting go ends the movement: it is read before the missing contact would spoil it.
                if(contacts&&!report.all&&capturing)onRelease?.invoke()
                contacts=report.all;contactMask=report.mask;touch="Máscara "+report.mask+"; quatro contatos: "+(if(report.all)"sim" else "não");if(!contacts&&capturedCount>0){capture?.invalidate(ImuRejection.CONTACT);capturedCount=0}}
            is CasterReport.NativeSpell -> {spell=report.label+" (nativo, somente diagnóstico)";lastSpell=report.label}
            is CasterReport.Imu -> {
                if (imuStream != ImuStream.RUNNING || receivedAt < streamReadyAt || receivedAt > now()) return
                watchdog.packet(receivedAt)
                headerTrace.record(report, receivedAt)
                imu = "${report.samples.size} amostra(s) por notificação"
                if (stopAfterRecovery && !busy) { stopImu(); return }
                if (authorized && centralActive()) capture?.let {
                    if (receivedAt < captureStart) return@let
                    if (receivedAt-captureStart > IndexedImuCapture.MAX_DURATION_MS) it.invalidate(ImuRejection.TIMEOUT)
                    else if (contacts || capturedCount > 0) it.append(report,contacts,receivedAt)
                    capturedCount=it.count()
                }
            }
            CasterReport.KeepaliveChallenge -> {
                // The reply keeps this link alive. When the line is busy it waits its turn.
                if (now() - receivedAt <= 500) { keepaliveDue = true; pump() }
            }
            CasterReport.ChallengeResponse, CasterReport.KeepalivePong -> Unit
            is CasterReport.BoxStatus -> {report.lidRemoved?.let{lid=if(it)"Aberta" else "Fechada"};report.wandPresent?.let{presence=if(it)"Presente" else "Ausente"};report.usbConnected?.let{usb=if(it)"Conectado" else "Desconectado"}}
            null -> if (p.firstOrNull()?.toInt() == 0x2c && capturing && receivedAt >= captureStart) {
                capture?.invalidate(ImuRejection.MALFORMED)
                capturedCount=0
            } else Unit
        }
    }
}

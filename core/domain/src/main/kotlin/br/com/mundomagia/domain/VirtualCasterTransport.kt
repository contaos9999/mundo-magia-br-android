package br.com.mundomagia.domain

/** Deterministic local protocol laboratory. No GATT, socket, authority or real-source event. */
enum class VirtualFault { NONE, WRITE_FAILURE, TIMEOUT }
enum class VirtualCompletion { COMPLETED, FAILED, TIMEOUT }
data class VirtualCasterObservation(val connection:Long,val report:CasterReport) {
    val source:Source get() = Source.SIMULATED
}
class VirtualCasterTransport(private val registry:DriverRegistry=DriverRegistry.builtIn) : WandTransport {
    private data class Pending(val action:LabAction,val start:Long,val due:Long,val fault:VirtualFault)
    private var driver:DriverDescriptor?=null
    private var pending:Pending?=null
    private var lastTime=0L
    private var imu=false
    var connection:Long=0; private set
    var subscribed=false; private set
    var batteryPercent:Int?=null; private set
    var virtualLed=false; private set
    var virtualVibration=false; private set
    val connected get() = driver!=null
    val busy get() = pending!=null
    val deviceKind get() = driver?.kind
    val source:Source get() = Source.SIMULATED

    fun connect(kind:CasterKind,schemaVersion:Int=1,available:Boolean=true):Boolean =
        connectServices(setOf(kind.uuid(1)),schemaVersion,available)

    /** Alternative registries are local fixtures, never installed into the physical lab. */
    fun connectServices(services:Set<java.util.UUID>,schemaVersion:Int=1,available:Boolean=true):Boolean {
        disconnect()
        if(!available)return false
        driver=registry.resolve(services,schemaVersion)
        return connected
    }
    override fun capabilities():Set<Capability> = when(deviceKind) {
        CasterKind.WAND -> setOf(Capability.LED,Capability.VIBRATION)
        CasterKind.BOX -> setOf(Capability.LED,Capability.BOX)
        null -> emptySet()
    }
    override fun disconnect() {
        connection++
        driver=null;pending=null;subscribed=false;batteryPercent=null;imu=false
        virtualLed=false;virtualVibration=false;lastTime=0
    }
    fun submit(action:LabAction,now:Long,delayMs:Long=100,fault:VirtualFault=VirtualFault.NONE,boxOpcode:Int?=null):Boolean {
        val d=driver?:return false
        if(pending!=null||now<lastTime||now<0||delayMs !in 0..5000||now>Long.MAX_VALUE-5000||
            !d.supports(action)||(action==LabAction.SUBSCRIBE&&subscribed)||
            (action !in setOf(LabAction.SUBSCRIBE,LabAction.BATTERY)&&!subscribed)||
            (action==LabAction.IMU_START&&imu)||(action==LabAction.IMU_STOP&&!imu))return false
        if(action in setOf(LabAction.SUBSCRIBE,LabAction.BATTERY)) {
            if(boxOpcode!=null)return false
        } else if(d.payload(action,boxOpcode)==null)return false
        lastTime=now
        pending=Pending(action,now,now+delayMs,fault)
        return true
    }
    fun advance(now:Long):VirtualCompletion? {
        val p=pending?:return null
        if(now<lastTime)return null
        lastTime=now
        if(now-p.start>=5000){disconnect();return VirtualCompletion.TIMEOUT}
        if(now<p.due||p.fault==VirtualFault.TIMEOUT)return null
        pending=null
        if(p.fault==VirtualFault.WRITE_FAILURE){disconnect();return VirtualCompletion.FAILED}
        when(p.action) {
            LabAction.SUBSCRIBE -> subscribed=true
            LabAction.BATTERY -> batteryPercent=CasterProtocol.battery(byteArrayOf(80))
            LabAction.IMU_START -> imu=true
            LabAction.IMU_STOP -> imu=false
            LabAction.LED_PROBE -> virtualLed=true
            LabAction.LED_CLEAR -> virtualLed=false
            LabAction.VIBRATION -> virtualVibration=true
            else -> Unit
        }
        return VirtualCompletion.COMPLETED
    }
    /** Same typed delivery contract as the physical notification boundary, never REAL. */
    fun deliverFrame(epoch:Long,bytes:ByteArray,now:Long,consumer:CasterSensorConsumer):Boolean {
        val d=driver?:return false
        if(epoch!=connection||!subscribed||now<lastTime)return false
        return CasterSensorDelivery.deliver(d,bytes,CasterProtocol.MAX_ATTRIBUTE_BYTES,Source.SIMULATED,
            epoch,now,CasterSensorConsumer { event ->
                lastTime=event.receivedAtMs
                consumer.receive(event)
            }) { report -> report !is CasterReport.Imu || imu }
    }
    fun frame(epoch:Long,bytes:ByteArray,now:Long):VirtualCasterObservation? {
        var observation:VirtualCasterObservation?=null
        deliverFrame(epoch,bytes,now,CasterSensorConsumer { event ->
            observation=VirtualCasterObservation(event.connection,event.report)
        })
        return observation
    }
}

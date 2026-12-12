package br.com.mundomagia.domain

import java.util.UUID

data class DriverDescriptor(val id:String,val schemaVersion:Int,val kind:CasterKind,val service:UUID,val command:UUID,val notification:UUID) {
    init { require(id.isNotBlank()&&schemaVersion==1&&service!=command&&service!=notification&&command!=notification) }
    fun supports(action: LabAction): Boolean = when (action) {
        LabAction.HOME, LabAction.VOLUME -> false
        LabAction.IMU_START, LabAction.IMU_STOP, LabAction.VIBRATION, LabAction.SPELL_EFFECT -> kind == CasterKind.WAND
        LabAction.BOX_STATUS -> kind == CasterKind.BOX
        else -> true
    }
    fun decode(frame: ByteArray): CasterReport? = CasterProtocol.decode(kind, frame)
    fun payload(action: LabAction, boxOpcode: Int? = null): ByteArray? {
        if (!supports(action) || (boxOpcode != null && action != LabAction.BOX_STATUS)) return null
        return when (action) {
            LabAction.FIRMWARE -> CasterProtocol.firmware()
            LabAction.IMU_START -> CasterProtocol.startImu(kind)
            LabAction.IMU_STOP -> CasterProtocol.stopImu(kind)
            LabAction.BOX_STATUS -> boxOpcode?.let { CasterProtocol.boxRequest(kind, it) }
            LabAction.LED_PROBE -> CasterProtocol.ledProbe()
            LabAction.LED_CLEAR -> CasterProtocol.clear()
            LabAction.VIBRATION -> CasterProtocol.vibrate(kind)
            else -> null
        }
    }
}
class DriverRegistry(descriptors:List<DriverDescriptor>) {
    private val entries=descriptors.toList()
    init { require(entries.map{it.id}.toSet().size==entries.size&&entries.map{it.service}.toSet().size==entries.size) }
    fun candidates()=entries.toList()
    fun resolve(services:Set<UUID>,schemaVersion:Int=1):DriverDescriptor? =
        entries.singleOrNull{it.service in services}?.takeIf{it.schemaVersion==schemaVersion}
    companion object {
        val builtIn=DriverRegistry(CasterKind.entries.map{kind->DriverDescriptor("caster-"+kind.name.lowercase(),1,kind,kind.uuid(1),kind.uuid(2),kind.uuid(3))})
    }
}
enum class LocalVisualEffect { LIGHT, SHIELD, FLOWERS }
enum class VisualMode { TWO_DIMENSIONAL, AUGMENTED }
object VisualFallback {
    fun choose(requested:VisualMode,arReady:Boolean,cameraAuthorized:Boolean):VisualMode =
        if(requested==VisualMode.AUGMENTED&&arReady&&cameraAuthorized)VisualMode.AUGMENTED else VisualMode.TWO_DIMENSIONAL
}

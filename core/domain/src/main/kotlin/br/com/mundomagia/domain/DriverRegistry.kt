package br.com.mundomagia.domain

import java.util.UUID

data class DriverDescriptor(val id:String,val schemaVersion:Int,val kind:CasterKind,val service:UUID,val command:UUID,val notification:UUID) {
    init { require(id.isNotBlank()&&schemaVersion==1&&service!=command&&service!=notification&&command!=notification) }
}
class DriverRegistry(descriptors:List<DriverDescriptor>) {
    private val entries=descriptors.toList()
    init { require(entries.map{it.id}.toSet().size==entries.size&&entries.map{it.service}.toSet().size==entries.size) }
    fun candidates()=entries.toList()
    fun resolve(services:Set<UUID>):DriverDescriptor?=entries.singleOrNull{it.service in services}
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

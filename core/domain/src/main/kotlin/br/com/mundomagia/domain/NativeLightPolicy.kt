package br.com.mundomagia.domain

data class NativeLightState(val on:Boolean?,val level:Int?,val levelSupported:Boolean){
    init{require(level==null||level in 0..254)}
}
enum class NativeLightCommand { READ, ON, OFF, LEVEL }
enum class NativeLightResult { BLOCKED, UNAVAILABLE, STATE_REPORTED, COMMAND_ACKNOWLEDGED, REQUEST_UNCONFIRMED }
interface NativeLightPort {
    suspend fun read(id:String):NativeLightState?
    suspend fun send(id:String,command:NativeLightCommand,level:Int?):Boolean
}
object NativeLightPolicy {
    /** A single explicit operation. Never toggle, never retry, and never interpret cached state as proof. */
    suspend fun execute(port:NativeLightPort,id:String,command:NativeLightCommand,level:Int?,pin:Boolean,consent:Boolean,active:()->Boolean):Pair<NativeLightResult,NativeLightState?>{
        if(!pin||!consent||!active()||id.isBlank()||id.length>512||
            (command==NativeLightCommand.LEVEL&&level !in 1..254)||
            (command!=NativeLightCommand.LEVEL&&level!=null))return NativeLightResult.BLOCKED to null
        val before=port.read(id)?:return NativeLightResult.UNAVAILABLE to null
        if(!active())return NativeLightResult.BLOCKED to null
        if(command==NativeLightCommand.READ)return NativeLightResult.STATE_REPORTED to before
        if(before.on==null||(command==NativeLightCommand.LEVEL&&(!before.levelSupported||before.on!=true)))return NativeLightResult.BLOCKED to before
        if(!port.send(id,command,level)||!active())return NativeLightResult.REQUEST_UNCONFIRMED to null
        val after=port.read(id)
        // Even a successful command followed by reported state is not physical or transport attestation.
        return NativeLightResult.COMMAND_ACKNOWLEDGED to after
    }
}

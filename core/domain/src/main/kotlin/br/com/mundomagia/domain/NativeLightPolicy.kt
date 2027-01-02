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
    fun scope(command:NativeLightCommand)=if(command==NativeLightCommand.READ)ProtectedScope.GOOGLE_HOME_LIGHT_READ else ProtectedScope.GOOGLE_HOME_LIGHT_WRITE
    fun target(id:String,command:NativeLightCommand,level:Int?)=protectedActionTarget("GOOGLE_HOME",id,command.name,level?.toString().orEmpty())
    /** A single centrally authorized operation. Never toggle, retry, or interpret cached state as proof. */
    suspend fun execute(port:NativeLightPort,id:String,command:NativeLightCommand,level:Int?,
        authority:ProtectedSessionAuthority,grant:ProtectedSessionAuthority.Grant?,pause:suspend ()->Unit={}):Pair<NativeLightResult,NativeLightState?>{
        if(id.isBlank()||id.length>512||id.any{it.isISOControl()}||
            (command==NativeLightCommand.LEVEL&&level !in 1..254)||
            (command!=NativeLightCommand.LEVEL&&level!=null))return NativeLightResult.BLOCKED to null
        val scope=scope(command)
        val target=target(id,command,level)
        if(!authority.beginOnce(grant,scope,target))return NativeLightResult.BLOCKED to null
        fun active()=authority.allows(grant,scope,target)
        if(!active())return NativeLightResult.BLOCKED to null
        val before=port.read(id)
        if(!active())return NativeLightResult.BLOCKED to null
        if(before==null)return NativeLightResult.UNAVAILABLE to null
        if(command==NativeLightCommand.READ)return NativeLightResult.STATE_REPORTED to before
        if(before.on==null||(command==NativeLightCommand.LEVEL&&(!before.levelSupported||before.on!=true)))return NativeLightResult.BLOCKED to before
        if(!active())return NativeLightResult.BLOCKED to null
        // An SDK request already submitted may execute after revocation; never claim physical cancellation.
        if(!port.send(id,command,level)||!active())return NativeLightResult.REQUEST_UNCONFIRMED to null
        fun matches(after:NativeLightState?)=after!=null&&when(command){NativeLightCommand.ON->after.on==true;NativeLightCommand.OFF->after.on==false;NativeLightCommand.LEVEL->after.on==true&&after.levelSupported&&after.level==level;NativeLightCommand.READ->false}
        val after=LateReport.look(::active,{pause()},{port.read(id)},::matches)?:return NativeLightResult.REQUEST_UNCONFIRMED to null
        // Readback is still a report, not physical or transport attestation.
        return (if(matches(after))NativeLightResult.COMMAND_ACKNOWLEDGED else NativeLightResult.REQUEST_UNCONFIRMED) to after
    }
}

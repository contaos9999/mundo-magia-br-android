package br.com.mundomagia.domain

import java.util.UUID

enum class LightProvider { HOME_ASSISTANT, MATTER_VIA_HOME_ASSISTANT, PHILIPS_HUE }
data class LightTarget private constructor(val provider:LightProvider,val base:String,val resource:String) {
    init { require(normalized(provider,base,resource)==(base to resource)) }
    companion object {
        private fun normalized(provider:LightProvider,url:String,resource:String):Pair<String,String>? {
            val ep=HomeEndpoint.parse(url,if(provider==LightProvider.PHILIPS_HUE)"light.hue" else resource)?:return null
            if(ep.domain!="light")return null
            val id=if(provider==LightProvider.PHILIPS_HUE)runCatching{UUID.fromString(resource.trim()).toString()}.getOrNull()?.takeIf{it==resource.trim().lowercase()}?:return null else ep.entity
            return ep.base to id
        }
        fun parse(provider:LightProvider,url:String,resource:String):LightTarget? =
            normalized(provider,url,resource)?.let{(base,id)->LightTarget(provider,base,id)}
    }
}
enum class LightOperation { ON, OFF }
fun voiceLightTarget(target:LightTarget,operation:LightOperation,certificate:String):String =
    protectedActionTarget(target.provider.name,target.base,target.resource,operation.name,certificate.lowercase())
data class VoiceLightEvent(val id:String,val spellId:String,val confidence:Double,val source:Source,val issuedAt:Long)
class ArmedLightSession(private val target:LightTarget,private val armedAt:Long,private val expected:LightOperation){
    private var consumed=false
    @Synchronized fun revoke(){consumed=true}
    @Synchronized fun consume(event:VoiceLightEvent,now:Long,pinVerified:Boolean,active:Boolean):LightOperation?{
        if(consumed||!pinVerified||!active||now<armedAt||now-armedAt>=20000||event.issuedAt !in armedAt..now||now-event.issuedAt>1500||event.id.isBlank()||event.source!=Source.REAL||event.confidence !in .95..1.0)return null
        val op=when(event.spellId){"lumos"->LightOperation.ON;"nox"->LightOperation.OFF;else->null}?:return null
        if(op!=expected)return null
        consumed=true;return op
    }
    /** Only this one-shot boundary may accept a voice event and construct the
     * interactive transport. Simulation events cannot enter it, even with a live PIN grant. */
    fun executeAuthorized(event:VoiceLightEvent?,now:Long,pinVerified:Boolean,
        authority:ProtectedSessionAuthority,grant:ProtectedSessionAuthority.Grant?,security:SecurityContext?,
        certificate:String,createAdapter:(()->Boolean)->LightAdapter?):HomeObservation{
        val bound=voiceLightTarget(target,expected,certificate)
        val scope=ProtectedScope.VOICE_LIGHT
        val active={authority.decisionForContext(grant,scope,bound,security)==PolicyDecision.ALLOW}
        val op=event?.let{consume(it,now,pinVerified,active())}
            ?:return HomeObservation(HomeResult.BLOCKED,null)
        if(!authority.beginOnceForContext(grant,scope,bound,security)||!active())return HomeObservation(HomeResult.BLOCKED,null)
        val adapter=createAdapter(active)?:return HomeObservation(HomeResult.BLOCKED,null)
        return LightDispatch.execute(target,op,adapter,active)
    }
    fun target()=target
}
interface LightAdapter {
    fun read(target:LightTarget):Boolean?
    fun set(target:LightTarget,on:Boolean):Boolean
}
object LightDispatch {
    fun execute(target:LightTarget,op:LightOperation,adapter:LightAdapter,active:()->Boolean):HomeObservation{
        if(!active())return HomeObservation(HomeResult.BLOCKED,null)
        if(!adapter.set(target,op==LightOperation.ON))return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        if(!active())return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        val observed=adapter.read(target)
        if(!active())return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        return HomeObservation(if(observed==(op==LightOperation.ON))HomeResult.CONFIRMED else HomeResult.REQUESTED_UNCONFIRMED,observed?.let{if(it)"on" else "off"})
    }
}

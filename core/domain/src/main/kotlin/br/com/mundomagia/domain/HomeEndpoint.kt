package br.com.mundomagia.domain

import java.net.URI

@ConsistentCopyVisibility
data class HomeEndpoint private constructor(val base:String,val entity:String) {
    init { require(normalized(base,entity)==(base to entity)) }
    val domain get()=entity.substringBefore('.')
    val statePath get()="/api/states/"+entity
    fun powerPath(on:Boolean)="/api/services/"+domain+"/"+if(on)"turn_on" else "turn_off"
    companion object {
        private fun normalized(url:String,entity:String):Pair<String,String>? = runCatching{
            val uri=URI(url.trim())
            require(uri.scheme=="https"&&uri.userInfo==null&&uri.rawQuery==null&&uri.rawFragment==null&&uri.rawPath in listOf("","/"))
            val host=uri.host?:error("host")
            val a=host.split(".").map{require(it.matches(Regex("0|[1-9][0-9]{0,2}")));it.toInt().also{n->require(n in 0..255)}}
            require(a.size==4 && (a[0]==10||a[0]==192&&a[1]==168||a[0]==172&&a[1] in 16..31))
            require(uri.port==-1||uri.port in 1..65535)
            val e=entity.trim();require(e.matches(Regex("(light|media_player)\\.[a-z0-9_]{1,80}")))
            ("https://"+host+(if(uri.port==-1)"" else ":"+uri.port)) to e
        }.getOrNull()
        fun parse(url:String,entity:String):HomeEndpoint? =
            normalized(url,entity)?.let{(base,id)->HomeEndpoint(base,id)}
    }
}
enum class HomeOperation { READ, TURN_ON, TURN_OFF }
enum class HomeResult { CONFIRMED, REQUESTED_UNCONFIRMED, UNAVAILABLE, BLOCKED, UNSUPPORTED }
data class HomeObservation(val result:HomeResult,val state:String?)
interface HomeTransport {
    fun read(endpoint:HomeEndpoint):String?
    fun power(endpoint:HomeEndpoint,on:Boolean):Boolean
    fun tvPowerSupport(endpoint: HomeEndpoint, on: Boolean): TvPowerSupport = TvPowerSupport.UNAVAILABLE
}
object ExplicitHomeAction {
    private val supported=setOf("on","off","unavailable","unknown","idle","standby","playing","paused","buffering")
    fun execute(endpoint:HomeEndpoint,operation:HomeOperation,authority:ProtectedSessionAuthority,
        grant:ProtectedSessionAuthority.Grant?,transport:HomeTransport):HomeObservation {
        val scope=if(operation==HomeOperation.READ)ProtectedScope.HOME_ASSISTANT_READ else ProtectedScope.HOME_ASSISTANT_POWER
        val target=protectedActionTarget(endpoint.base,endpoint.entity,operation.name)
        val active={authority.allows(grant,scope,target)}
        if(!authority.beginOnce(grant,scope,target))return HomeObservation(HomeResult.BLOCKED,null)
        fun state()=transport.read(endpoint)?.takeIf{it in supported}
        if(operation==HomeOperation.READ){
            if(!active())return HomeObservation(HomeResult.BLOCKED,null)
            val s=state()
            if(!active())return HomeObservation(HomeResult.BLOCKED,null)
            return HomeObservation(if(s==null||s in setOf("unavailable","unknown"))HomeResult.UNAVAILABLE else HomeResult.CONFIRMED,s)
        }
        // One explicit request; never retry an uncertain write.
        val on=operation==HomeOperation.TURN_ON
        if (endpoint.domain == "media_player") {
            when (transport.tvPowerSupport(endpoint, on)) {
                TvPowerSupport.UNSUPPORTED -> return HomeObservation(HomeResult.UNSUPPORTED, null)
                TvPowerSupport.UNAVAILABLE -> return HomeObservation(HomeResult.UNAVAILABLE, null)
                TvPowerSupport.SUPPORTED -> Unit
            }
            if (!active()) return HomeObservation(HomeResult.BLOCKED, null)
        }
        if(!active())return HomeObservation(HomeResult.BLOCKED,null)
        if(!transport.power(endpoint,on))return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        if(!active())return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        val s=state()
        if(!active())return HomeObservation(HomeResult.REQUESTED_UNCONFIRMED,null)
        val verified = if (endpoint.domain == "media_player") s?.let(TvPowerCapabilities::powerState) == on
        else if (on) s == "on" else s == "off"
        return HomeObservation(if(verified)HomeResult.CONFIRMED else HomeResult.REQUESTED_UNCONFIRMED,s)
    }
}

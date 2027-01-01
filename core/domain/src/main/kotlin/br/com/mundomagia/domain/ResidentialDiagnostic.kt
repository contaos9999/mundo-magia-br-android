package br.com.mundomagia.domain

/** Read-only endpoint. Never convertible to a HomeEndpoint with write capability. */
@ConsistentCopyVisibility
data class ResidentialDiagnosticEndpoint private constructor(val base:String,val entity:String){
    init {
        require(HomeEndpoint.parse(base,"light.probe")?.base==base)
        require(entity.matches(Regex("(switch|climate|media_player)\\.[a-z0-9_]{1,80}")))
    }
    val domain get()=entity.substringBefore('.')
    val statePath get()="/api/states/"+entity
    companion object {
        fun parse(url:String,entity:String):ResidentialDiagnosticEndpoint?{
            val base=HomeEndpoint.parse(url,"light.probe")?.base?:return null
            val id=entity.trim()
            if(!id.matches(Regex("(switch|climate|media_player)\\.[a-z0-9_]{1,80}")))return null
            return ResidentialDiagnosticEndpoint(base,id)
        }
    }
}

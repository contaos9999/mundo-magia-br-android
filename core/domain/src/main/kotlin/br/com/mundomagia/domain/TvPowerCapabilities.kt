package br.com.mundomagia.domain
/** HA media_player contract. Unknown, unavailable, standby and unsupported capabilities never authorize a write. */
object TvPowerCapabilities {
    fun observe(deviceClass:String?,features:Long,state:String,on:Boolean):Boolean? {
        if(deviceClass!="tv"||features<0)return null
        val mask=if(on)128L else 256L
        if(features and mask==0L)return null
        return when(state){"on","idle","playing","paused","buffering"->true;"off"->false;else->null}
    }
}

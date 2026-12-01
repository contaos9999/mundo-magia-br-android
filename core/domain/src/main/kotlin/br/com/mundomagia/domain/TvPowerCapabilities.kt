package br.com.mundomagia.domain
/** HA media_player contract. Unknown, unavailable, standby and unsupported capabilities never authorize a write. */
enum class TvPowerSupport { SUPPORTED, UNSUPPORTED, UNAVAILABLE }

object TvPowerCapabilities {
    fun support(deviceClass: String?, features: Long, on: Boolean): TvPowerSupport {
        if (deviceClass.isNullOrBlank() || features < 0) return TvPowerSupport.UNAVAILABLE
        val mask = if (on) 128L else 256L
        return if (deviceClass == "tv" && features and mask != 0L) TvPowerSupport.SUPPORTED
        else TvPowerSupport.UNSUPPORTED
    }

    fun powerState(state: String): Boolean? = when (state) {
        "on", "idle", "playing", "paused", "buffering" -> true
        "off" -> false
        else -> null
    }

    fun observe(deviceClass:String?,features:Long,state:String,on:Boolean):Boolean? {
        if (support(deviceClass, features, on) != TvPowerSupport.SUPPORTED) return null
        return powerState(state)
    }
}

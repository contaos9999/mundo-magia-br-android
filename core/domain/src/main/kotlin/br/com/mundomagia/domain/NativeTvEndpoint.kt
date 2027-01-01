package br.com.mundomagia.domain
enum class NativeTvBrand(val port:Int){SAMSUNG(8002),LG_WEBOS(3001),ANDROID_TV(6467)}
@ConsistentCopyVisibility
data class NativeTvEndpoint private constructor(val brand:NativeTvBrand,val ip:String,val fingerprint:String){
    init {
        require(HomeEndpoint.parse("https://"+ip+":"+brand.port,"light.probe")?.base=="https://"+ip+":"+brand.port)
        require(fingerprint.matches(Regex("[0-9a-f]{64}")))
    }
    companion object{
        fun parse(brand:NativeTvBrand,ip:String,fingerprint:String):NativeTvEndpoint?{
            val host=ip.trim()
            val parsed=HomeEndpoint.parse("https://"+host+":"+brand.port,"light.probe")?:return null
            if(parsed.base!="https://"+host+":"+brand.port||!fingerprint.matches(Regex("[0-9a-fA-F]{64}")))return null
            return NativeTvEndpoint(brand,host,fingerprint.lowercase())
        }
    }
}
enum class NativeTvObservation { ON, STANDBY, OFF, UNKNOWN, TLS_ONLY, UNAVAILABLE }

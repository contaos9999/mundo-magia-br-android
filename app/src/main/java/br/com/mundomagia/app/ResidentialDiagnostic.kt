package br.com.mundomagia.app

import br.com.mundomagia.domain.ResidentialDiagnosticEndpoint
import org.json.JSONObject
import java.net.URL
import java.net.Proxy
import javax.net.ssl.HttpsURLConnection

object ResidentialDiagnostic {
    internal fun parse(target:ResidentialDiagnosticEndpoint,json:JSONObject):String?{
        if(json.optString("entity_id")!=target.entity)return null
        val state=json.optString("state")
        val attrs=json.optJSONObject("attributes")?:return null
        if(state in setOf("unknown","unavailable",""))return null
        return when(target.domain){
            "switch"->if(state in setOf("on","off")&&attrs.optString("device_class") in setOf("outlet","switch"))"Tomada/interruptor: "+if(state=="on")"ligado" else "desligado" else null
            "climate"->{
                val modes=attrs.optJSONArray("hvac_modes")?:return null
                val allowed=setOf("off","heat","cool","heat_cool","auto","dry","fan_only")
                val supported=(0 until modes.length()).map{modes.optString(it)}.filter{it in allowed}.distinct()
                if(state !in supported)null else "Climatização: "+state+"; modos informados: "+supported.joinToString(", ")
            }
            "media_player"->if(attrs.optString("device_class")=="speaker"&&state in setOf("on","off","idle","standby","playing","paused","buffering"))"Alto-falante: "+state+" (fabricante não confirmado)" else null
            else->null
        }
    }
    fun read(target:ResidentialDiagnosticEndpoint,token:CharArray,active:()->Boolean):String?=try{
        require(active()&&token.isNotEmpty()&&token.none{it.isWhitespace()||it.isISOControl()})
        val c=URL(target.base+target.statePath).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try{
            c.requestMethod="GET";c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000;c.useCaches=false
            c.setRequestProperty("Authorization","Bearer "+String(token));c.setRequestProperty("Accept","application/json")
            if(!active()||c.responseCode!=200)null else{
                val bytes=c.inputStream.use{input->
                    val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096)
                    while(true){check(active());val n=input.read(b);if(n<0)break;require(out.size()+n<=65536);out.write(b,0,n)}
                    out.toByteArray()
                }
                if(active())parse(target,JSONObject(bytes.toString(Charsets.UTF_8))) else null
            }
        }finally{c.disconnect()}
    }catch(_:Exception){null}
}

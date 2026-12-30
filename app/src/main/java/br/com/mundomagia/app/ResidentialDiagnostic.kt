package br.com.mundomagia.app

import br.com.mundomagia.domain.HomeHealth
import br.com.mundomagia.domain.ResidentialDiagnosticEndpoint
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.Request

object ResidentialDiagnostic {
    internal fun parse(target:ResidentialDiagnosticEndpoint,json:JSONObject):String?{
        if(json.optString("entity_id")!=target.entity)return null
        val state=json.optString("state")
        val attrs=json.optJSONObject("attributes")?:return null
        if(state in setOf("unknown","unavailable",""))return null
        return when(target.domain){
            "switch"->if(state in setOf("on","off")&&attrs.optString("device_class") in setOf("outlet","switch"))"Tomada/interruptor: "+if(state=="on")"ligado" else "desligado" else null
            "climate"->climateStatus(state, attrs)
            "media_player"->if(attrs.optString("device_class")=="speaker"&&state in setOf("on","off","idle","standby","playing","paused","buffering"))"Alto-falante: "+state+" (fabricante não confirmado)" else null
            else->null
        }
    }

    /** Only what the reading said: off and standby are yellow; no trusted reading is red. */
    internal fun health(reading:String?)=HomeHealth.of(reading!=null,
        reading!=null&&listOf(": desligado",": off",": standby",": idle").none{it in reading})

    private fun climateStatus(state: String, attributes: JSONObject): String? {
        val modes = attributes.optJSONArray("hvac_modes") ?: return null
        val allowed = setOf("off", "heat", "cool", "heat_cool", "auto", "dry", "fan_only")
        val supported = (0 until modes.length()).map { modes.optString(it) }.filter { it in allowed }.distinct()
        if (state !in supported) return null

        val status = "Climatização: $state; modos informados: ${supported.joinToString(", ")}"
        val keys = listOf("min_temp", "max_temp", "temperature", "target_temp_low", "target_temp_high")
        val values = mutableMapOf<String, Double>()
        for (key in keys) {
            if (attributes.isNull(key)) continue
            val value = (attributes.opt(key) as? Number)?.toDouble() ?: return null
            if (!value.isFinite()) return null
            values[key] = value
        }
        if (values.isEmpty()) return status
        val min = values["min_temp"] ?: return null
        val max = values["max_temp"] ?: return null
        if (min > max) return null
        val permitted = min..max

        val target = values["temperature"]
        val low = values["target_temp_low"]
        val high = values["target_temp_high"]
        if (target != null && target !in permitted) return null
        if (low != null || high != null) {
            if (low == null || high == null || low !in permitted || high !in permitted || low > high) return null
        }
        return "$status; faixa informada: $min a $max"
    }
    private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS)
        .callTimeout(15,TimeUnit.SECONDS).build()

    internal fun read(target:ResidentialDiagnosticEndpoint,token:CharArray,active:()->Boolean,
                      gate:RequestGate,fixture:OkHttpClient?=null):String?=try{
        require(active()&&gate.allowed()&&token.isNotEmpty()&&token.none{it.isWhitespace()||it.isISOControl()})
        val request=Request.Builder().url(target.base+target.statePath)
            .header("Authorization","Bearer "+String(token)).header("Accept","application/json")
            .header("Cache-Control","no-store").get().build()
        val payload=GatedJsonCall.execute(fixture?:client,request,active,gate,65536)
        if(payload.code==200&&active()&&gate.allowed())parse(target,JSONObject(payload.body)) else null
    }catch(_:Exception){null}
}

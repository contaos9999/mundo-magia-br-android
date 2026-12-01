package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import org.json.JSONObject
import java.net.Proxy
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

/** Standard TLS trust and hostname verification; no trust-all, redirects, proxy or retries. */
class HomeAssistantTransport internal constructor(
    private val token: CharArray,
    private val active: () -> Boolean,
    private val fixtureTls: SSLSocketFactory?,
) : HomeTransport {
    constructor(token: CharArray, active: () -> Boolean) : this(token, active, null)

    private fun request(endpoint:HomeEndpoint,path:String,body:String?):Pair<Int,String>{
        check(active())
        val c=URL(endpoint.base+path).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try{
            fixtureTls?.let { c.sslSocketFactory = it }
            c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000
            c.useCaches=false;c.setRequestProperty("Authorization","Bearer "+String(token));c.setRequestProperty("Accept","application/json")
            if(body!=null){c.requestMethod="POST";c.doOutput=true;c.setRequestProperty("Content-Type","application/json");val bytes=body.toByteArray(Charsets.UTF_8);c.setFixedLengthStreamingMode(bytes.size);check(active());c.outputStream.use{check(active());it.write(bytes)}}
            check(active());val status=c.responseCode
            if(status !in 200..299)return status to ""
            if(body!=null)return status to ""
            val result=c.inputStream.use{input->
                val buffer=ByteArray(4096);val out=java.io.ByteArrayOutputStream()
                while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=65536);out.write(buffer,0,n)}
                out.toString("UTF-8")
            }
            return status to result
        }finally{c.disconnect()}
    }
    private fun statePayload(endpoint: HomeEndpoint): JSONObject? {
        val (code, body) = request(endpoint, endpoint.statePath, null)
        if (code !in 200..299 || !active()) return null
        return JSONObject(body).takeIf { it.get("entity_id") == endpoint.entity }
    }

    override fun read(endpoint: HomeEndpoint): String? = try {
        statePayload(endpoint)?.get("state") as? String
    } catch (_: Exception) { null }

    fun readAllowlist(base: String, ids: Set<String>): Map<String, String> {
        require(ids.size in 1..32)
        val endpoints = ids.map { checkNotNull(HomeEndpoint.parse(base, it)) }
        return buildMap {
            for (endpoint in endpoints) {
                check(active())
                val state = read(endpoint)
                if (state != null && state !in setOf("unknown", "unavailable")) put(endpoint.entity, state)
            }
            check(active())
        }
    }

    private fun tvSupport(row: JSONObject?, on: Boolean): TvPowerSupport {
        val attrs = row?.optJSONObject("attributes")
        val deviceClass = attrs?.opt("device_class") as? String
        val flags = when (val raw = attrs?.opt("supported_features")) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> -1L
        }
        val support = TvPowerCapabilities.support(deviceClass, flags, on)
        val knownState = TvPowerCapabilities.powerState(row?.optString("state").orEmpty()) != null
        return if (support == TvPowerSupport.SUPPORTED && !knownState) TvPowerSupport.UNAVAILABLE else support
    }

    override fun tvPowerSupport(endpoint: HomeEndpoint, on: Boolean): TvPowerSupport = try {
        tvSupport(statePayload(endpoint), on)
    } catch (_: Exception) { TvPowerSupport.UNAVAILABLE }

    fun readPowerForScene(endpoint: HomeEndpoint, on: Boolean): Boolean? = try {
        val row = statePayload(endpoint)
        val state = row?.get("state") as? String
        if (endpoint.domain == "media_player") {
            if (tvSupport(row, on) == TvPowerSupport.SUPPORTED) TvPowerCapabilities.powerState(state.orEmpty())
            else null
        } else when (state) {
            "on" -> true
            "off" -> false
            else -> null
        }
    } catch (_: Exception) { null }

    override fun power(endpoint: HomeEndpoint, on: Boolean): Boolean = try {
        if (endpoint.domain == "media_player" && tvPowerSupport(endpoint, on) != TvPowerSupport.SUPPORTED) false
        else request(endpoint, endpoint.powerPath(on), JSONObject().put("entity_id", endpoint.entity).toString()).first in 200..299
    } catch (_: Exception) { false }
}

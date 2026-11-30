package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import org.json.JSONObject
import java.net.Proxy
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Standard TLS trust and hostname verification; no trust-all, redirects, proxy or retries. */
class HomeAssistantTransport(private val token:CharArray,private val active:()->Boolean):HomeTransport {
    private fun request(endpoint:HomeEndpoint,path:String,body:String?):Pair<Int,String>{
        check(active())
        val c=URL(endpoint.base+path).openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try{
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
    override fun read(endpoint:HomeEndpoint):String?=try{
        val (code,body)=request(endpoint,endpoint.statePath,null)
        if(code !in 200..299)null else JSONObject(body).takeIf{it.optString("entity_id")==endpoint.entity}?.optString("state")
    }catch(_:Exception){null}
    fun readPowerForScene(endpoint:HomeEndpoint,on:Boolean):Boolean?=try{
        val (code,body)=request(endpoint,endpoint.statePath,null)
        if(code !in 200..299)null else {
            val j=JSONObject(body);require(j.optString("entity_id")==endpoint.entity)
            val attrs=j.optJSONObject("attributes")
            if(endpoint.domain=="media_player")TvPowerCapabilities.observe(attrs?.optString("device_class"),attrs?.optLong("supported_features",-1)?:-1,j.optString("state"),on)
            else when(j.optString("state")){"on"->true;"off"->false;else->null}
        }
    }catch(_:Exception){null}
    override fun power(endpoint:HomeEndpoint,on:Boolean):Boolean=try{
        request(endpoint,endpoint.powerPath(on),JSONObject().put("entity_id",endpoint.entity).toString()).first in 200..299
    }catch(_:Exception){false}
}

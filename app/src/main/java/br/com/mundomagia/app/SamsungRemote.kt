package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import okhttp3.*
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

enum class SamsungCommandResult { BLOCKED, NOT_SENT, SENT_UNCONFIRMED, OFF_REPORTED }
/** A pre-paired token is supplied per session. No toggle, wake, arbitrary key, retries or fallback to cleartext. */
object SamsungRemote {
    internal fun authorized(message:JSONObject,name:String,token:String):Boolean{
        if(message.optString("event")!="ms.channel.connect")return false
        val data=message.optJSONObject("data")?:return false
        val id=data.optString("id")
        if(id.isBlank())return false
        val clients=data.optJSONArray("clients")?:return false
        val client=(0 until clients.length()).mapNotNull{clients.optJSONObject(it)}.singleOrNull{it.optString("id")==id}?:return false
        val attrs=client.optJSONObject("attributes")?:return false
        val returned=data.optString("token").ifBlank{attrs.optString("token")}
        return attrs.optString("name")==name && returned==token
    }
    internal fun payload()=JSONObject().put("method","ms.remote.control").put("params",JSONObject().put("Cmd","Click").put("DataOfCmd","KEY_POWEROFF").put("Option","false").put("TypeOfRemote","SendRemoteKey"))
    fun off(target:NativeTvEndpoint,token:CharArray,pinVerified:Boolean,confirmed:Boolean,active:()->Boolean):SamsungCommandResult{
        if(target.brand!=NativeTvBrand.SAMSUNG||!pinVerified||!confirmed||!active()||token.size !in 1..64||token.any{it !in '0'..'9'})return SamsungCommandResult.BLOCKED
        if(NativeTvProbe.probe(target,active)!=NativeTvObservation.ON||!active())return SamsungCommandResult.NOT_SENT
        val trust=object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException("client")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                if(chain.isEmpty()||!NativeTvProbe.pinned(target,chain.first()))throw java.security.cert.CertificateException("pin")
            }
        }
        val ssl=javax.net.ssl.SSLContext.getInstance("TLS").apply{init(null,arrayOf<javax.net.ssl.TrustManager>(trust),null)}
        val client=OkHttpClient.Builder().sslSocketFactory(ssl.socketFactory,trust)
            .hostnameVerifier{host,session->runCatching{host==target.ip&&NativeTvProbe.pinned(target,session.peerCertificates.first() as X509Certificate)}.getOrDefault(false)}
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build()
        val name=android.util.Base64.encodeToString("Mundo Magia BR".toByteArray(),android.util.Base64.NO_WRAP)
        val secret=String(token)
        val url=HttpUrl.Builder().scheme("https").host(target.ip).port(target.brand.port)
            .addPathSegments("api/v2/channels/samsung.remote.control").addQueryParameter("name",name).addQueryParameter("token",secret).build()
        val latch=CountDownLatch(1)
        val attempted=AtomicBoolean(false)
        val ws=client.newWebSocket(Request.Builder().url(url).build(),object:WebSocketListener(){
            override fun onMessage(webSocket:WebSocket,text:String){
                if(!active()||text.length>65536){webSocket.cancel();latch.countDown();return}
                val message=runCatching{JSONObject(text)}.getOrNull()?:run{webSocket.cancel();latch.countDown();return}
                when(message.optString("event")){
                    "ms.channel.connect"->{
                        if(!authorized(message,name,secret)||!active()||!attempted.compareAndSet(false,true)){webSocket.cancel();latch.countDown();return}
                        if(webSocket.send(payload().toString()))webSocket.close(1000,null)
                        else {webSocket.cancel();latch.countDown()}
                    }
                    "ms.channel.unauthorized","ms.error","ms.channel.timeOut"->{webSocket.cancel();latch.countDown()}
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(1000,null)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        })
        try{latch.await(8,TimeUnit.SECONDS)}catch(_:InterruptedException){Thread.currentThread().interrupt()}
        finally{ws.cancel();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
        if(!attempted.get())return SamsungCommandResult.NOT_SENT
        if(!active())return SamsungCommandResult.SENT_UNCONFIRMED
        return if(NativeTvProbe.probe(target,active)==NativeTvObservation.OFF)SamsungCommandResult.OFF_REPORTED else SamsungCommandResult.SENT_UNCONFIRMED
    }
}

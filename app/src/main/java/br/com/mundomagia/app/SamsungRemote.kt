package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import okhttp3.*
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.Base64

enum class SamsungCommandResult { BLOCKED, NOT_SENT, SENT_UNCONFIRMED, OFF_REPORTED }
/** A pre-paired token is supplied per session. No toggle, wake, arbitrary key, retries or fallback to cleartext. */
object SamsungRemote {
    internal fun authorized(message:JSONObject,name:String,token:CharArray):Boolean{
        if(message.optString("event")!="ms.channel.connect")return false
        val data=message.optJSONObject("data")?:return false
        val id=data.optString("id")
        if(id.isBlank())return false
        val clients=data.optJSONArray("clients")?:return false
        val client=(0 until clients.length()).mapNotNull{clients.optJSONObject(it)}.singleOrNull{it.optString("id")==id}?:return false
        val attrs=client.optJSONObject("attributes")?:return false
        val returned=data.optString("token").ifBlank{attrs.optString("token")}
        return attrs.optString("name")==name && returned.length==token.size &&
            token.indices.all{token[it]==returned[it]}
    }
    internal fun payload()=JSONObject().put("method","ms.remote.control").put("params",JSONObject().put("Cmd","Click").put("DataOfCmd","KEY_POWEROFF").put("Option","false").put("TypeOfRemote","SendRemoteKey"))
    internal fun off(target:NativeTvEndpoint,trust:PinnedTvTrust,token:CharArray,pinVerified:Boolean,confirmed:Boolean,
        active:()->Boolean,dispatch:((()->Boolean)->Boolean),watchRevocation:((()->Unit)->AutoCloseable?)):SamsungCommandResult{
        if(target.brand!=NativeTvBrand.SAMSUNG||!pinVerified||!confirmed||!active()||token.size !in 1..64||token.any{it !in '0'..'9'})return SamsungCommandResult.BLOCKED
        if(NativeTvProbe.probe(target,trust,active)!=NativeTvObservation.ON||!active())return SamsungCommandResult.NOT_SENT
        val ssl=trust.context()
        val client=OkHttpClient.Builder().sslSocketFactory(ssl.socketFactory,trust.manager)
            .certificatePinner(trust.pinner).hostnameVerifier{host,session->trust.exactHost(host,session)}
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build()
        val name=Base64.getEncoder().encodeToString("Mundo Magia BR".toByteArray(Charsets.UTF_8))
        val url=HttpUrl.Builder().scheme("https").host(target.ip).port(target.brand.port)
            .addPathSegments("api/v2/channels/samsung.remote.control").addQueryParameter("name",name).addQueryParameter("token",String(token)).build()
        val latch=CountDownLatch(1)
        val attempted=AtomicBoolean(false)
        val socket=AtomicReference<WebSocket?>(null)
        val watch=watchRevocation{socket.get()?.cancel();latch.countDown()}
        if(watch==null){client.dispatcher.executorService.shutdown();client.connectionPool.evictAll();return SamsungCommandResult.BLOCKED}
        val listener=object:WebSocketListener(){
            override fun onMessage(webSocket:WebSocket,text:String){
                if(!active()||text.length>65536){webSocket.cancel();latch.countDown();return}
                val message=runCatching{JSONObject(text)}.getOrNull()?:run{webSocket.cancel();latch.countDown();return}
                when(message.optString("event")){
                    "ms.channel.connect"->{
                        if(!authorized(message,name,token)){webSocket.cancel();latch.countDown();return}
                        val sent=dispatch{
                            if(!active()||!attempted.compareAndSet(false,true))false
                            else webSocket.send(payload().toString())
                        }
                        if(sent)webSocket.close(1000,null)
                        else {webSocket.cancel();latch.countDown()}
                    }
                    "ms.channel.unauthorized","ms.error","ms.channel.timeOut"->{webSocket.cancel();latch.countDown()}
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(1000,null)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        }
        try{
            if(!dispatch{
                if(!active())false else {
                    socket.set(client.newWebSocket(Request.Builder().url(url).build(),listener))
                    true
                }
            })return SamsungCommandResult.BLOCKED
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(8)
            while(active()&&System.nanoTime()<deadline&&!latch.await(100,TimeUnit.MILLISECONDS)){}
        }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        finally{socket.get()?.cancel();watch.close();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
        if(!attempted.get())return SamsungCommandResult.NOT_SENT
        if(!active())return SamsungCommandResult.SENT_UNCONFIRMED
        return if(NativeTvProbe.probe(target,trust,active)==NativeTvObservation.OFF)SamsungCommandResult.OFF_REPORTED else SamsungCommandResult.SENT_UNCONFIRMED
    }
}

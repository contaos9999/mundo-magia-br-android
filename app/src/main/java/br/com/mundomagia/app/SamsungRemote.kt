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
/** Pairing and power only. No arbitrary key, automatic retry or fallback to cleartext. */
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
    /** The key that the television hands over after the adult chooses Permitir. */
    internal fun accepted(message:JSONObject,name:String):CharArray?{
        val data=message.optJSONObject("data")?:return null
        val given=data.optString("token").toCharArray()
        return given.takeIf{it.size in 1..64&&it.all{c->c in '0'..'9'}&&authorized(message,name,it)}
    }
    /** These televisions have one power key for both ways, so it only goes out right after the television says it is on. */
    internal fun payload(cmd:String="Click")=JSONObject().put("method","ms.remote.control").put("params",JSONObject().put("Cmd",cmd).put("DataOfCmd","KEY_POWER").put("Option","false").put("TypeOfRemote","SendRemoteKey"))
    private fun client(target:NativeTvEndpoint,trust:PinnedTvTrust)=OkHttpClient.Builder().sslSocketFactory(trust.context().socketFactory,trust.manager)
        .certificatePinner(trust.pinner).hostnameVerifier{host,session->trust.exactHost(host,session)}
        .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
        .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build().also{require(target.brand==NativeTvBrand.SAMSUNG)}
    private fun close(client:OkHttpClient){client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}

    /** What the television tells about itself, without any key. */
    internal fun device(target:NativeTvEndpoint,trust:PinnedTvTrust,active:()->Boolean):JSONObject?{
        if(target.brand!=NativeTvBrand.SAMSUNG||!active())return null
        val client=client(target,trust)
        return try{
            val url=HttpUrl.Builder().scheme("https").host(target.ip).port(target.brand.port).addPathSegments("api/v2/").build()
            client.newCall(Request.Builder().url(url).header("Accept","application/json").build()).execute().use{response->
                val source=checkNotNull(response.body).source()
                require(response.code==200&&!source.request(65537)&&active())
                JSONObject(source.readUtf8())
            }
        }catch(_:Exception){null}finally{close(client)}
    }

    /** How to wake it later. */
    internal fun addresses(device:JSONObject)=listOfNotNull(device.optJSONObject("device")?.optString("wifiMac")).filter{WakePacket.build(it)!=null}

    /** One conversation of [seconds] at most. [onConnect] receives the first answer and says whether the conversation goes on. */
    private fun talk(target:NativeTvEndpoint,trust:PinnedTvTrust,token:CharArray?,seconds:Long,active:()->Boolean,dispatch:((()->Boolean)->Boolean),
        watchRevocation:((()->Unit)->AutoCloseable?),onConnect:(WebSocket,JSONObject)->Unit):Boolean{
        val client=client(target,trust)
        val latch=CountDownLatch(1)
        val socket=AtomicReference<WebSocket?>(null)
        val watch=watchRevocation{socket.get()?.cancel();latch.countDown()}
        if(watch==null){close(client);return false}
        val url=HttpUrl.Builder().scheme("https").host(target.ip).port(target.brand.port)
            .addPathSegments("api/v2/channels/samsung.remote.control").addQueryParameter("name",NAME)
            .apply{if(token!=null)addQueryParameter("token",String(token))}.build()
        val listener=object:WebSocketListener(){
            override fun onMessage(webSocket:WebSocket,text:String){
                val message=if(!active()||text.length>65536)null else runCatching{JSONObject(text)}.getOrNull()
                when(message?.optString("event")){
                    "ms.channel.connect"->{
                        try{onConnect(webSocket,message)}finally{if(active())webSocket.close(1000,null) else {webSocket.cancel();latch.countDown()}}
                    }
                    null,"ms.channel.unauthorized","ms.error","ms.channel.timeOut"->{webSocket.cancel();latch.countDown()}
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosing(webSocket:WebSocket,code:Int,reason:String){webSocket.close(1000,null)}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        }
        try{
            if(!dispatch{
                if(!active())false else {
                    socket.set(client.newBuilder().readTimeout(seconds,TimeUnit.SECONDS).build().newWebSocket(Request.Builder().url(url).build(),listener))
                    true
                }
            })return false
            val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(seconds)
            while(active()&&System.nanoTime()<deadline&&!latch.await(100,TimeUnit.MILLISECONDS)){}
        }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        finally{socket.get()?.cancel();watch.close();close(client)}
        return true
    }

    /** The television shows its own question; nothing but the name of the application goes to it. */
    internal fun pair(target:NativeTvEndpoint,trust:PinnedTvTrust,active:()->Boolean,dispatch:((()->Boolean)->Boolean),watchRevocation:((()->Unit)->AutoCloseable?)):CharArray?{
        if(target.brand!=NativeTvBrand.SAMSUNG||!active())return null
        val key=AtomicReference<CharArray?>(null)
        talk(target,trust,null,60,active,dispatch,watchRevocation){_,message->key.set(accepted(message,NAME))}
        return key.get()?.takeIf{active()}
    }

    internal fun off(target:NativeTvEndpoint,trust:PinnedTvTrust,token:CharArray,confirmed:Boolean,
        active:()->Boolean,dispatch:((()->Boolean)->Boolean),watchRevocation:((()->Unit)->AutoCloseable?)):SamsungCommandResult{
        if(target.brand!=NativeTvBrand.SAMSUNG||!confirmed||!active()||token.size !in 1..64||token.any{it !in '0'..'9'})return SamsungCommandResult.BLOCKED
        val device=device(target,trust,active)
        if(device==null||NativeTvProbe.samsungState(device)!=NativeTvObservation.ON||!active())return SamsungCommandResult.NOT_SENT
        // The Frame only goes dark after the key is held; a short press shows its paintings.
        val held=device.optJSONObject("device")?.optString("FrameTVSupport")=="true"
        val attempted=AtomicBoolean(false)
        val talked=talk(target,trust,token,if(held)15 else 8,active,dispatch,watchRevocation){socket,message->
            if(authorized(message,NAME,token)){
                fun key(cmd:String)=dispatch{if(!active())false else {attempted.set(true);socket.send(payload(cmd).toString())}}
                if(!held)key("Click")
                else {
                    var presses=0
                    while(presses<40&&key("Press")){presses++;Thread.sleep(100)}
                    if(presses>0)key("Release")
                }
            }
        }
        if(!talked)return SamsungCommandResult.BLOCKED
        if(!attempted.get())return SamsungCommandResult.NOT_SENT
        // It takes a few seconds to say it is off.
        repeat(4){
            if(!active())return SamsungCommandResult.SENT_UNCONFIRMED
            when(NativeTvProbe.probe(target,trust,active)){
                NativeTvObservation.OFF,NativeTvObservation.STANDBY->return SamsungCommandResult.OFF_REPORTED
                NativeTvObservation.ON->try{Thread.sleep(1500)}catch(_:InterruptedException){Thread.currentThread().interrupt();return SamsungCommandResult.SENT_UNCONFIRMED}
                else->return SamsungCommandResult.SENT_UNCONFIRMED
            }
        }
        return SamsungCommandResult.SENT_UNCONFIRMED
    }
    private val NAME:String=Base64.getEncoder().encodeToString("Mundo Magia BR".toByteArray(Charsets.UTF_8))
}

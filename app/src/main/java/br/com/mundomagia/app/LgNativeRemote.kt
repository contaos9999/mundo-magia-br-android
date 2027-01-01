package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import okhttp3.*
import org.json.JSONObject
import org.json.JSONArray
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

enum class LgResult { BLOCKED, NOT_CONFIRMED, ACTIVE_REPORTED, OFF_REQUEST_ACKNOWLEDGED, OFF_REQUEST_UNCERTAIN }
object LgNativeRemote {
    internal fun scope(off:Boolean)=if(off)ProtectedScope.TV_POWER else ProtectedScope.TV_PAIR
    internal fun registration(key:CharArray):JSONObject{
        val manifest=JSONObject().put("manifestVersion",1).put("appVersion","1.0")
            .put("permissions",JSONArray(listOf("READ_POWER_STATE","CONTROL_POWER","READ_NETWORK_STATE")))
        val payload=JSONObject().put("forcePairing",false).put("pairingType","PROMPT").put("manifest",manifest)
        if(key.isNotEmpty())payload.put("client-key",String(key))
        return JSONObject().put("id","register_0").put("type","register").put("payload",payload)
    }
    internal fun registrationAccepted(m:JSONObject,key:CharArray):Boolean{
        val returned=m.optJSONObject("payload")?.optString("client-key").orEmpty()
        return m.optString("id")=="register_0"&&m.optString("type")=="registered"&&returned.isNotBlank()&&returned.length<=256&&
            returned.none{it.isWhitespace()||it.isISOControl()}&&
            (key.isEmpty()||(key.size==returned.length&&key.indices.all{key[it]==returned[it]}))
    }
    internal fun activeResponse(m:JSONObject):Boolean=m.optString("id")=="state_1"&&m.optString("type")=="response"&&
        m.optJSONObject("payload")?.let{it.optBoolean("returnValue")&&it.optString("state")=="Active"}==true
    /** The cable and the Wi-Fi have their own addresses; the television wakes by the one in use. */
    internal fun addresses(m:JSONObject):List<String>{
        val body=m.optJSONObject("payload")?:return emptyList()
        return listOf("wifiInfo","wiredInfo").mapNotNull{body.optJSONObject(it)?.optString("macAddress")}.filter{WakePacket.build(it)!=null}
    }
    internal fun request(id:String,uri:String)=JSONObject().put("id",id).put("type","request").put("uri",uri)
    internal fun pinnedClient(target: NativeTvEndpoint, trust: PinnedTvTrust): OkHttpClient {
        require(target.brand == NativeTvBrand.LG_WEBOS && PinnedTvTrust.matches(target, trust.certificate))
        val tls = trust.context()
        return OkHttpClient.Builder()
            .sslSocketFactory(tls.socketFactory, trust.manager)
            .certificatePinner(trust.pinner)
            .hostnameVerifier { host, session -> trust.exactHost(host, session) }
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    internal fun run(target:NativeTvEndpoint,trust:PinnedTvTrust,key:CharArray,off:Boolean,consent:Boolean,onRegistered:(CharArray)->Boolean={true},active:()->Boolean,dispatch:((()->Boolean)->Boolean),watchRevocation:((()->Unit)->AutoCloseable?),onAddresses:((List<String>)->Unit)?=null):LgResult{
        if(target.brand!=NativeTvBrand.LG_WEBOS||!consent||!active()||key.size>256||key.any{it.isWhitespace()||it.isISOControl()})return LgResult.BLOCKED
        if(!runCatching{PinnedTvTrust.matches(target,trust.certificate)}.getOrDefault(false))return LgResult.BLOCKED
        val client = pinnedClient(target, trust)
        val outcome=AtomicReference(LgResult.NOT_CONFIRMED);val latch=CountDownLatch(1)
        val deadline=AtomicLong(System.nanoTime()+TimeUnit.SECONDS.toNanos(45))
        fun permitted()=active()&&System.nanoTime()<deadline.get()
        val socket=AtomicReference<WebSocket?>(null)
        val watch=watchRevocation{socket.get()?.cancel();latch.countDown()}
        if(watch==null){client.dispatcher.executorService.shutdown();client.connectionPool.evictAll();return LgResult.BLOCKED}
        val listener=object:WebSocketListener(){
            private var phase=0
            private fun finish(s:WebSocket){s.close(1000,null);latch.countDown()}
            override fun onOpen(webSocket:WebSocket,response:Response){
                if(!dispatch{permitted()&&webSocket.send(registration(key).toString())}){webSocket.cancel();latch.countDown()}
            }
            override fun onMessage(webSocket:WebSocket,text:String){
                if(!permitted()||text.length>65536){webSocket.cancel();latch.countDown();return}
                val m=runCatching{JSONObject(text)}.getOrNull()?:run{webSocket.cancel();latch.countDown();return}
                if(m.optString("type")=="error"){finish(webSocket);return}
                when(phase){
                    0->if(registrationAccepted(m,key)){
                        val registered=m.getJSONObject("payload").getString("client-key").toCharArray()
                        val saved=try{permitted()&&onRegistered(registered)}catch(_:Exception){false}finally{registered.fill('\u0000')}
                        if(!saved||!permitted()){finish(webSocket);return}
                        phase=1
                        val message=request("state_1","ssap://com.webos.service.tvpower/power/getPowerState").toString()
                        if(!dispatch{permitted()&&webSocket.send(message)})finish(webSocket)
                    }
                    1->if(m.optString("id")=="state_1"){
                        if(!activeResponse(m)){finish(webSocket);return}
                        if(!off){
                            outcome.set(LgResult.ACTIVE_REPORTED)
                            // How to wake it later. Without an answer the television still works.
                            phase=3
                            val ask=request("net_3","ssap://com.webos.service.connectionmanager/getinfo").toString()
                            if(onAddresses==null||!dispatch{permitted()&&webSocket.send(ask)}){finish(webSocket);return}
                            deadline.set(System.nanoTime()+TimeUnit.SECONDS.toNanos(4))
                            return
                        }
                        val message=request("off_2","ssap://system/turnOff").toString()
                        val sent=dispatch{
                            if(!permitted())false else {
                                phase=2;outcome.set(LgResult.OFF_REQUEST_UNCERTAIN)
                                webSocket.send(message)
                            }
                        }
                        if(!sent)finish(webSocket)
                    }
                    3->if(m.optString("id")=="net_3"){onAddresses?.invoke(addresses(m));finish(webSocket)}
                    2->if(m.optString("id")=="off_2"&&m.optString("type")=="response"){
                        if(m.optJSONObject("payload")?.optBoolean("returnValue")==true)outcome.set(LgResult.OFF_REQUEST_ACKNOWLEDGED)
                        finish(webSocket)
                    }
                }
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        }
        try{
            if(!dispatch{
                if(!permitted())false else {
                    socket.set(client.newWebSocket(Request.Builder().url("wss://"+target.ip+":3001/").build(),listener))
                    true
                }
            })return LgResult.BLOCKED
            while(permitted()&&!latch.await(100,TimeUnit.MILLISECONDS)){}
        }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        finally{socket.get()?.cancel();watch.close();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
        return outcome.get()
    }
}

package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import okhttp3.*
import org.json.JSONObject
import org.json.JSONArray
import java.net.Proxy
import java.security.cert.X509Certificate
import javax.net.ssl.*
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

enum class LgResult { BLOCKED, NOT_CONFIRMED, ACTIVE_REPORTED, OFF_REQUEST_ACKNOWLEDGED, OFF_REQUEST_UNCERTAIN }
object LgNativeRemote {
    internal fun registration(key:String):JSONObject{
        val manifest=JSONObject().put("manifestVersion",1).put("appVersion","1.0")
            .put("permissions",JSONArray(listOf("READ_POWER_STATE","CONTROL_POWER")))
        val payload=JSONObject().put("forcePairing",false).put("pairingType","PROMPT").put("manifest",manifest)
        if(key.isNotBlank())payload.put("client-key",key)
        return JSONObject().put("id","register_0").put("type","register").put("payload",payload)
    }
    internal fun registrationAccepted(m:JSONObject,key:String):Boolean{
        val returned=m.optJSONObject("payload")?.optString("client-key").orEmpty()
        return m.optString("id")=="register_0"&&m.optString("type")=="registered"&&returned.isNotBlank()&&returned.length<=256&&
            returned.none{it.isWhitespace()||it.isISOControl()}&&(key.isBlank()||key==returned)
    }
    internal fun activeResponse(m:JSONObject):Boolean=m.optString("id")=="state_1"&&m.optString("type")=="response"&&
        m.optJSONObject("payload")?.let{it.optBoolean("returnValue")&&it.optString("state")=="Active"}==true
    internal fun request(id:String,uri:String)=JSONObject().put("id",id).put("type","request").put("uri",uri)
    fun run(target:NativeTvEndpoint,key:CharArray,off:Boolean,pinVerified:Boolean,consent:Boolean,onRegistered:(CharArray)->Boolean={true},active:()->Boolean):LgResult{
        if(target.brand!=NativeTvBrand.LG_WEBOS||!pinVerified||!consent||!active()||key.size>256||key.any{it.isWhitespace()||it.isISOControl()})return LgResult.BLOCKED
        val trust=object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException("client")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                if(chain.isEmpty()||!NativeTvProbe.pinned(target,chain.first()))throw java.security.cert.CertificateException("pin")
            }
        }
        val ssl=SSLContext.getInstance("TLS").apply{init(null,arrayOf<TrustManager>(trust),null)}
        val client=OkHttpClient.Builder().sslSocketFactory(ssl.socketFactory,trust)
            .hostnameVerifier{host,s->runCatching{host==target.ip&&NativeTvProbe.pinned(target,s.peerCertificates.first() as X509Certificate)}.getOrDefault(false)}
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build()
        val outcome=AtomicReference(LgResult.NOT_CONFIRMED);val latch=CountDownLatch(1)
        val secret=String(key)
        val deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(45)
        fun permitted()=active()&&System.nanoTime()<deadline
        val socket=client.newWebSocket(Request.Builder().url("wss://"+target.ip+":3001/").build(),object:WebSocketListener(){
            private var phase=0
            private fun finish(s:WebSocket){s.close(1000,null);latch.countDown()}
            override fun onOpen(s:WebSocket,response:Response){if(!permitted()||!s.send(registration(secret).toString())){s.cancel();latch.countDown()}}
            override fun onMessage(s:WebSocket,text:String){
                if(!permitted()||text.length>65536){s.cancel();latch.countDown();return}
                val m=runCatching{JSONObject(text)}.getOrNull()?:run{s.cancel();latch.countDown();return}
                if(m.optString("type")=="error"){finish(s);return}
                when(phase){
                    0->if(registrationAccepted(m,secret)){
                        val registered=m.getJSONObject("payload").getString("client-key").toCharArray()
                        val saved=try{permitted()&&onRegistered(registered)}catch(_:Exception){false}finally{registered.fill('\u0000')}
                        if(!saved||!permitted()){finish(s);return}
                        phase=1
                        if(!s.send(request("state_1","ssap://com.webos.service.tvpower/power/getPowerState").toString()))finish(s)
                    }
                    1->if(m.optString("id")=="state_1"){
                        if(!activeResponse(m)){finish(s);return}
                        if(!off){outcome.set(LgResult.ACTIVE_REPORTED);finish(s);return}
                        if(!permitted()){finish(s);return}
                        phase=2;outcome.set(LgResult.OFF_REQUEST_UNCERTAIN)
                        if(!s.send(request("off_2","ssap://system/turnOff").toString()))finish(s)
                    }
                    2->if(m.optString("id")=="off_2"&&m.optString("type")=="response"){
                        if(m.optJSONObject("payload")?.optBoolean("returnValue")==true)outcome.set(LgResult.OFF_REQUEST_ACKNOWLEDGED)
                        finish(s)
                    }
                }
            }
            override fun onFailure(s:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosed(s:WebSocket,code:Int,reason:String){latch.countDown()}
        })
        try{
            while(permitted()&&!latch.await(100,TimeUnit.MILLISECONDS)){}
        }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        finally{socket.cancel();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
        return outcome.get()
    }
}

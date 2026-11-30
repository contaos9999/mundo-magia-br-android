package br.com.mundomagia.app

import br.com.mundomagia.domain.LightTarget
import okhttp3.*
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/** Authenticated HA registry lookup; a selected entity is not treated as Matter until platform is confirmed. */
object MatterRegistry {
    fun accepted(message:JSONObject,entity:String,platform:String="matter"):Boolean{
        val result=message.optJSONObject("result")?:return false
        return message.optString("type")=="result"&&message.optInt("id")==1&&message.optBoolean("success")&&
            result.optString("entity_id")==entity&&result.optString("platform")==platform&&result.isNull("disabled_by")&&
            !result.isNull("device_id")&&result.optString("device_id").isNotBlank()
    }
    fun verify(target:LightTarget,token:CharArray,active:()->Boolean):Boolean=verifyEntity(target.base,target.resource,"matter",token,active)
    fun verifyEntity(base:String,entity:String,platform:String,token:CharArray,active:()->Boolean):Boolean{
        if(!active()||platform !in setOf("matter","samsungtv","webostv","androidtv_remote")||br.com.mundomagia.domain.HomeEndpoint.parse(base,entity)?.let{it.base==base&&it.entity==entity}!=true)return false
        val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build()
        val latch=CountDownLatch(1);val verified=AtomicBoolean(false)
        val request=Request.Builder().url(base.replaceFirst("https://","wss://")+"/api/websocket").build()
        val ws=client.newWebSocket(request,object:WebSocketListener(){
            private var phase=0
            override fun onMessage(webSocket:WebSocket,text:String){
                if(!active()||text.length>65536){webSocket.cancel();latch.countDown();return}
                try{
                    val m=JSONObject(text)
                    when{
                        phase==0&&m.optString("type")=="auth_required"->{phase=1;webSocket.send(JSONObject().put("type","auth").put("access_token",String(token)).toString())}
                        phase==1&&m.optString("type")=="auth_ok"->{phase=2;webSocket.send(JSONObject().put("id",1).put("type","config/entity_registry/get").put("entity_id",target.resource).toString())}
                        phase==2&&m.optString("type")=="result"->{verified.set(accepted(m,target.resource));latch.countDown();webSocket.close(1000,null)}
                        else->{latch.countDown();webSocket.cancel()}
                    }
                }catch(_:Exception){webSocket.cancel();latch.countDown()}
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        })
        return try{latch.await(7,TimeUnit.SECONDS)&&active()&&verified.get()}catch(_:InterruptedException){Thread.currentThread().interrupt();false}
        finally{ws.cancel();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
    }
}

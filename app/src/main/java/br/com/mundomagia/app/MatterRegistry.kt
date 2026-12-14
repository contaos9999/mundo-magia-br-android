package br.com.mundomagia.app

import br.com.mundomagia.domain.LightTarget
import okhttp3.*
import org.json.JSONObject
import java.net.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Authenticated HA registry lookup; a selected entity is not treated as Matter until platform is confirmed. */
object MatterRegistry {
    internal fun editorCapabilities(scene:br.com.mundomagia.domain.ResidentialScene):SceneEditorAdapterCapability?{
        if(scene.provider.platform !in setOf("samsungtv","webostv","androidtv_remote")||!scene.valid())return null
        val actions=scene.steps.map{step->
            val ep=br.com.mundomagia.domain.HomeEndpoint.parse(scene.base,step.resource)?:return null
            if(ep.domain!="media_player")return null
            SceneEditorActionCapability(step.resource,step.on,SceneEditorDeviceKind.TV)
        }
        return SceneEditorAdapterCapability(scene.provider,scene.base,actions)
    }
    fun accepted(message:JSONObject,entity:String,platform:String="matter"):Boolean{
        val result=message.optJSONObject("result")?:return false
        return message.optString("type")=="result"&&message.optInt("id")==1&&message.optBoolean("success")&&
            result.optString("entity_id")==entity&&result.optString("platform")==platform&&result.isNull("disabled_by")&&
            !result.isNull("device_id")&&result.optString("device_id").isNotBlank()
    }
    fun verify(target:LightTarget,token:CharArray,active:()->Boolean):Boolean=
        verifyBound(target.base,target.resource,"matter",token,active,null)
    internal fun verify(target:LightTarget,token:CharArray,active:()->Boolean,gate:RequestGate):Boolean=
        verifyBound(target.base,target.resource,"matter",token,active,gate)
    fun verifyEntity(base:String,entity:String,platform:String,token:CharArray,active:()->Boolean):Boolean=
        verifyBound(base,entity,platform,token,active,null)
    internal fun verifyEntity(base:String,entity:String,platform:String,token:CharArray,active:()->Boolean,gate:RequestGate):Boolean=
        verifyBound(base,entity,platform,token,active,gate)
    private fun verifyBound(base:String,entity:String,platform:String,token:CharArray,active:()->Boolean,gate:RequestGate?):Boolean{
        fun permitted()=active()&&(gate?.allowed()?:true)
        fun dispatch(send:()->Boolean)=if(gate!=null)gate.dispatch{permitted()&&send()} else permitted()&&send()
        if(!permitted()||platform !in setOf("matter","samsungtv","webostv","androidtv_remote")||
            br.com.mundomagia.domain.HomeEndpoint.parse(base,entity)?.let{it.base==base&&it.entity==entity}!=true)return false
        val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS).build()
        val latch=CountDownLatch(1);val verified=AtomicBoolean(false)
        val socket=AtomicReference<WebSocket?>(null)
        val watcher=gate?.watch{socket.get()?.cancel();latch.countDown()}
        val request=Request.Builder().url(base.replaceFirst("https://","wss://")+"/api/websocket").build()
        val listener=object:WebSocketListener(){
            private var phase=0
            override fun onMessage(webSocket:WebSocket,text:String){
                if(!permitted()||text.length>65536){webSocket.cancel();latch.countDown();return}
                try{
                    val m=JSONObject(text)
                    val ok=when{
                        phase==0&&m.optString("type")=="auth_required"->{
                            phase=1
                            dispatch{webSocket.send(JSONObject().put("type","auth").put("access_token",String(token)).toString())}
                        }
                        phase==1&&m.optString("type")=="auth_ok"->{
                            phase=2
                            dispatch{webSocket.send(JSONObject().put("id",1).put("type","config/entity_registry/get").put("entity_id",entity).toString())}
                        }
                        phase==2&&m.optString("type")=="result"->{
                            verified.set(permitted()&&accepted(m,entity,platform));latch.countDown();webSocket.close(1000,null);true
                        }
                        else->false
                    }
                    if(!ok){webSocket.cancel();latch.countDown()}
                }catch(_:Exception){webSocket.cancel();latch.countDown()}
            }
            override fun onFailure(webSocket:WebSocket,t:Throwable,response:Response?){latch.countDown()}
            override fun onClosed(webSocket:WebSocket,code:Int,reason:String){latch.countDown()}
        }
        return try{
            if(gate!=null&&watcher==null)return false
            if(!dispatch{socket.set(client.newWebSocket(request,listener));true})return false
            val started=System.nanoTime()
            while(permitted()&&System.nanoTime()-started<TimeUnit.SECONDS.toNanos(7)&&!latch.await(100,TimeUnit.MILLISECONDS)){}
            permitted()&&verified.get()
        }catch(_:InterruptedException){Thread.currentThread().interrupt();false}
        catch(_:Exception){false}
        finally{socket.get()?.cancel();watcher?.close();client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
    }
}

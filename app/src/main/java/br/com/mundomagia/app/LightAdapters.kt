package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import org.json.JSONObject
import java.net.Proxy
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.*
import java.security.SecureRandom

class HaLightAdapter internal constructor(private val transport:HomeAssistantTransport):LightAdapter {
    constructor(token:CharArray,active:()->Boolean):this(HomeAssistantTransport(token,active))
    internal constructor(token:CharArray,active:()->Boolean,gate:RequestGate):this(HomeAssistantTransport(token,active,gate))
    private fun ep(t:LightTarget)=HomeEndpoint.parse(t.base,t.resource)!!
    override fun read(target:LightTarget):Boolean?=when(transport.read(ep(target))){"on"->true;"off"->false;else->null}
    override fun set(target:LightTarget,on:Boolean)=transport.power(ep(target),on)
}
/** Direct CLIP v2. Trust restricted to an independently verified exact leaf certificate, on the configured private IP. No TOFU. */
class HueLightAdapter internal constructor(private val key:CharArray,private val fingerprint:String,
    private val active:()->Boolean,private val gate:RequestGate?):LightAdapter {
    constructor(key:CharArray,fingerprint:String,active:()->Boolean):this(key,fingerprint,active,null)
    internal companion object {
        fun editorCapabilities(scene:ResidentialScene):SceneEditorAdapterCapability? {
            if(scene.provider!=SceneProvider.HUE||!scene.valid())return null
            val actions=scene.steps.map{step->
                LightTarget.parse(LightProvider.PHILIPS_HUE,scene.base,step.resource)?:return null
                SceneEditorActionCapability(step.resource,step.on,SceneEditorDeviceKind.LIGHT)
            }
            return SceneEditorAdapterCapability(scene.provider,scene.base,actions)
        }
    }
    private fun permitted()=active()&&(gate?.allowed()?:true)
    private fun matches(cert:X509Certificate):Boolean{
        cert.checkValidity()
        val digest=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        return MessageDigest.isEqual(digest.toByteArray(),fingerprint.lowercase().toByteArray())
    }
    // Stricter than the platform on purpose: the bridge signs its own certificate, so only the exact one the adult checked is accepted.
    @android.annotation.SuppressLint("CustomX509TrustManager")
    private fun request(t:LightTarget,on:Boolean?):JSONObject?=try{
        require(t.provider==LightProvider.PHILIPS_HUE&&fingerprint.matches(Regex("[0-9a-fA-F]{64}"))&&permitted())
        val endpoint=checkNotNull(HomeEndpoint.parse(t.base,"light.hue"))
        val url=java.net.URI(endpoint.base).host
        val trust=object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException("client")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                if(chain.isEmpty()||!matches(chain[0]))throw java.security.cert.CertificateException("pin")
            }
        }
        val ssl=SSLContext.getInstance("TLS").apply{init(null,arrayOf<TrustManager>(trust),SecureRandom())}
        val once=AtomicBoolean(false)
        val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).connectTimeout(5,TimeUnit.SECONDS).readTimeout(5,TimeUnit.SECONDS)
            .writeTimeout(5,TimeUnit.SECONDS).callTimeout(15,TimeUnit.SECONDS)
            .sslSocketFactory(ssl.socketFactory,trust)
            .hostnameVerifier{host,session->runCatching{host==url&&matches(session.peerCertificates[0] as X509Certificate)}.getOrDefault(false)}
            .addNetworkInterceptor{chain->
                if(!permitted()||!once.compareAndSet(false,true))throw IOException("Request not authorized")
                chain.proceed(chain.request())
            }.build()
        val request=Request.Builder().url(t.base+"/clip/v2/resource/light/"+t.resource)
            .header("hue-application-key",String(key)).header("Accept","application/json").header("Cache-Control","no-store")
            .apply{if(on!=null)put(JSONObject().put("on",JSONObject().put("on",on)).toString().toRequestBody("application/json".toMediaType()))}
            .build()
        val call=client.newCall(request)
        val done=CountDownLatch(1);val result=AtomicReference<JSONObject?>(null)
        val watcher=gate?.watch{call.cancel();done.countDown()}
        try{
            check(gate==null||watcher!=null)
            val callback=object:Callback{
                override fun onFailure(call:Call,e:IOException){done.countDown()}
                override fun onResponse(call:Call,response:Response){
                    try{response.use{r->
                        if(!permitted()||!r.isSuccessful)return
                        val bytes=checkNotNull(r.body).byteStream().use{input->
                            val out=java.io.ByteArrayOutputStream();val buf=ByteArray(4096)
                            while(true){val n=input.read(buf);if(n<0)break;require(out.size()+n<=65536);out.write(buf,0,n)}
                            out.toByteArray()
                        }
                        if(permitted())result.set(JSONObject(bytes.toString(Charsets.UTF_8)).takeIf{it.optJSONArray("errors")?.length()==0})
                    }}catch(_:Exception){}finally{done.countDown()}
                }
            }
            val enqueue={if(!permitted())false else{call.enqueue(callback);true}}
            check(if(gate!=null)gate.dispatch(enqueue) else enqueue())
            while(permitted()&&!done.await(100,TimeUnit.MILLISECONDS)){}
            result.get().takeIf{permitted()}
        }catch(e:InterruptedException){Thread.currentThread().interrupt();null}
        finally{call.cancel();watcher?.close();client.connectionPool.evictAll();client.dispatcher.executorService.shutdown()}
    }catch(_:Exception){null}
    override fun read(target:LightTarget):Boolean?{
        val data=request(target,null)?.optJSONArray("data")?:return null
        val light=data.optJSONObject(0)?.takeIf{data.length()==1&&it.optString("id")==target.resource}?:return null
        return light.optJSONObject("on")?.opt("on") as? Boolean
    }
    override fun set(target:LightTarget,on:Boolean):Boolean{
        val data=request(target,on)?.optJSONArray("data")?:return false
        return (0 until data.length()).any{data.optJSONObject(it)?.optString("rid")==target.resource&&data.optJSONObject(it)?.optString("rtype")=="light"}
    }
}

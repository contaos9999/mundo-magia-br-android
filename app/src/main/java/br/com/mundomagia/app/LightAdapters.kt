package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import org.json.JSONObject
import java.net.Proxy
import java.net.URL
import java.security.MessageDigest
import java.security.cert.X509Certificate
import javax.net.ssl.*
import java.security.SecureRandom

class HaLightAdapter private constructor(private val transport:HomeAssistantTransport):LightAdapter {
    constructor(token:CharArray,active:()->Boolean):this(HomeAssistantTransport(token,active))
    internal constructor(token:CharArray,active:()->Boolean,gate:HomeRequestGate):this(HomeAssistantTransport(token,active,gate))
    private fun ep(t:LightTarget)=HomeEndpoint.parse(t.base,t.resource)!!
    override fun read(target:LightTarget):Boolean?=when(transport.read(ep(target))){"on"->true;"off"->false;else->null}
    override fun set(target:LightTarget,on:Boolean)=transport.power(ep(target),on)
}
/** Direct CLIP v2. Trust restricted to an independently verified exact leaf certificate, on the configured private IP. No TOFU. */
class HueLightAdapter(private val key:CharArray,private val fingerprint:String,private val active:()->Boolean):LightAdapter {
    private fun matches(cert:X509Certificate):Boolean{
        cert.checkValidity()
        val digest=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        return MessageDigest.isEqual(digest.toByteArray(),fingerprint.lowercase().toByteArray())
    }
    private fun request(t:LightTarget,on:Boolean?):JSONObject?=try{
        require(fingerprint.matches(Regex("[0-9a-fA-F]{64}"))&&active())
        val url=URL(t.base+"/clip/v2/resource/light/"+t.resource)
        val trust=object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException("client")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                if(chain.isEmpty()||!matches(chain[0]))throw java.security.cert.CertificateException("pin")
            }
        }
        val ssl=SSLContext.getInstance("TLS").apply{init(null,arrayOf<TrustManager>(trust),SecureRandom())}
        val c=url.openConnection(Proxy.NO_PROXY) as HttpsURLConnection
        try{
            c.sslSocketFactory=ssl.socketFactory
            c.hostnameVerifier=HostnameVerifier{host,session->try{host==url.host&&matches(session.peerCertificates[0] as X509Certificate)}catch(_:Exception){false}}
            c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000;c.useCaches=false
            c.setRequestProperty("hue-application-key",String(key));c.setRequestProperty("Accept","application/json")
            if(on!=null){c.requestMethod="PUT";c.doOutput=true;c.setRequestProperty("Content-Type","application/json");val bytes=JSONObject().put("on",JSONObject().put("on",on)).toString().toByteArray();c.setFixedLengthStreamingMode(bytes.size);check(active());c.outputStream.use{check(active());it.write(bytes)}}
            check(active())
            if(c.responseCode !in 200..299)null else {
                val bytes=c.inputStream.use{input->val out=java.io.ByteArrayOutputStream();val b=ByteArray(4096);while(true){val n=input.read(b);if(n<0)break;require(out.size()+n<=65536);out.write(b,0,n)};out.toByteArray()}
                JSONObject(bytes.toString(Charsets.UTF_8)).takeIf{it.optJSONArray("errors")?.length()==0}
            }
        }finally{c.disconnect()}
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

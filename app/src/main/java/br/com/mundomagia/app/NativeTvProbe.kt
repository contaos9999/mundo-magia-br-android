package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.*
import org.json.JSONObject

/** Read only, explicit private IPv4, externally checked certificate, fixed ports and no redirects. */
object NativeTvProbe {
    internal fun pinned(e:NativeTvEndpoint,cert:X509Certificate):Boolean{
        cert.checkValidity()
        val digest=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        return MessageDigest.isEqual(digest.toByteArray(),e.fingerprint.toByteArray())
    }
    internal fun tls(e:NativeTvEndpoint):SSLContext{
        val trust=object:X509TrustManager{
            override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
            override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){throw java.security.cert.CertificateException("client")}
            override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
                if(chain.isEmpty()||!pinned(e,chain.first()))throw java.security.cert.CertificateException("pin")
            }
        }
        return SSLContext.getInstance("TLS").apply{init(null,arrayOf<TrustManager>(trust),SecureRandom())}
    }
    internal fun samsungState(body:JSONObject):NativeTvObservation{
        val device=body.optJSONObject("device")?:return NativeTvObservation.UNKNOWN
        if(device.optString("type")!="Samsung SmartTV")return NativeTvObservation.UNKNOWN
        return when(device.optString("PowerState").lowercase()){
            "on"->NativeTvObservation.ON;"standby"->NativeTvObservation.STANDBY;"off"->NativeTvObservation.OFF;else->NativeTvObservation.UNKNOWN
        }
    }
    fun probe(e:NativeTvEndpoint,active:()->Boolean):NativeTvObservation=try{
        check(active())
        val ssl=tls(e)
        if(e.brand==NativeTvBrand.SAMSUNG){
            val url=URL("https://"+e.ip+":"+e.brand.port+"/api/v2/")
            val c=url.openConnection(Proxy.NO_PROXY) as HttpsURLConnection
            try{
                c.sslSocketFactory=ssl.socketFactory
                c.hostnameVerifier=HostnameVerifier{host,session->try{host==e.ip&&pinned(e,session.peerCertificates.first() as X509Certificate)}catch(_:Exception){false}}
                c.instanceFollowRedirects=false;c.connectTimeout=5000;c.readTimeout=5000;c.useCaches=false;c.requestMethod="GET";c.setRequestProperty("Accept","application/json")
                check(active())
                if(c.responseCode!=200)NativeTvObservation.UNAVAILABLE else{
                    val raw=c.inputStream.use{input->val out=java.io.ByteArrayOutputStream();val bytes=ByteArray(4096);while(true){check(active());val n=input.read(bytes);if(n<0)break;require(out.size()+n<=65536);out.write(bytes,0,n)};out.toString("UTF-8")}
                    check(active());samsungState(JSONObject(raw))
                }
            }finally{c.disconnect()}
        }else{
            Socket(Proxy.NO_PROXY).use{raw->
                raw.connect(InetSocketAddress(e.ip,e.brand.port),5000);raw.soTimeout=5000
                (ssl.socketFactory.createSocket(raw,e.ip,e.brand.port,true) as SSLSocket).use{s->
                    s.soTimeout=5000;check(active());s.startHandshake();check(active())
                    // TLS pin is transport evidence only. No pairing, device identity claim or power command.
                    NativeTvObservation.TLS_ONLY
                }
            }
        }
    }catch(_:Exception){NativeTvObservation.UNAVAILABLE}
}

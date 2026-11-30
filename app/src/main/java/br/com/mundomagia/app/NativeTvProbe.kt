package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import java.net.*
import java.security.cert.X509Certificate
import javax.net.ssl.*
import okhttp3.*
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Read only, explicit private IPv4 and independently verified imported leaf. */
object NativeTvProbe {
    internal fun pinned(e:NativeTvEndpoint,cert:X509Certificate)=PinnedTvTrust.matches(e,cert)
    internal fun samsungState(body:JSONObject):NativeTvObservation{
        val device=body.optJSONObject("device")?:return NativeTvObservation.UNKNOWN
        if(device.optString("type")!="Samsung SmartTV")return NativeTvObservation.UNKNOWN
        return when(device.optString("PowerState").lowercase()){
            "on"->NativeTvObservation.ON;"standby"->NativeTvObservation.STANDBY;"off"->NativeTvObservation.OFF;else->NativeTvObservation.UNKNOWN
        }
    }
    internal fun probe(e:NativeTvEndpoint,trust:PinnedTvTrust,active:()->Boolean):NativeTvObservation=try{
        check(active()&&pinned(e,trust.certificate))
        val ssl=trust.context()
        if(e.brand==NativeTvBrand.SAMSUNG){
            val client=OkHttpClient.Builder().sslSocketFactory(ssl.socketFactory,trust.manager)
                .certificatePinner(trust.pinner).hostnameVerifier{host,session->trust.exactHost(host,session)}
                .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
                .callTimeout(8,TimeUnit.SECONDS).build()
            try{
                val url=HttpUrl.Builder().scheme("https").host(e.ip).port(e.brand.port).addPathSegments("api/v2/").build()
                check(active())
                client.newCall(Request.Builder().url(url).header("Accept","application/json").get().build()).execute().use{response->
                    if(!active()||response.code!=200)NativeTvObservation.UNAVAILABLE else{
                        val source=checkNotNull(response.body).source()
                        require(!source.request(65537))
                        check(active());samsungState(JSONObject(source.readUtf8()))
                    }
                }
            }finally{client.dispatcher.executorService.shutdown();client.connectionPool.evictAll()}
        }else{
            Socket(Proxy.NO_PROXY).use{raw->
                raw.connect(InetSocketAddress(e.ip,e.brand.port),5000);raw.soTimeout=5000
                (ssl.socketFactory.createSocket(raw,e.ip,e.brand.port,true) as SSLSocket).use{s->
                    s.soTimeout=5000;check(active());s.startHandshake();check(active()&&trust.exactLeaf(s.session))
                    NativeTvObservation.TLS_ONLY
                }
            }
        }
    }catch(_:Exception){NativeTvObservation.UNAVAILABLE}
}

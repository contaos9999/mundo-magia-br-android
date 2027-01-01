package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import org.json.JSONObject
import java.net.Proxy
import java.net.Socket
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.net.SocketFactory
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.tls.HandshakeCertificates
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** Shared boundary for interactive grants and persisted, individually claimed schedules. */
internal interface RequestGate {
    fun allowed():Boolean
    fun dispatch(enqueue:()->Boolean):Boolean
    fun watch(cancel:()->Unit):AutoCloseable?
}

/** A grant-bound cancellation/dispatch adapter for interactive HA requests. */
internal class HomeRequestGate(
    private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant,
    private val scope:ProtectedScope,
    private val target:String,
    private val context:SecurityContext?=authority.securityContext(),
):RequestGate{
    override fun allowed()=authority.decisionForContext(grant,scope,target,context)==PolicyDecision.ALLOW
    override fun dispatch(enqueue:()->Boolean)=authority.dispatchForContext(grant,scope,target,context,enqueue)
    override fun watch(cancel:()->Unit)=authority.watchForContext(grant,scope,target,context,cancel)
}

/** Sanitized measurement; no endpoint, header, body or exception message. */
internal data class HomeRequestTiming(val method:String,val outcome:String,val httpStatus:Int?,val elapsedMs:Long,
    val tcpMs:Long?=null,val tlsMs:Long?=null,val responseHeadersMs:Long?=null)

/** Avoid Nagle buffering of small TLS records/REST commands. This changes only TCP
 * buffering, not DNS, certificate validation, authorization or retry behavior. */
internal object HomeLowLatencySockets:SocketFactory(){
    private val delegate=SocketFactory.getDefault()
    override fun createSocket():Socket=delegate.createSocket().apply{tcpNoDelay=true}
    override fun createSocket(host:String,port:Int):Socket=createSocket().apply{connect(InetSocketAddress(host,port))}
    override fun createSocket(host:String,port:Int,localHost:InetAddress,localPort:Int):Socket=
        createSocket().apply{bind(InetSocketAddress(localHost,localPort));connect(InetSocketAddress(host,port))}
    override fun createSocket(host:InetAddress,port:Int):Socket=createSocket().apply{connect(InetSocketAddress(host,port))}
    override fun createSocket(host:InetAddress,port:Int,localHost:InetAddress,localPort:Int):Socket=
        createSocket().apply{bind(InetSocketAddress(localHost,localPort));connect(InetSocketAddress(host,port))}
}

/** Per-call timing only. Never retain endpoint, certificate, token, body or response. */
private class HomePhaseTrace:EventListener(){
    private var connectAt:Long?=null
    private var secureAt:Long?=null
    private var requestAt:Long?=null
    @Volatile var tcpMs:Long?=null
        private set
    @Volatile var tlsMs:Long?=null
        private set
    @Volatile var responseHeadersMs:Long?=null
        private set
    private fun since(at:Long?)=at?.let{TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-it)}
    override fun connectStart(call:Call,inetSocketAddress:InetSocketAddress,proxy:Proxy){connectAt=System.nanoTime()}
    override fun secureConnectStart(call:Call){tcpMs=since(connectAt);secureAt=System.nanoTime()}
    override fun secureConnectEnd(call:Call,handshake:Handshake?){tlsMs=since(secureAt)}
    override fun requestHeadersStart(call:Call){requestAt=System.nanoTime()}
    override fun responseHeadersEnd(call:Call,response:Response){responseHeadersMs=since(requestAt)}
}

/** Share only the TLS trust configuration and standard provider session context.
 * Templates never dispatch calls, carry a token, use an HTTP cache or acquire a
 * grant. Each transport receives a fresh connection pool and its own gate.
 * Disposable fixture trust identities cannot share a context with production
 * or with a distinct fixture. TLS resumption remains subject to the platform
 * TLS implementation and hostname verification; never a residential permit.
 */
internal object HomeTlsClientTemplates{
    private val production by lazy{OkHttpClient.Builder().build()}
    private val fixtures=java.util.WeakHashMap<HandshakeCertificates,OkHttpClient>()
    private fun template(fixture:HandshakeCertificates?):OkHttpClient{
        if(fixture==null)return production
        return synchronized(fixtures){
            fixtures.getOrPut(fixture){
                OkHttpClient.Builder()
                    .sslSocketFactory(fixture.sslSocketFactory(),fixture.trustManager)
                    .build()
            }
        }
    }
    fun newBuilder(fixture:HandshakeCertificates?):OkHttpClient.Builder=
        template(fixture).newBuilder().connectionPool(ConnectionPool(1,5,TimeUnit.SECONDS))
}

/** Standard TLS and hostname verification; gated dispatch for interactive and scheduled operations. */
class HomeAssistantTransport internal constructor(
    private val token: CharArray,
    private val active: () -> Boolean,
    private val fixtureTls: HandshakeCertificates?,
    private val gate:RequestGate?,
    private val diagnostic: ((HomeRequestTiming)->Unit)? = null,
) : HomeTransport {
    constructor(token: CharArray, active: () -> Boolean) : this(token, active, null,null)
    internal constructor(token:CharArray,active:()->Boolean,gate:RequestGate):this(token,active,null,gate)

    internal companion object {
        fun editorCapabilities(scene:ResidentialScene):SceneEditorAdapterCapability? {
            if(scene.provider !in setOf(SceneProvider.HA,SceneProvider.MATTER_HA)||!scene.valid())return null
            val actions=scene.steps.map{step->
                val endpoint=HomeEndpoint.parse(scene.base,step.resource)?:return null
                if(scene.provider==SceneProvider.MATTER_HA&&endpoint.domain!="light")return null
                SceneEditorActionCapability(step.resource,step.on,if(endpoint.domain=="light")SceneEditorDeviceKind.LIGHT else SceneEditorDeviceKind.TV)
            }
            return SceneEditorAdapterCapability(scene.provider,scene.base,actions)
        }
        // Only execution threads are shared. Calls, credentials, TLS policy and
        // connection pools stay local to each transport and its authority.
        private val requestDispatcher=Dispatcher()
    }
    private fun permitted() = active() && (gate?.allowed() ?: true)

    // A single native Call per request. Register cancellation before atomically
    // enqueuing it with the central grant. No TLS handshake or blocking I/O under
    // the authority monitor. A request already accepted by the OS may take effect.
    private val client by lazy {
        HomeTlsClientTemplates.newBuilder(fixtureTls)
            .dispatcher(requestDispatcher)
            .socketFactory(HomeLowLatencySockets)
            .eventListenerFactory{call->call.request().tag(HomePhaseTrace::class.java)?:EventListener.NONE}
            .proxy(Proxy.NO_PROXY)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            // The template supplies a new pool for this transport/credential.
            // Reuse one idle connection briefly for the read/write/readback chain.
            .addNetworkInterceptor { chain ->
                // Even a server-requested HTTP follow-up (e.g. 503 Retry-After: 0)
                // must never repeat a physical action.
                val once=chain.request().tag(AtomicBoolean::class.java)
                if(!permitted() || once?.compareAndSet(false,true)!=true)throw IOException("Request not authorized")
                chain.proceed(chain.request())
            }
            .build()
    }

    private fun request(endpoint:HomeEndpoint,path:String,body:String?,limit:Int=65536):Pair<Int,String>{
        check(permitted())
        val trace=if(diagnostic!=null)HomePhaseTrace() else null
        val request=Request.Builder().url(endpoint.base+path)
            .tag(HomePhaseTrace::class.java,trace)
            .header("Authorization","Bearer "+String(token))
            .header("Accept","application/json")
            .header("Cache-Control","no-store")
            .tag(AtomicBoolean::class.java,AtomicBoolean(false))
            .apply { if(body!=null)post(body.toRequestBody("application/json".toMediaType())) }
            .build()
        val started=System.nanoTime()
        val outcome=AtomicReference("unconfirmed")
        val call=client.newCall(request)
        val done=CountDownLatch(1)
        val result=AtomicReference<Pair<Int,String>?>(null)
        val watcher=gate?.watch { call.cancel();done.countDown() }
        if(gate!=null&&watcher==null){call.cancel();error("Grant revoked")}
        try {
            val callback=object:Callback{
                override fun onFailure(call:Call,e:IOException){
                    outcome.set(when(e){
                        is java.net.SocketTimeoutException -> "timeout"
                        is javax.net.ssl.SSLException -> "tls"
                        is java.net.ConnectException -> "connect"
                        is java.net.UnknownHostException -> "dns"
                        is java.io.InterruptedIOException -> "interrupted"
                        else -> "io"
                    })
                    done.countDown()
                }
                override fun onResponse(call:Call,response:Response){
                    try{
                        response.use { r ->
                            if(!permitted())return
                            val value=if(!r.isSuccessful||body!=null)"" else {
                                checkNotNull(r.body).byteStream().use { input ->
                                    val buffer=ByteArray(4096);val out=java.io.ByteArrayOutputStream()
                                    while(true){val n=input.read(buffer);if(n<0)break;require(out.size()+n<=limit);out.write(buffer,0,n)}
                                    out.toString("UTF-8")
                                }
                            }
                            if(permitted()){result.set(r.code to value);outcome.set("http")}
                        }
                    }catch(_:Exception){outcome.set("response_invalid") /* No confirmation on invalid or cancelled response. */}
                    finally{done.countDown()}
                }
            }
            val enqueue={if(!permitted())false else {call.enqueue(callback);true}}
            check(if(gate!=null)gate.dispatch(enqueue) else enqueue())
            while(permitted()&&!done.await(100,TimeUnit.MILLISECONDS)){}
            check(permitted())
            return checkNotNull(result.get())
        }catch(e:InterruptedException){Thread.currentThread().interrupt();throw e}
        finally{
            val live=permitted()
            val response=result.get()
            // A completed, closed response can return its socket to this short-lived
            // pool. Revocation/failure always cancels and evicts; never retry a call.
            if(!live||response==null){call.cancel();client.connectionPool.evictAll()}
            watcher?.close()
            val timing=HomeRequestTiming(request.method,if(live)outcome.get() else "revoked",
                response?.first,TimeUnit.NANOSECONDS.toMillis(System.nanoTime()-started),
                trace?.tcpMs,trace?.tlsMs,trace?.responseHeadersMs)
            runCatching{diagnostic?.invoke(timing)}
        }
    }
    private fun statePayload(endpoint: HomeEndpoint): JSONObject? {
        val (code, body) = request(endpoint, endpoint.statePath, null)
        if (code !in 200..299 || !permitted()) return null
        return JSONObject(body).takeIf { it.get("entity_id") == endpoint.entity }
    }

    /** Every lamp of the house with the name its owner gave, or null when the house did not answer. */
    internal fun lights(base: String): List<HouseLamp>? = try {
        val (code, body) = request(checkNotNull(HomeEndpoint.parse(base, "light.probe")), "/api/states", null, 8 * 1024 * 1024)
        if (code !in 200..299 || !permitted()) null else HouseLamp.fromStates(body)
    } catch (_: Exception) { null }

    override fun read(endpoint: HomeEndpoint): String? = try {
        statePayload(endpoint)?.get("state") as? String
    } catch (_: Exception) { null }

    fun readAllowlist(base: String, ids: Set<String>): Map<String, String> {
        require(ids.size in 1..32)
        val endpoints = ids.map { checkNotNull(HomeEndpoint.parse(base, it)) }
        return buildMap {
            for (endpoint in endpoints) {
                check(permitted())
                val state = read(endpoint)
                if (state != null && state !in setOf("unknown", "unavailable")) put(endpoint.entity, state)
            }
            check(permitted())
        }
    }

    private fun tvSupport(row: JSONObject?, on: Boolean): TvPowerSupport {
        val attrs = row?.optJSONObject("attributes")
        val deviceClass = attrs?.opt("device_class") as? String
        val flags = when (val raw = attrs?.opt("supported_features")) {
            is Int -> raw.toLong()
            is Long -> raw
            else -> -1L
        }
        val support = TvPowerCapabilities.support(deviceClass, flags, on)
        val knownState = TvPowerCapabilities.powerState(row?.optString("state").orEmpty()) != null
        return if (support == TvPowerSupport.SUPPORTED && !knownState) TvPowerSupport.UNAVAILABLE else support
    }

    override fun tvPowerSupport(endpoint: HomeEndpoint, on: Boolean): TvPowerSupport = try {
        tvSupport(statePayload(endpoint), on)
    } catch (_: Exception) { TvPowerSupport.UNAVAILABLE }

    fun observePowerForScene(endpoint:HomeEndpoint,on:Boolean):HomeObservation=try{
        val row=statePayload(endpoint)
        val state=row?.get("state") as? String
        if(endpoint.domain=="media_player"){
            when(tvSupport(row,on)){
                TvPowerSupport.UNSUPPORTED->HomeObservation(HomeResult.UNSUPPORTED,null)
                TvPowerSupport.UNAVAILABLE->HomeObservation(HomeResult.UNAVAILABLE,null)
                TvPowerSupport.SUPPORTED->TvPowerCapabilities.powerState(state.orEmpty())?.let{
                    HomeObservation(HomeResult.CONFIRMED,if(it)"on" else "off")
                }?:HomeObservation(HomeResult.UNAVAILABLE,null)
            }
        }else if(state in setOf("on","off"))HomeObservation(HomeResult.CONFIRMED,state)
        else HomeObservation(HomeResult.UNAVAILABLE,null)
    }catch(_:Exception){HomeObservation(HomeResult.UNAVAILABLE,null)}

    fun readPowerForScene(endpoint:HomeEndpoint,on:Boolean):Boolean?=
        observePowerForScene(endpoint,on).let{if(it.result==HomeResult.CONFIRMED)it.state=="on" else null}

    override fun power(endpoint: HomeEndpoint, on: Boolean): Boolean = try {
        if (endpoint.domain == "media_player" && tvPowerSupport(endpoint, on) != TvPowerSupport.SUPPORTED) false
        else request(endpoint, endpoint.powerPath(on), JSONObject().put("entity_id", endpoint.entity).toString()).first in 200..299
    } catch (_: Exception) { false }
}

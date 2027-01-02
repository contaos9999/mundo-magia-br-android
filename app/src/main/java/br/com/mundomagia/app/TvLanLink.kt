package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import java.net.*
import java.io.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** A TV session is confined to its originally selected Wi-Fi network.
 * Tests exercise the transport through an isolated explicit local fixture. */
internal interface TvNetworkGate {
    fun active():Boolean
    fun accepts(peer:InetAddress):Boolean
    fun bind(socket:Socket)
}
internal fun LanWifiScope.tvGate()=object:TvNetworkGate{
    override fun active()=this@tvGate.active()
    override fun accepts(peer:InetAddress)=this@tvGate.peer(peer)
    override fun bind(socket:Socket)=this@tvGate.bind(socket)
}
/** As long as a whole duel; the picture on the television must not end before it. */
internal const val TV_SHOW_MS=1_980_000L
/** Single authenticated, read-only receiver; no discovery, routing, control or background service. */
internal class TvLanSender(private val address:String,private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant?,private val context:SecurityContext?,private val network:TvNetworkGate,private val onStatus:(String)->Unit){
    private val target=protectedActionTarget("tv-lan-send",address)
    private fun permitted()=running.get()&&network.active()&&authority.decisionForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context)==PolicyDecision.ALLOW
    val key=TvWire.randomBytes(16)
    val code=TvWire.keyText(key)
    private val running=AtomicBoolean(false)
    // A stopped or rejected instance can never restart with a wiped pairing key.
    private val used=AtomicBoolean(false)
    private val snapshot=AtomicReference(TvFrame(100,100,0,0))
    @Volatile private var server:ServerSocket?=null
    @Volatile private var peer:Socket?=null
    fun update(frame:TvFrame){if(permitted()||!running.get())snapshot.set(frame)}
    @Synchronized fun start(){
        if(!used.compareAndSet(false,true))return
        if(!authority.beginOnceForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context)){
            stop();onStatus("Sessão encerrada: autorização central recusada.");return
        }
        running.set(true)
        val watch=authority.watchForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context){stop();onStatus("Sessão encerrada: autorização central revogada.")}
        if(watch==null){stop();onStatus("Sessão encerrada: autorização central recusada.");return}
        val watchdog=Thread{
            try{
                while(running.get()){
                    if(!permitted()){
                        if(running.get()){stop();onStatus("Sessão encerrada: rede ou autorização indisponível.")}
                        break
                    }
                    Thread.sleep(100)
                }
            }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        }.apply{isDaemon=true;start()}
        Thread{
            var session:ByteArray?=null
            try{
                val host=TvWire.privateIp(address)?:error("IP")
                val listener=ServerSocket();server=listener;if(!permitted()){listener.close();return@Thread};listener.reuseAddress=false;listener.bind(InetSocketAddress(host,45831),1);listener.soTimeout=180_000
                if(!permitted())return@Thread
                onStatus("Aguardando receptor por até 3 minutos.")
                val socket=listener.accept();peer=socket;listener.close()
                if(!permitted()||!network.accepts(socket.inetAddress)){onStatus("Sessão encerrada: receptor recusado.");return@Thread}
                socket.soTimeout=5000
                val input=DataInputStream(socket.getInputStream());val out=DataOutputStream(socket.getOutputStream())
                val challenge=TvWire.randomBytes(16);check(permitted());out.write(challenge);out.flush()
                val proof=ByteArray(32);input.readFully(proof);check(permitted())
                if(!TvWire.validProof(key,challenge,proof))error("auth")
                session=TvWire.sessionKey(key,challenge);key.fill(0)
                onStatus("Receptor autenticado; somente leitura.")
                var seq=0L;val deadline=android.os.SystemClock.elapsedRealtime()+TV_SHOW_MS
                while(permitted()&&android.os.SystemClock.elapsedRealtime()<deadline){
                    val sealed=TvWire.seal(session,seq++,snapshot.get());check(permitted());out.write(sealed);out.flush();Thread.sleep(250)
                }
                onStatus("Sessão de transmissão encerrada.")
            }catch(_:Exception){if(running.get())onStatus("Receptor indisponível ou autenticação recusada. Jogo local preservado.")}
            finally{session?.fill(0);watch.close();stop();watchdog.interrupt();authority.revoke(grant)}
        }.start()
    }
    @Synchronized fun stop(){used.set(true);running.set(false);key.fill(0);runCatching{peer?.close()};runCatching{server?.close()}}
}
internal class TvLanReceiver(private val address:String,private val key:ByteArray,private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant?,private val context:SecurityContext?,private val network:TvNetworkGate,private val onFrame:(TvFrame)->Unit,private val onStatus:(String)->Unit){
    private val target=protectedActionTarget("tv-lan-receive",address)
    private fun permitted()=running.get()&&network.active()&&authority.decisionForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context)==PolicyDecision.ALLOW
    private val running=AtomicBoolean(false)
    // A stopped or rejected instance can never restart with a wiped pairing key.
    private val used=AtomicBoolean(false)
    @Volatile private var socket:Socket?=null
    @Synchronized fun start(){
        if(!used.compareAndSet(false,true))return
        if(!authority.beginOnceForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context)){
            stop();onStatus("Sessão encerrada: autorização central recusada.");return
        }
        running.set(true)
        val watch=authority.watchForContext(grant,ProtectedScope.TV_LAN_DISPLAY,target,context){stop();onStatus("Sessão encerrada: autorização central revogada.")}
        if(watch==null){stop();onStatus("Sessão encerrada: autorização central recusada.");return}
        val watchdog=Thread{
            try{
                while(running.get()){
                    if(!permitted()){
                        if(running.get()){stop();onStatus("Sessão encerrada: rede ou autorização indisponível.")}
                        break
                    }
                    Thread.sleep(100)
                }
            }catch(_:InterruptedException){Thread.currentThread().interrupt()}
        }.apply{isDaemon=true;start()}
        Thread{
            var session:ByteArray?=null
            try{
                val host=TvWire.privateIp(address)?:error("IP")
                val remote=InetAddress.getByName(host);check(network.accepts(remote))
                val s=Socket(Proxy.NO_PROXY);socket=s;if(!permitted()){s.close();return@Thread};network.bind(s);check(permitted()&&network.accepts(remote));s.connect(InetSocketAddress(remote,45831),5000);s.soTimeout=5000
                val input=DataInputStream(s.getInputStream());val out=DataOutputStream(s.getOutputStream())
                val c=ByteArray(16);input.readFully(c);check(permitted());out.write(TvWire.proof(key,c));out.flush()
                session=TvWire.sessionKey(key,c);key.fill(0)
                var seq=0L;val deadline=android.os.SystemClock.elapsedRealtime()+TV_SHOW_MS
                while(permitted()&&android.os.SystemClock.elapsedRealtime()<deadline){
                    val b=ByteArray(TvWire.FRAME_BYTES);input.readFully(b)
                    val frame=TvWire.open(session,seq++,b);check(permitted());if(seq==1L)onStatus("Sessão autenticada.")
                    if(permitted())onFrame(frame)
                }
                if(running.get())onStatus("Sessão encerrada.")
            }catch(_:Exception){if(running.get())onStatus("Transmissão encerrada ou não autenticada.")}
            finally{session?.fill(0);watch.close();stop();watchdog.interrupt();authority.revoke(grant)}
        }.start()
    }
    @Synchronized fun stop(){used.set(true);running.set(false);key.fill(0);runCatching{socket?.close()}}
}

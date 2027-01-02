package br.com.mundomagia.app

import br.com.mundomagia.domain.*
import okhttp3.tls.HeldCertificate
import okhttp3.tls.HandshakeCertificates
import java.net.*
import java.io.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.*
import javax.net.ssl.*

internal class LanDuelInvite(val host:String,val port:Int,val certificate:X509Certificate,val secret:ByteArray){
    override fun toString()="LanDuelInvite(redacted)"
    fun encode()="MMB-LAN3|"+host+"|"+port+"|"+Base64.getUrlEncoder().withoutPadding().encodeToString(certificate.encoded)+"|"+TvWire.keyText(secret)
    companion object{
        const val PORT=45832
        fun parse(raw:String,fixture:Boolean=false):LanDuelInvite?=runCatching{
            require(raw.length in 100..4096)
            val parts=raw.trim().split("|");require(parts.size==5&&parts[0]=="MMB-LAN3")
            val host=parts[1];require(TvWire.privateIp(host)==host||(fixture&&host=="127.0.0.1"))
            val port=parts[2].toInt();require(port==PORT||(fixture&&port in 1024..65535))
            require(parts[3].matches(Regex("[A-Za-z0-9_-]{100,3000}"))&&parts[4].matches(Regex("[a-f0-9]{64}")))
            val der=Base64.getUrlDecoder().decode(parts[3])
            val cert=CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(der)) as X509Certificate
            require(cert.encoded.contentEquals(der))
            cert.checkValidity()
            require(cert.notAfter.time-cert.notBefore.time<=900000L)
            require(cert.subjectAlternativeNames.orEmpty().any{it.size>=2&&it[0]==7&&it[1]==host})
            LanDuelInvite(host,port,cert,parts[4].chunked(2).map{it.toInt(16).toByte()}.toByteArray())
        }.getOrNull()
    }
}

/** Test fixtures may shorten, never extend, the production phase limits. */
internal data class LanDuelLimits(
    val inviteMs:Long=120000, val handshakeMs:Long=8000, val gameMs:Long=GAME_MS, val turnMs:Long=TURN_MS
){
    init{require(inviteMs in 1..120000&&handshakeMs in 1..8000&&gameMs in 1..GAME_MS&&turnMs in 1..TURN_MS)}
    companion object{const val GAME_MS=1_800_000L;const val TURN_MS=180_000L}
}

/** Production LAN transport consumes the original versioned context and the exact
 * session grant. Its independent watchdog closes sockets on invalidation. */
internal class LanDuelSecurity(
    private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant?,
    private val profile:String,
    private val target:String,
    private val context:SecurityContext?,
    private val network:()->Boolean,
){
    fun allowed()=context?.profileId==profile&&
        authority.decisionForContext(grant,ProtectedScope.LAN_DUEL,target,context)==PolicyDecision.ALLOW&&network()
}
internal class LanDuelLink(private val role:Int,private val active:()->Boolean,private val onState:(DuelState)->Unit,private val onStatus:(String)->Unit,
    private val limits:LanDuelLimits=LanDuelLimits(),private val rank:LanRankingVault?=null,
    private val onPresentation:(DuelState,DuelMove?)->Unit={_,_->},private val onFinalPresentation:(DuelState)->Unit={}){

    constructor(role:Int,security:LanDuelSecurity,onState:(DuelState)->Unit,onStatus:(String)->Unit,rank:LanRankingVault?=null,
        onPresentation:(DuelState,DuelMove?)->Unit={_,_->},onFinalPresentation:(DuelState)->Unit={}):
        this(role,security::allowed,onState,onStatus,rank=rank,onPresentation=onPresentation,onFinalPresentation=onFinalPresentation)

    init{require(role in 0..1)}
    private val running=AtomicBoolean(false)
    private val used=AtomicBoolean(false)
    private val snapshot=AtomicReference<DuelState?>(null)
    private val submitted=AtomicInteger(-1)
    private data class QueuedMove(val turn:Int,val move:DuelMove,val stillAllowed:()->Boolean)
    private val moves=ArrayBlockingQueue<QueuedMove>(1)
    private val listener=AtomicReference<SSLServerSocket?>(null)
    private val socket=AtomicReference<Socket?>(null)
    private fun now()=android.os.SystemClock.elapsedRealtime()
    private val phaseDeadline=AtomicLong(Long.MAX_VALUE)
    private fun permitted()=running.get()&&now()<phaseDeadline.get()&&active()
    fun networkAvailable()=active()
    @Synchronized private fun armDeadline(deadline:Long){
        check(permitted()&&deadline>now())
        phaseDeadline.set(deadline)
    }
    @Synchronized private fun closeTransport(){
        runCatching{listener.getAndSet(null)?.close()}
        runCatching{socket.getAndSet(null)?.close()}
        moves.clear()
    }
    @Synchronized private fun bindListener(server:SSLServerSocket,local:InetAddress,port:Int){
        if(!permitted()){server.close();error("session closed")}
        listener.set(server)
        server.reuseAddress=false
        server.bind(InetSocketAddress(local,port),1)
    }
    @Synchronized private fun installSocket(next:Socket){
        if(!permitted()){next.close();error("session closed")}
        socket.set(next)
    }
    // Serialize short, bounded accept calls with listener closure. On Android a
    // blocked native accept can briefly retain the listening endpoint after close.
    // Stop sets running=false before taking this monitor, so no new accept starts.
    // Never hold the monitor for TLS negotiation, game I/O or the full invite timeout.
    private fun acceptPeer(server:SSLServerSocket):SSLSocket {
        while(true){
            val peer=synchronized(this){
                check(permitted() && listener.get()===server)
                val remaining=phaseDeadline.get()-now()
                check(remaining>0)
                server.soTimeout=minOf(100L,remaining).toInt()
                val accepted=try{server.accept() as SSLSocket}catch(_:SocketTimeoutException){null}
                if(accepted!=null){
                    try{
                        check(permitted())
                        socket.set(accepted)
                        server.close()
                        listener.set(null)
                    }catch(e:Exception){
                        runCatching{accepted.close()}
                        throw e
                    }
                }
                accepted
            }
            if(peer!=null)return peer
            // Release the monitor between polls for stop/watchdog.
            Thread.yield()
        }
    }
    fun stop(){
        running.set(false)
        closeTransport()
    }
    // Independent of the Compose screen: socket timeouts alone are inactivity limits,
    // not absolute limits (a peer may send one byte at a time).
    private fun watch(){
        try{
            while(running.get()){
                val reason=synchronized(this){
                    val failure=when{
                        !runCatching{active()}.getOrDefault(false)->"Partida encerrada: rede Wi-Fi indisponível."
                        now()>=phaseDeadline.get()->"Partida encerrada: prazo da sessão excedido."
                        else->null
                    }
                    failure?.takeIf{running.compareAndSet(true,false)}
                }
                if(reason!=null){closeTransport();onStatus(reason);return}
                Thread.sleep(100)
            }
        }catch(_:InterruptedException){Thread.currentThread().interrupt()}
    }
    fun submit(move:DuelMove):Boolean = submit(move,null){true}

    fun submitPhysical(move:DuelMove,turn:Int,stillAllowed:()->Boolean):Boolean = submit(move,turn,stillAllowed)

    private fun submit(move:DuelMove,expectedTurn:Int?,stillAllowed:()->Boolean):Boolean{
        val state=snapshot.get()?:return false
        if(!permitted()||!stillAllowed()||state.outcome!=null||state.turn%2!=role||
            (expectedTurn!=null&&expectedTurn!=state.turn))return false
        while(true){
            val old=submitted.get()
            if(old>=state.turn)return false
            if(submitted.compareAndSet(old,state.turn)){
                if(permitted()&&stillAllowed()&&moves.offer(QueuedMove(state.turn,move,stillAllowed)))return true
                submitted.compareAndSet(state.turn,old)
                return false
            }
        }
    }
    private fun publish(state:DuelState,move:DuelMove?=null){
        check(permitted());snapshot.set(state);onState(state)
        // Presentation is advisory only; failures must never change the game or its transport.
        runCatching{onPresentation(state,move)}
    }
    private fun start(work:()->Unit){
        require(used.compareAndSet(false,true));running.set(true)
        val watchdog=Thread({watch()},"mmb-lan-watch").apply{isDaemon=true;start()}
        Thread({
            try{work()}
            catch(_:Exception){
                // The accept poll may observe network loss before the watchdog.
                // Preserve the specific reason and close before publishing it.
                if(running.getAndSet(false)){
                    val reason=when{
                        !runCatching{active()}.getOrDefault(false)->"Partida encerrada: rede Wi-Fi indisponível."
                        now()>=phaseDeadline.get()->"Partida encerrada: prazo da sessão excedido."
                        else->"Partida encerrada ou autenticação recusada; sem retomada automática."
                    }
                    closeTransport()
                    onStatus(reason)
                }
            }
            finally{stop();watchdog.interrupt()}
        },"mmb-lan-duel").start()
    }
    fun host(address:String,port:Int=LanDuelInvite.PORT,peerAllowed:(InetAddress)->Boolean,onInvite:(String)->Unit){
        require(role==0)
        start{
            check(permitted())
            require(TvWire.privateIp(address)==address||(port==0&&address=="127.0.0.1"))
            val local=InetAddress.getByName(address)
            val held=HeldCertificate.Builder().commonName("Mundo Magia LAN temporário").ecdsa256().addSubjectAlternativeName(address)
                .duration(10,TimeUnit.MINUTES).build()
            val secret=ByteArray(32).also(SecureRandom()::nextBytes)
            try{
                val server=HandshakeCertificates.Builder().heldCertificate(held).build().sslContext().serverSocketFactory.createServerSocket() as SSLServerSocket
                bindListener(server,local,port)
                server.enabledProtocols=server.supportedProtocols.filter{it=="TLSv1.2"||it=="TLSv1.3"}.toTypedArray()
                check(permitted())
                armDeadline(now()+limits.inviteMs)
                onInvite(LanDuelInvite(address,server.localPort,held.certificate,secret).encode())
                onStatus("Aguardando um convidado por até dois minutos.")
                val peer=acceptPeer(server)
                check(permitted()&&peerAllowed(peer.inetAddress))
                armDeadline(now()+limits.handshakeMs)
                peer.soTimeout=limits.handshakeMs.toInt();peer.startHandshake();check(permitted())
                val input=DataInputStream(peer.inputStream);val out=DataOutputStream(peer.outputStream)
                val supplied=ByteArray(32)
                try{input.readFully(supplied);check(MessageDigest.isEqual(secret,supplied)&&permitted())}finally{supplied.fill(0);secret.fill(0)}
                peer.soTimeout=limits.turnMs.toInt()
                onStatus("Convidado autenticado. Cada jogada tem até três minutos.")
                playHost(input,out)
            }finally{secret.fill(0)}
        }
    }
    fun guest(invite:LanDuelInvite,bind:(Socket)->Unit){
        require(role==1)
        start{
            try{
                armDeadline(now()+5000)
                val raw=Socket(Proxy.NO_PROXY);installSocket(raw);check(permitted());bind(raw)
                raw.connect(InetSocketAddress(invite.host,invite.port),5000);raw.soTimeout=limits.handshakeMs.toInt()
                armDeadline(now()+limits.handshakeMs)
                val tls=HandshakeCertificates.Builder().addTrustedCertificate(invite.certificate).build().sslSocketFactory()
                    .createSocket(raw,invite.host,invite.port,true) as SSLSocket
                installSocket(tls);check(permitted())
                tls.enabledProtocols=tls.supportedProtocols.filter{it=="TLSv1.2"||it=="TLSv1.3"}.toTypedArray()
                tls.sslParameters=tls.sslParameters.apply{endpointIdentificationAlgorithm="HTTPS"}
                tls.startHandshake()
                check(permitted()&&MessageDigest.isEqual(tls.session.peerCertificates.first().encoded,invite.certificate.encoded))
                val input=DataInputStream(tls.inputStream);val out=DataOutputStream(tls.outputStream)
                out.write(invite.secret);out.flush();invite.secret.fill(0)
                tls.soTimeout=limits.turnMs.toInt()
                playGuest(input,out)
            }finally{invite.secret.fill(0)}
        }
    }
    private fun nextMove(deadline:Long,turn:Int):QueuedMove{
        val turnDeadline=minOf(deadline,phaseDeadline.get())
        while(permitted()&&now()<turnDeadline){
            val pending=moves.poll(250,TimeUnit.MILLISECONDS)?:continue
            check(permitted()&&pending.turn==turn)
            if(pending.stillAllowed())return pending
            submitted.compareAndSet(turn,turn-1)
        }
        error("turn expired")
    }
    private data class RankSession(val hostNonce:String,val guestNonce:String,val firstKey:String,val secondKey:String)
    private fun writeRankText(out:DataOutputStream,value:String,max:Int=512){
        check(permitted()&&value.length in 1..max&&value.all{it.code in 33..126})
        val bytes=value.toByteArray(Charsets.US_ASCII);out.writeShort(bytes.size);out.write(bytes);out.flush()
    }
    private fun readRankText(input:DataInputStream,max:Int=512):String{
        val count=input.readUnsignedShort();check(permitted()&&count in 1..max)
        val bytes=ByteArray(count);input.readFully(bytes);check(permitted()&&bytes.all{it.toInt() in 33..126})
        return bytes.toString(Charsets.US_ASCII)
    }
    private fun sendHistory(out:DataOutputStream,vault:LanRankingVault,peer:String){
        val records=vault.exportFor(peer,::permitted)
        check(permitted()&&records.size<=LanRankingVault.MAX)
        out.writeShort(records.size);out.flush()
        records.forEach{writeRankText(out,it,2048)}
    }
    private fun receiveHistory(input:DataInputStream,vault:LanRankingVault,peer:String){
        val count=input.readUnsignedShort();check(permitted()&&count<=LanRankingVault.MAX)
        val batch=List(count){readRankText(input,2048)}
        check(vault.mergeFrom(peer,batch,::permitted)&&permitted())
    }
    private fun rankStart(input:DataInputStream,out:DataOutputStream):RankSession?{
        // Fixture-only unranked mode is explicit; a ranked participant refuses downgrade.
        check(permitted());out.writeBoolean(rank!=null);out.flush()
        check(input.readBoolean()==(rank!=null)&&permitted())
        val vault=rank?:return null
        val own=vault.publicKey();val nonce=UUID.randomUUID().toString()
        writeRankText(out,nonce);writeRankText(out,own)
        val otherNonce=readRankText(input);val other=readRankText(input)
        require(UUID.fromString(otherNonce).toString()==otherNonce&&otherNonce!=nonce&&own!=other)
        LanMatchProof.publicKey(other)
        val session=if(role==0)RankSession(nonce,otherNonce,own,other) else RankSession(otherNonce,nonce,other,own)
        // Prove possession of the persistent key before exposing previous receipts.
        val mine=vault.signChallenge(session.hostNonce,session.guestNonce,session.firstKey,session.secondKey,role,::permitted)
        writeRankText(out,mine)
        val signature=readRankText(input)
        check(LanMatchProof.verify(other,LanRankingVault.sessionChallenge(session.hostNonce,session.guestNonce,session.firstKey,session.secondKey,1-role),signature)&&permitted())
        // Sequential send/receive prevents a full socket buffer from deadlocking both peers.
        if(role==0){sendHistory(out,vault,other);receiveHistory(input,vault,other)}
        else{receiveHistory(input,vault,other);sendHistory(out,vault,other)}
        return session
    }
    private fun rankFinish(input:DataInputStream,out:DataOutputStream,session:RankSession?,moves:List<DuelMove>,state:DuelState):String{
        if(session==null)return "Duelo concluído. Resultado de sessão, sem ranking."
        check(permitted())
        val vault=checkNotNull(rank)
        val unsigned=LanMatchProof(session.hostNonce,session.guestNonce,session.firstKey,session.secondKey,moves.toList(),"","")
        check(unsigned.outcome()==state.outcome&&state.outcome!=null)
        val own=vault.sign(unsigned,::permitted)
        writeRankText(out,own)
        val other=readRankText(input)
        val proof=if(role==0)unsigned.copy(firstSignature=own,secondSignature=other)
            else unsigned.copy(firstSignature=other,secondSignature=own)
        check(proof.verified()&&permitted())
        return if(vault.record(proof,::permitted))"Duelo concluído. Resultado assinado pelos dois aparelhos e salvo neste perfil."
            else "Duelo concluído. Resultado não salvo; ranking local indisponível."
    }
    private fun game()=VirtualDuel(UUID.randomUUID().toString(),"first","second",now())
    private fun apply(game:VirtualDuel,move:DuelMove){
        val t=now()
        check(permitted()&&game.play(DuelEvent(UUID.randomUUID().toString(),game.matchId,game.actor(),game.state.turn,move,Source.SIMULATED,Context.GAME,t),t))
    }
    private fun stateBytes(state:DuelState,move:DuelMove?)=byteArrayOf(
        state.turn.toByte(),state.first.life.toByte(),state.second.life.toByte(),
        ((if(state.first.shield)1 else 0)+(if(state.second.shield)2 else 0)).toByte(),
        (state.outcome?.let{it.ordinal+1}?:0).toByte(),(move?.ordinal?:255).toByte()
    )
    private fun send(out:DataOutputStream,state:DuelState,move:DuelMove?){
        check(permitted());out.write(stateBytes(state,move));out.flush();publish(state,move)
    }
    private fun receive(input:DataInputStream):ByteArray{
        val bytes=ByteArray(6);input.readFully(bytes);check(permitted());return bytes
    }
    private fun playHost(input:DataInputStream,out:DataOutputStream){
        val game=game();val deadline=now()+limits.gameMs
        armDeadline(minOf(deadline,now()+limits.turnMs))
        val ranked=rankStart(input,out);val transcript=mutableListOf<DuelMove>()
        send(out,game.state,null)
        while(permitted()&&game.state.outcome==null&&now()<deadline){
            armDeadline(minOf(deadline,now()+limits.turnMs))
            val turn=game.state.turn
            val local=if(turn%2==0)nextMove(deadline,turn)else null
            val move=local?.move?:run{
                val wireTurn=input.readUnsignedByte();val ordinal=input.readUnsignedByte()
                require(wireTurn==turn&&ordinal in DuelMove.entries.indices)
                DuelMove.entries[ordinal]
            }
            check(now()<deadline&&(local?.stillAllowed()?:true));apply(game,move);transcript.add(move);send(out,game.state,move)
        }
        if(game.state.outcome!=null){
            val message=rankFinish(input,out,ranked,transcript,game.state)
            if(permitted())runCatching{onFinalPresentation(game.state)}
            onStatus(message)
        }
        else if(running.get())onStatus("Partida encerrada por tempo ou indisponibilidade da rede.")
    }
    private fun playGuest(input:DataInputStream,out:DataOutputStream){
        val game=game();val deadline=now()+limits.gameMs
        armDeadline(minOf(deadline,now()+limits.turnMs))
        val ranked=rankStart(input,out);val transcript=mutableListOf<DuelMove>()
        check(receive(input).contentEquals(stateBytes(game.state,null)))
        publish(game.state);onStatus("Anfitrião e convite autenticados. Cada jogada tem até três minutos.")
        while(permitted()&&game.state.outcome==null&&now()<deadline){
            armDeadline(minOf(deadline,now()+limits.turnMs))
            val pending=if(game.state.turn%2==1){
                val pending=nextMove(deadline,game.state.turn);check(permitted()&&pending.stillAllowed())
                out.writeByte(game.state.turn);out.writeByte(pending.move.ordinal);out.flush();pending.move
            }else null
            val frame=receive(input);val ordinal=frame[5].toInt() and 255
            require(ordinal in DuelMove.entries.indices&&now()<deadline)
            val move=DuelMove.entries[ordinal];require(pending==null||pending==move)
            apply(game,move)
            // Both clients independently reproduce the real local engine.
            require(frame.contentEquals(stateBytes(game.state,move)))
            transcript.add(move);publish(game.state,move)
        }
        if(game.state.outcome!=null){
            val message=rankFinish(input,out,ranked,transcript,game.state)
            if(permitted())runCatching{onFinalPresentation(game.state)}
            onStatus(message)
        }
        else if(running.get())onStatus("Partida encerrada por tempo ou indisponibilidade da rede.")
    }
}

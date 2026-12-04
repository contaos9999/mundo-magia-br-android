package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.security.KeyStore
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.net.Proxy
import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class RemoteRoomIntegrationTest{
    private fun remoteContractFixture(policy:Boolean){
        val assets=InstrumentationRegistry.getInstrumentation().context.assets
        val cert=assets.open("mmb-room-fixture.pem").use{CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate}
        val key=assets.open("mmb-room-fixture-key.txt").bufferedReader().use{it.readText().trim()}
        val tls=HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        val calls=AtomicInteger()
        val http=OkHttpClient.Builder().sslSocketFactory(tls.sslSocketFactory(),tls.trustManager)
            .proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(8,TimeUnit.SECONDS)
            .addInterceptor{chain->calls.incrementAndGet();chain.proceed(chain.request())}.build()
        val base=checkNotNull(PrivateRoomClient.endpoint("https://10.0.2.2:8443/"))
        val central=ProtectedSessionAuthority{android.os.SystemClock.elapsedRealtime()}
        central.bindProfile("remote-fixture")
        val scope=ProtectedScope.REMOTE_ROOM
        val bound=protectedActionTarget(base.toString(),"","unranked")
        fun gate(g:ProtectedSessionAuthority.Grant,c:SecurityContext?)=RemoteRoomGate(central,g,scope,base,null,null,c)
        try{
            if(policy){
                val wrong=checkNotNull(central.issue(central.generation(),ProtectedScope.TV_POWER,bound,true,true))
                assertTrue(runCatching{PrivateRoomTransport(http,gate(wrong,central.securityContext())).connect(base,key,null){true}}.isFailure)
                central.revoke(wrong)
                val wrongTarget=checkNotNull(central.issue(central.generation(),scope,"wrong-target",true,true))
                assertTrue(runCatching{PrivateRoomTransport(http,gate(wrongTarget,central.securityContext())).connect(base,key,null){true}}.isFailure)
                central.revoke(wrongTarget)
            }
            val g=checkNotNull(central.issue(central.generation(),scope,bound,true,true))
            val live=central.securityContext()
            for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                assertTrue(runCatching{PrivateRoomTransport(http,gate(g,bad)).connect(base,key,null){true}}.isFailure)
            }
            assertEquals(0,calls.get())
            val transport=PrivateRoomTransport(http,gate(g,live))
            val room=transport.connect(base,key,null){true}
            assertFalse(transport.state(room,null,null){true}.joined)
            val before=calls.get()
            assertEquals(2,before)
            val forged=PrivateRoom(base,"0".repeat(64),room.token,room.role,null)
            assertTrue(runCatching{transport.state(forged,null,null){true}}.isFailure)
            assertTrue(runCatching{transport.connect(base,key,null){true}}.isFailure)
            assertEquals(before,calls.get())
            assertTrue(transport.leave(room){true})
            val after=calls.get()
            if(policy)central.revoke(g) else central.bindProfile("other")
            assertTrue(runCatching{transport.state(room,null,null){true}}.isFailure)
            assertTrue(runCatching{PrivateRoomTransport(http,gate(g,live)).connect(base,key,null){true}}.isFailure)
            assertEquals(after,calls.get())
        }finally{central.revokeAll();http.connectionPool.evictAll();http.dispatcher.executorService.shutdown()}
    }

    @Test fun m23RemotePolicyRejectsWrongScopeAndRoomWithActualServer(){remoteContractFixture(true)}
    @Test fun m23RemoteSecurityContextRejectsOldMissingInvalidAndRevokedVersionsWithActualServer(){remoteContractFixture(false)}

    @Test fun twoRealAndroidClientsAndPythonServerAgreeWithLocalDuelAndRejectReplay(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val assets=InstrumentationRegistry.getInstrumentation().context.assets
        val cert=assets.open("mmb-room-fixture.pem").use{CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate}
        val key=assets.open("mmb-room-fixture-key.txt").bufferedReader().use{it.readText().trim()}
        val (hostMember, guestMember) = assets.open("mmb-league-fixture.txt").bufferedReader().use { it.readLines() }
        val tls=HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        fun clientBuilder() = OkHttpClient.Builder()
            .sslSocketFactory(tls.sslSocketFactory(), tls.trustManager).proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(8, TimeUnit.SECONDS)
        fun fixtureGate():RequestGate{
            val a=ProtectedSessionAuthority{100L}
            val access=ProtectedScope.REMOTE_ROOM
            val target=protectedActionTarget("isolated-room-fixture")
            val g=checkNotNull(a.issue(a.generation(),access,target,true,true))
            return HomeRequestGate(a,g,access,target)
        }
        fun client() = PrivateRoomTransport(clientBuilder().build(),fixtureGate())
        val base=checkNotNull(PrivateRoomClient.endpoint("https://10.0.2.2:8443/"))
        assertNull(PrivateRoomClient.endpoint("http://10.0.2.2:8443/"))
        val hostClient=client();val guestClient=client()
        val a="room-test-"+UUID.randomUUID();val b="room-test-"+UUID.randomUUID()
        val hostVault=ParentPinVault(ctx,a);val guestVault=ParentPinVault(ctx,b)
        try{
            assertTrue(hostVault.enroll("123456".toCharArray(),"123456".toCharArray()))
            assertTrue(guestVault.enroll("654321".toCharArray(),"654321".toCharArray()))
            assertTrue(runCatching{PrivateRoomAuthorization.connect(hostVault,"999999".toCharArray(),base,key,null,{true},hostClient)}.isFailure)
            assertEquals(RoomStanding(0, 0, null), hostClient.standing(base, hostMember) { true })
            assertTrue(runCatching { hostClient.standing(base, key) { true } }.isFailure)
            val host=PrivateRoomAuthorization.connect(hostVault,"123456".toCharArray(),base,key,null,{true},hostClient,hostMember)
            assertFalse(hostClient.state(host,null,null){true}.joined)
            val other = hostClient.connect(base, key, null) { true }
            val otherWithHostToken = PrivateRoom(base, other.room, host.token, host.role, null)
            assertTrue(runCatching { hostClient.state(otherWithHostToken, null, null) { true } }.isFailure)
            assertFalse(hostClient.state(other, null, null) { true }.joined)
            assertTrue(hostClient.leave(other) { true })
            assertTrue(runCatching{PrivateRoomAuthorization.connect(guestVault,"654321".toCharArray(),base,"0".repeat(64),host.room,{true},guestClient)}.isFailure)
            val guest=PrivateRoomAuthorization.connect(guestVault,"654321".toCharArray(),base,checkNotNull(host.invite),host.room,{true},guestClient,guestMember)
            assertTrue(runCatching{guestClient.connect(base,checkNotNull(host.invite),host.room){true}}.isFailure)
            val central=ProtectedSessionAuthority{android.os.SystemClock.elapsedRealtime()}
            val access=ProtectedScope.REMOTE_ROOM
            val bound=protectedActionTarget(base.toString(),host.room,"fixture")
            val g=checkNotNull(central.issue(central.generation(),access,bound,true,true))
            val gate=HomeRequestGate(central,g,access,bound)
            assertTrue(runCatching{PrivateRoomClient.state(host,null,null,gate){true}}.isFailure) // system TLS must reject fixture root
            val guarded=PrivateRoomTransport(clientBuilder().build(),gate)
            assertTrue(guarded.state(host,null,null){true}.joined)
            central.revoke(g)
            assertTrue(runCatching{guarded.state(host,null,null){true}}.isFailure)
            var recoveredState: PrivateRoomState? = null
            val movePosts = AtomicInteger()
            val disconnectedClient = PrivateRoomTransport(clientBuilder().addInterceptor { chain ->
                val response = chain.proceed(chain.request())
                if (chain.request().url.encodedPath == "/v1/move") {
                    movePosts.incrementAndGet()
                    response.use { assertEquals(200, it.code) }
                    throw IOException("Fixture drops the response after the server accepts the move")
                }
                response
            }.build(),fixtureGate())
            val local=VirtualDuel("lab","host","guest",1000)
            val moves=listOf(DuelMove.DEFEND,DuelMove.ATTACK,DuelMove.REST,DuelMove.ATTACK,DuelMove.ATTACK,DuelMove.DEFEND,DuelMove.ATTACK,DuelMove.REST)
            var turn=0
            while(local.state.outcome==null){
                val move=moves[turn%moves.size];val room=if(turn%2==0)host else guest;val transport=if(turn%2==0)hostClient else guestClient
                val event=DuelEvent("e"+turn,"lab",local.actor(),turn,move,Source.SIMULATED,br.com.mundomagia.domain.Context.GAME,1000L+turn)
                assertTrue(local.play(event,1000L+turn))
                val state = if (turn == 0) {
                    assertTrue(runCatching { disconnectedClient.state(room, turn, move.name) { true } }
                        .exceptionOrNull() is RoomUnavailable)
                    assertEquals(1, movePosts.get())
                    // A fresh connection queries the same authenticated room without resending the move.
                    client().state(room, null, null) { true }.also { recoveredState = it }
                } else {
                    transport.state(room,turn,move.name){true}
                }
                assertEquals(local.state.turn,state.turn)
                assertEquals(listOf(local.state.first.life,local.state.second.life),state.life)
                assertEquals(listOf(local.state.first.shield,local.state.second.shield),state.shield)
                assertEquals(local.state.outcome?.name,state.outcome)
                assertEquals(state,hostClient.state(host,null,null){true})
                assertEquals(state,guestClient.state(guest,null,null){true})
                assertTrue(runCatching{transport.state(room,turn,move.name){true}}.isFailure)
                turn++
            }
            val hostStanding = hostClient.standing(base, hostMember) { true }
            val guestStanding = guestClient.standing(base, guestMember) { true }
            assertEquals(1, hostStanding.played)
            assertEquals(1, guestStanding.played)
            when (checkNotNull(local.state.outcome)) {
                DuelOutcome.FIRST_WINS -> {
                    assertEquals(RoomStanding(1, 3, 1), hostStanding)
                    assertEquals(RoomStanding(1, 0, 2), guestStanding)
                }
                DuelOutcome.SECOND_WINS -> {
                    assertEquals(RoomStanding(1, 0, 2), hostStanding)
                    assertEquals(RoomStanding(1, 3, 1), guestStanding)
                }
                DuelOutcome.DRAW -> {
                    assertEquals(RoomStanding(1, 1, 1), hostStanding)
                    assertEquals(RoomStanding(1, 1, 1), guestStanding)
                }
            }
            assertEquals(1, checkNotNull(recoveredState).turn)
            assertTrue(guestClient.leave(guest){true})
            assertEquals(hostStanding, client().standing(base, hostMember) { true })
            assertTrue(runCatching { client().state(host, null, null) { true } }
                .exceptionOrNull() is IllegalArgumentException)
            val offline=VirtualDuel("offline","host","virtual-bot",1000)
            assertTrue(offline.play(DuelEvent("offline-1","offline","host",0,DuelMove.ATTACK,Source.SIMULATED,br.com.mundomagia.domain.Context.GAME,1001),1001))
            assertEquals(80,offline.state.second.life)
        }finally{
            for(ns in listOf(a,b)){ctx.deleteSharedPreferences(ns);KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$ns")}}
        }
    }
}

internal object PrivateRoomAuthorization{
    fun connect(vault:ParentPinVault,pin:CharArray,base:HttpUrl,key:String,room:String?,active:()->Boolean,
                transport:PrivateRoomTransport, rankingKey: String? = null):PrivateRoom{
        try{
            check(active()&&vault.verify(pin)&&active())
            return transport.connect(base, key, room, rankingKey, active)
        }finally{pin.fill('\u0000')}
    }
}

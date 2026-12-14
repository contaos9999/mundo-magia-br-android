package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import okhttp3.tls.HeldCertificate
import okhttp3.tls.HandshakeCertificates
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.security.MessageDigest
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class NativeTvProbeTest{
    @Test fun vendorProbeConsumesContextWithActualPinnedTlsAndNoUnauthorizedSocket(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{TvWire.privateIp(it.hostAddress.orEmpty())!=null})
        val host=checkNotNull(local.hostAddress)
        val cert=HeldCertificate.Builder().commonName("TV context fixture").rsa2048().addSubjectAlternativeName(host).build()
        val fingerprint=MessageDigest.getInstance("SHA-256").digest(cert.certificate.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,host,fingerprint))
        val trust=PinnedTvTrust(target,cert.certificate)
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        val workers=Executors.newSingleThreadExecutor()
        val a=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        a.bindProfile("tv-fixture")
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,"read")
        val g=checkNotNull(a.issue(a.generation(),ProtectedScope.TV_READ,bound,true,true))
        val live=a.securityContext()
        try{
            (serverTls.serverSocketFactory.createServerSocket(target.brand.port,1,local) as SSLServerSocket).use{server->
                server.soTimeout=10000
                val peer=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000;socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("GET /api/v2/ ")==true)
                        while(true){if((reader.readLine()?:error("Missing request")).isEmpty())break}
                        val body=JSONObject().put("device",JSONObject().put("type","Samsung SmartTV").put("PowerState","on")).toString().toByteArray()
                        socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+body.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        socket.outputStream.write(body);socket.outputStream.flush()
                    }
                    server.soTimeout=1200
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                    assertEquals(NativeTvObservation.UNAVAILABLE,NativeTvProbe.probeAuthorized(target,trust,a,g,bad){true})
                }
                assertEquals(NativeTvObservation.UNAVAILABLE,NativeTvProbe.probeAuthorized(target,trust,a,null,live){true})
                assertEquals(NativeTvObservation.ON,NativeTvProbe.probeAuthorized(target,trust,a,g,live){true})
                a.revoke(g)
                assertEquals(NativeTvObservation.UNAVAILABLE,NativeTvProbe.probeAuthorized(target,trust,a,g,live){true})
                assertTrue("Unexpected additional vendor TLS socket",peer.get(5,TimeUnit.SECONDS))
            }
        }finally{a.revokeAll();workers.shutdownNow()}
    }

    @Test fun atvOperationRejectsWrongContextScopeTargetAndReplayBeforeConsumer(){
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile("atv-fixture")
        val ctx=a.securityContext()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.123.17","a".repeat(64)))
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,AtvAction.READ.name)
        val scope=ProtectedScope.TV_READ
        val grant=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        var active=true
        fun gate(security:SecurityContext?,g:ProtectedSessionAuthority.Grant?=grant,
            access:ProtectedScope=scope,destination:String=bound)=AtvOperationGate(a,g,security,access,destination){active}
        for(bad in listOf(null,ctx.copy(schemaVersion=0),ctx.copy(schemaVersion=2),
            ctx.copy(generation=-1),ctx.copy(profileId="other"))){
            assertFalse(gate(bad).begin())
        }
        assertFalse(gate(ctx,null).begin())
        assertFalse(gate(ctx,access=ProtectedScope.TV_POWER).begin())
        assertFalse(gate(ctx,destination="other").begin())
        active=false;assertFalse(gate(ctx).begin());active=true
        val valid=gate(ctx)
        assertFalse(valid.allowed())
        assertTrue(valid.begin());assertTrue(valid.allowed())
        assertFalse(valid.begin());assertFalse(gate(ctx).begin())
        a.revoke(grant)
        assertFalse(valid.allowed())
        assertFalse(gate(ctx).begin())
    }

    @Test fun virtualAndroidTvPairsReportsStateAndAcceptsOnlyAuthorizedPower() = kotlinx.coroutines.runBlocking {
        val local = checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>().firstOrNull { TvWire.privateIp(it.hostAddress.orEmpty()) != null })
        val host = checkNotNull(local.hostAddress)
        val serverIdentity = HeldCertificate.Builder().commonName("Virtual Android TV")
            .rsa2048().addSubjectAlternativeName(host).build()
        val hash = MessageDigest.getInstance("SHA-256").digest(serverIdentity.certificate.encoded)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val target = checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV, host, hash))
        val trust = PinnedTvTrust(target, serverIdentity.certificate)
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val authority = ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val executor = Executors.newSingleThreadExecutor()

        fun gate(access: ProtectedScope, operation: String): Pair<ProtectedSessionAuthority.Grant, AtvOperationGate> {
            val bound = protectedActionTarget(target.brand.name, target.ip, target.fingerprint, operation)
            val live = authority.securityContext()
            val grant = checkNotNull(authority.issue(live.generation, access, bound, true, true))
            val gate = AtvOperationGate(authority, grant, live, access, bound) { true }
            assertTrue(gate.begin())
            return grant to gate
        }

        try {
            val identity = AtvNative.key(target, create = true).certificate as java.security.cert.X509Certificate
            val clientKey = identity.publicKey as java.security.interfaces.RSAPublicKey
            val serverKey = serverIdentity.certificate.publicKey as java.security.interfaces.RSAPublicKey
            val digest = MessageDigest.getInstance("SHA-256")
            for (number in listOf(clientKey.modulus, clientKey.publicExponent, serverKey.modulus, serverKey.publicExponent)) {
                val bytes = number.toByteArray()
                digest.update(if (bytes.first() == 0.toByte()) bytes.copyOfRange(1, bytes.size) else bytes)
            }
            digest.update(byteArrayOf(0x12, 0x34))
            val expectedSecret = digest.digest()
            val fixtureCode = "%02X1234".format(expectedSecret.first().toInt() and 255)
            val factory = HandshakeCertificates.Builder().heldCertificate(serverIdentity).addTrustedCertificate(identity)
                .build().sslContext().serverSocketFactory
            (factory.createServerSocket(target.brand.port, 1, local) as SSLServerSocket).use { pairing ->
                (factory.createServerSocket(6466, 1, local) as SSLServerSocket).use { remote ->
                    for (listener in listOf(pairing, remote)) {
                        listener.needClientAuth = true
                        listener.soTimeout = 10000
                    }
                    val peer = executor.submit<Boolean> {
                        (pairing.accept() as SSLSocket).use { socket ->
                            socket.soTimeout = 5000
                            socket.startHandshake()
                            check(socket.session.peerCertificates.first().encoded.contentEquals(identity.encoded))
                            fun respond(clientTag: Int, serverTag: Int, payload: ByteArray = byteArrayOf()) {
                                AtvProtocol.ack(AtvProtocol.frame(socket.inputStream), clientTag)
                                AtvProtocol.send(socket.outputStream, AtvProtocol.pairing(serverTag, payload))
                            }
                            respond(10, 11)
                            respond(20, 20, AtvProtocol.bytes(2, AtvProtocol.number(1, 3) + AtvProtocol.number(2, 6)))
                            respond(30, 31)
                            val submitted = AtvProtocol.ack(AtvProtocol.frame(socket.inputStream), 40)
                            check(AtvProtocol.child(AtvProtocol.decode(submitted), 1)?.contentEquals(expectedSecret) == true)
                            AtvProtocol.send(socket.outputStream, AtvProtocol.pairing(41, byteArrayOf()))
                        }
                        (remote.accept() as SSLSocket).use { socket ->
                            socket.soTimeout = 5000
                            socket.startHandshake()
                            check(socket.session.peerCertificates.first().encoded.contentEquals(identity.encoded))
                            AtvProtocol.send(socket.outputStream, AtvProtocol.bytes(1, AtvProtocol.number(1, 35)))
                            val configured = AtvProtocol.decode(AtvProtocol.frame(socket.inputStream))
                            check(AtvProtocol.value(AtvProtocol.decode(checkNotNull(AtvProtocol.child(configured, 1))), 1) == 35L)
                            AtvProtocol.send(socket.outputStream, AtvProtocol.bytes(2, byteArrayOf()))
                            val active = AtvProtocol.decode(AtvProtocol.frame(socket.inputStream))
                            check(AtvProtocol.value(AtvProtocol.decode(checkNotNull(AtvProtocol.child(active, 2))), 1) == 35L)
                            AtvProtocol.send(socket.outputStream, AtvProtocol.bytes(40, AtvProtocol.number(1, 1)))
                            val command = AtvProtocol.decode(AtvProtocol.frame(socket.inputStream))
                            val key = AtvProtocol.decode(checkNotNull(AtvProtocol.child(command, 10)))
                            check(AtvProtocol.value(key, 1) == 223L && AtvProtocol.value(key, 2) == 3L)
                            AtvProtocol.send(socket.outputStream, AtvProtocol.bytes(40, byteArrayOf()))
                            check(socket.inputStream.read() == -1)
                        }
                        remote.soTimeout = 1200
                        try { remote.accept().use {}; false } catch (_: SocketTimeoutException) { true }
                    }
                    val (pairGrant, pairGate) = gate(ProtectedScope.TV_PAIR, "pair")
                    assertTrue(AtvNative.pair(context, target, trust, true, pairGate::allowed) { fixtureCode })
                    authority.revoke(pairGrant)
                    assertEquals(AtvResult.BLOCKED, AtvNative.operate(context, target, trust, AtvAction.SLEEP, true, pairGate::allowed))
                    val (powerGrant, powerGate) = gate(ProtectedScope.TV_POWER, AtvAction.SLEEP.name)
                    assertEquals(AtvResult.STATE_CONFIRMED,
                        AtvNative.operate(context, target, trust, AtvAction.SLEEP, true, powerGate::allowed))
                    authority.revoke(powerGrant)
                    assertEquals(AtvResult.BLOCKED, AtvNative.operate(context, target, trust, AtvAction.SLEEP, true, powerGate::allowed))
                    assertTrue(AtvNative.revoke(context, target, true))
                    assertEquals(AtvResult.BLOCKED, AtvNative.operate(context, target, trust, AtvAction.READ, true) { true })
                    assertTrue("Unexpected socket after local revocation", peer.get(5, TimeUnit.SECONDS))
                }
            }
        } finally {
            authority.revokeAll()
            AtvNative.revoke(context, target, true)
            executor.shutdownNow()
        }
    }

    @Test fun restrictedEndpointAndSamsungResponse(){
        val pin="a".repeat(64)
        assertEquals(8002,NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2",pin)?.brand?.port)
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"8.8.8.8",pin))
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2:8001",pin))
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2","invalid"))
        val j=JSONObject().put("device",JSONObject().put("type","Samsung SmartTV").put("PowerState","on"))
        assertEquals(NativeTvObservation.ON,NativeTvProbe.samsungState(j))
        j.getJSONObject("device").put("PowerState","unknown");assertEquals(NativeTvObservation.UNKNOWN,NativeTvProbe.samsungState(j))
        j.getJSONObject("device").put("type","other").put("PowerState","on");assertEquals(NativeTvObservation.UNKNOWN,NativeTvProbe.samsungState(j))
    }
}

package br.com.mundomagia.app
import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority
import br.com.mundomagia.domain.NativeTvBrand
import br.com.mundomagia.domain.NativeTvEndpoint
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.EOFException
import java.io.InputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
class LgRemoteTest {
    @Test fun lgConsumerRejectsInvalidContextBeforeWebSocketAndNeverRebinds(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>()
            .firstOrNull{it.isSiteLocalAddress&&!it.isLoopbackAddress})
        val cert=HeldCertificate.Builder().commonName("LG context fixture").rsa2048().build()
        val hash=MessageDigest.getInstance("SHA-256").digest(cert.certificate.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,checkNotNull(local.hostAddress),hash))
        val trust=checkNotNull(PinnedTvTrust.parse(target,cert.certificatePem()))
        val authority=ProtectedSessionAuthority{System.nanoTime()/1_000_000}
        authority.bindProfile("lg-context-fixture")
        val live=authority.securityContext()
        val scope=ProtectedScope.TV_PAIR
        val bound=br.com.mundomagia.domain.protectedActionTarget("LG_WEBOS",target.ip,target.fingerprint,"","0")
        val grant=checkNotNull(authority.issue(live.generation,scope,bound,true,true))
        var active=true
        fun gate(security:br.com.mundomagia.domain.SecurityContext?,g:ProtectedSessionAuthority.Grant?=grant,
            access:ProtectedScope=scope,destination:String=bound)=VersionedOperationGate(authority,g,security,access,destination){active}
        val tls=HandshakeCertificates.Builder().heldCertificate(cert).build().sslContext()
        try{
            (tls.serverSocketFactory.createServerSocket(3001,1,local) as SSLServerSocket).use{server->
                fun denied(operation:VersionedOperationGate){
                    assertFalse(operation.begin())
                    assertFalse(operation.allowed())
                    assertFalse(operation.dispatch{fail("Rejected context dispatched");true})
                    assertNull(operation.watch{fail("Rejected context installed watcher")})
                    assertEquals(LgResult.BLOCKED,LgNativeRemote.run(target,trust,CharArray(0),false,true,true,
                        onRegistered={fail("Rejected context stored credential");false},
                        active={operation.allowed()},dispatch={send->operation.dispatch(send)},
                        watchRevocation={cancel->operation.watch(cancel)}))
                }
                for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),
                    live.copy(generation=-1),live.copy(profileId="other"))){denied(gate(bad))}
                denied(gate(live,null));denied(gate(live,access=ProtectedScope.TV_POWER));denied(gate(live,destination="other"))
                active=false;denied(gate(live));active=true
                val valid=gate(live)
                assertTrue(valid.begin());assertTrue(valid.allowed());assertFalse(gate(live).begin())
                var cancelled=0
                val watch=checkNotNull(valid.watch{cancelled++})
                authority.revokeAll()
                assertEquals(1,cancelled);assertFalse(valid.allowed())
                assertFalse(valid.dispatch{fail("Revoked context dispatched");true})
                denied(gate(live));watch.close()
                server.soTimeout=500
                try{server.accept().use{};fail("Rejected LG operation reached socket")}
                catch(_:java.net.SocketTimeoutException){}
            }
        }finally{authority.revokeAll()}
    }

    @Test fun powerRequestCannotUseAPairingGrant(){
        var now=100L
        val authority=ProtectedSessionAuthority{now}
        val pair=checkNotNull(authority.issue(authority.generation(),LgNativeRemote.scope(false),"tv",true,true))
        assertTrue(authority.allows(pair,ProtectedScope.TV_PAIR,"tv"))
        assertFalse(authority.dispatch(pair,LgNativeRemote.scope(true),"tv"){fail("pairing grant dispatched power");true})
        authority.revoke(pair)
        val power=checkNotNull(authority.issue(authority.generation(),LgNativeRemote.scope(true),"tv",true,true))
        assertTrue(authority.allows(power,ProtectedScope.TV_POWER,"tv"))
        assertFalse(authority.allows(power,ProtectedScope.TV_PAIR,"tv"))
        now+=30_000
        assertFalse(authority.allows(power,ProtectedScope.TV_POWER,"tv"))
    }
    @Test fun registrationAndPowerStateRequireMatchingResponses(){
        val key="key123".toCharArray()
        assertEquals("key123",LgNativeRemote.registration(key).getJSONObject("payload").getString("client-key"))
        assertFalse(LgNativeRemote.registration(charArrayOf()).getJSONObject("payload").has("client-key"))
        val good=JSONObject("""{"id":"register_0","type":"registered","payload":{"client-key":"key123"}}""")
        assertTrue(LgNativeRemote.registrationAccepted(good,charArrayOf()))
        assertTrue(LgNativeRemote.registrationAccepted(good,key))
        assertFalse(LgNativeRemote.registrationAccepted(good,"other".toCharArray()))
        assertFalse(LgNativeRemote.registrationAccepted(good,"key124".toCharArray()))
        good.put("id","wrong");assertFalse(LgNativeRemote.registrationAccepted(good,charArrayOf()))
        val state=JSONObject("""{"id":"state_1","type":"response","payload":{"returnValue":true,"state":"Active"}}""")
        assertTrue(LgNativeRemote.activeResponse(state))
        state.getJSONObject("payload").put("returnValue",false);assertFalse(LgNativeRemote.activeResponse(state))
        assertEquals("ssap://system/turnOff",LgNativeRemote.request("off_2","ssap://system/turnOff").getString("uri"))
    }

    @Test fun realWebSocketDistinguishesPendingAndAlreadyDeliveredPower(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>()
            .firstOrNull{it.isSiteLocalAddress&&!it.isLoopbackAddress})
        val certificate=HeldCertificate.Builder().commonName("LG fixture").rsa2048().build()
        val fingerprint=MessageDigest.getInstance("SHA-256").digest(certificate.certificate.encoded)
            .joinToString(""){"%02x".format(it.toInt() and 255)}
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,checkNotNull(local.hostAddress),fingerprint))
        val trust=checkNotNull(PinnedTvTrust.parse(target,certificate.certificatePem()))
        val serverContext=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val pool=Executors.newFixedThreadPool(2)
        try{
            (serverContext.serverSocketFactory.createServerSocket(3001,1,local) as SSLServerSocket).use{server->
                server.soTimeout=10_000
                for(mode in listOf("acknowledged","pending","delivered")){
                val pending=CountDownLatch(1)
                val delivered=CountDownLatch(1)
                val release=CountDownLatch(1)
                val authority=ProtectedSessionAuthority{System.nanoTime()/1_000_000}
                val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.TV_POWER,"lg",true,true))
                val calls=AtomicInteger()
                try{
                val received=pool.submit<String?>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=10_000
                        socket.startHandshake()
                        val input=socket.inputStream
                        val headers=readHeaders(input)
                        val key=checkNotNull(headers.lines().firstOrNull{it.startsWith("Sec-WebSocket-Key:",true)})
                            .substringAfter(':').trim()
                        val accept=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                            .digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)))
                        socket.outputStream.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"+
                            "Connection: Upgrade\r\nSec-WebSocket-Accept: "+accept+"\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        socket.outputStream.flush()
                        assertEquals("register_0",JSONObject(readFrame(input)).getString("id"))
                        writeFrame(socket,"""{"id":"register_0","type":"registered","payload":{"client-key":"fixture-key"}}""")
                        assertEquals("state_1",JSONObject(readFrame(input)).getString("id"))
                        writeFrame(socket,"""{"id":"state_1","type":"response","payload":{"returnValue":true,"state":"Active"}}""")
                        if(mode=="pending")try{readFrame(input)}catch(_:SocketException){null}catch(_:EOFException){null}
                        else readFrame(input).also{
                            assertEquals("off_2",JSONObject(it).getString("id"))
                            if(mode=="delivered"){
                                delivered.countDown()
                                check(release.await(10,TimeUnit.SECONDS))
                            }else writeFrame(socket,"""{"id":"off_2","type":"response","payload":{"returnValue":true}}""")
                        }
                    }
                }
                val result=pool.submit<LgResult>{
                    LgNativeRemote.run(target,trust,CharArray(0),true,true,true,
                        onRegistered={true},
                        active={authority.allows(grant,ProtectedScope.TV_POWER,"lg")},
                        dispatch={send->
                            if(mode=="pending"&&calls.incrementAndGet()==4){pending.countDown();check(release.await(10,TimeUnit.SECONDS))}
                            authority.dispatch(grant,ProtectedScope.TV_POWER,"lg",send)
                        },
                        watchRevocation={cancel->authority.watchRevocation(grant,ProtectedScope.TV_POWER,"lg",cancel)})
                }
                if(mode=="pending"){
                    assertTrue("Power request did not reach the pending boundary",pending.await(10,TimeUnit.SECONDS))
                    authority.revokeAll()
                    release.countDown()
                    assertEquals(LgResult.NOT_CONFIRMED,result.get(10,TimeUnit.SECONDS))
                    assertNull("A power command reached the server after revocation",received.get(10,TimeUnit.SECONDS))
                }else if(mode=="delivered"){
                    assertTrue("The server did not receive the power request",delivered.await(10,TimeUnit.SECONDS))
                    authority.revokeAll()
                    release.countDown()
                    assertEquals(LgResult.OFF_REQUEST_UNCERTAIN,result.get(10,TimeUnit.SECONDS))
                    assertEquals("off_2",JSONObject(checkNotNull(received.get(10,TimeUnit.SECONDS))).getString("id"))
                }else{
                    assertEquals(LgResult.OFF_REQUEST_ACKNOWLEDGED,result.get(10,TimeUnit.SECONDS))
                    assertEquals("off_2",JSONObject(checkNotNull(received.get(10,TimeUnit.SECONDS))).getString("id"))
                }
                }finally{release.countDown();authority.revokeAll()}
                }
            }
        }finally{
            pool.shutdownNow()
        }
    }

    @Test fun samsungRevocationDistinguishesPendingAndDeliveredPower(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap{it.inetAddresses.toList()}.filterIsInstance<Inet4Address>()
            .firstOrNull{it.isSiteLocalAddress&&!it.isLoopbackAddress})
        val certificate=HeldCertificate.Builder().commonName("Samsung fixture").rsa2048().build()
        val fingerprint=MessageDigest.getInstance("SHA-256").digest(certificate.certificate.encoded)
            .joinToString(""){"%02x".format(it.toInt() and 255)}
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,checkNotNull(local.hostAddress),fingerprint))
        val trust=checkNotNull(PinnedTvTrust.parse(target,certificate.certificatePem()))
        val serverContext=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val pool=Executors.newFixedThreadPool(2)
        try {
            (serverContext.serverSocketFactory.createServerSocket(8002,1,local) as SSLServerSocket).use{server->
                server.soTimeout=10_000
                for(mode in listOf("pending","delivered")){
                    val pending=CountDownLatch(1)
                    val delivered=CountDownLatch(1)
                    val release=CountDownLatch(1)
                    val authority=ProtectedSessionAuthority{System.nanoTime()/1_000_000}
                    val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.TV_POWER,"samsung",true,true))
                    val calls=AtomicInteger()
                    try {
                        val received=pool.submit<String?>{
                            (server.accept() as SSLSocket).use{socket->
                                socket.soTimeout=10_000;socket.startHandshake();readHeaders(socket.inputStream)
                                val body="""{"device":{"type":"Samsung SmartTV","PowerState":"on"}}"""
                                socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n"+body).toByteArray(Charsets.US_ASCII))
                                socket.outputStream.flush()
                            }
                            (server.accept() as SSLSocket).use{socket->
                                socket.soTimeout=10_000;socket.startHandshake()
                                val input=socket.inputStream
                                val headers=readHeaders(input)
                                val key=checkNotNull(headers.lines().firstOrNull{it.startsWith("Sec-WebSocket-Key:",true)}).substringAfter(':').trim()
                                val accept=Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                                    .digest((key+"258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray(Charsets.US_ASCII)))
                                socket.outputStream.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\n"+
                                    "Connection: Upgrade\r\nSec-WebSocket-Accept: "+accept+"\r\n\r\n").toByteArray(Charsets.US_ASCII))
                                socket.outputStream.flush()
                                val name=Base64.getEncoder().encodeToString("Mundo Magia BR".toByteArray(Charsets.UTF_8))
                                writeFrame(socket,"""{"event":"ms.channel.connect","data":{"id":"a","token":"123","clients":[{"id":"a","attributes":{"name":"$name"}}]}}""")
                                if(mode=="pending")try{readFrame(input)}catch(_:SocketException){null}catch(_:EOFException){null}
                                else readFrame(input).also{delivered.countDown();check(release.await(10,TimeUnit.SECONDS))}
                            }
                        }
                        val result=pool.submit<SamsungCommandResult>{
                            SamsungRemote.off(target,trust,"123".toCharArray(),true,true,
                                active={authority.allows(grant,ProtectedScope.TV_POWER,"samsung")},
                                dispatch={send->
                                    if(mode=="pending"&&calls.incrementAndGet()==2){pending.countDown();check(release.await(10,TimeUnit.SECONDS))}
                                    authority.dispatch(grant,ProtectedScope.TV_POWER,"samsung",send)
                                },
                                watchRevocation={cancel->authority.watchRevocation(grant,ProtectedScope.TV_POWER,"samsung",cancel)})
                        }
                        if(mode=="pending"){
                            assertTrue("Samsung power request did not reach the pending boundary",pending.await(10,TimeUnit.SECONDS))
                            authority.revokeAll();release.countDown()
                            assertEquals(SamsungCommandResult.NOT_SENT,result.get(10,TimeUnit.SECONDS))
                            assertNull("A Samsung power command reached the server after revocation",received.get(10,TimeUnit.SECONDS))
                        }else{
                            assertTrue("The server did not receive the Samsung power request",delivered.await(10,TimeUnit.SECONDS))
                            authority.revokeAll();release.countDown()
                            assertEquals(SamsungCommandResult.SENT_UNCONFIRMED,result.get(10,TimeUnit.SECONDS))
                            assertEquals("KEY_POWEROFF",JSONObject(checkNotNull(received.get(10,TimeUnit.SECONDS))).getJSONObject("params").getString("DataOfCmd"))
                        }
                    }finally{release.countDown();authority.revokeAll()}
                }
            }
        }finally{pool.shutdownNow()}
    }

    @Test fun samsungRequiresMatchingTokenBeforeDispatch(){
        val message=JSONObject("""{"event":"ms.channel.connect","data":{"id":"a","token":"123","clients":[{"id":"a","attributes":{"name":"client"}}]}}""")
        assertTrue(SamsungRemote.authorized(message,"client","123".toCharArray()))
        assertFalse(SamsungRemote.authorized(message,"client","124".toCharArray()))
        assertFalse(SamsungRemote.authorized(message,"client","1234".toCharArray()))
        assertFalse(SamsungRemote.authorized(message,"other","123".toCharArray()))
    }

    private fun readHeaders(input:InputStream):String{
        val headers=StringBuilder()
        while(!headers.endsWith("\r\n\r\n")){
            check(headers.length<16_384)
            val byte=input.read()
            if(byte<0)throw EOFException("Incomplete HTTP headers")
            headers.append(byte.toChar())
        }
        return headers.toString()
    }

    private fun readFrame(input:InputStream):String{
        fun next():Int=input.read().also{if(it<0)throw EOFException()}
        val opcode=next() and 15
        val second=next()
        check(second and 128!=0)
        val length=when(val value=second and 127){
            126->(next() shl 8) or next()
            127->error("Unexpected long WebSocket frame")
            else->value
        }
        check(length<=65536)
        val mask=ByteArray(4){next().toByte()}
        val data=ByteArray(length){i->(next() xor (mask[i%4].toInt() and 255)).toByte()}
        check(opcode==1)
        return data.toString(Charsets.UTF_8)
    }
    private fun writeFrame(socket:SSLSocket,text:String){
        val data=text.toByteArray(Charsets.UTF_8)
        require(data.size<=65535)
        val header=if(data.size<126)byteArrayOf(0x81.toByte(),data.size.toByte())
            else byteArrayOf(0x81.toByte(),126,(data.size ushr 8).toByte(),data.size.toByte())
        socket.outputStream.write(header+data)
        socket.outputStream.flush()
    }
}

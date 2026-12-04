package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import java.util.concurrent.atomic.AtomicInteger
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketTimeoutException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GatedJsonCallTest {
    @Test fun realDiagnosticHttpsResponseAfterRevocationCannotConfirmOrStartAnotherCall(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{
                ResidentialDiagnosticEndpoint.parse("https://"+it.hostAddress,"switch.plug")!=null
            })
        val host=checkNotNull(local.hostAddress)
        val cert=HeldCertificate.Builder().commonName("isolated diagnostic fixture")
            .addSubjectAlternativeName(host).rsa2048().build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(cert).build()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val client=OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(),clientTls.trustManager)
            .proxy(java.net.Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
            .retryOnConnectionFailure(false).callTimeout(15,TimeUnit.SECONDS).build()
        val workers=Executors.newFixedThreadPool(2)
        val arrived=CountDownLatch(1);val release=CountDownLatch(1)
        val a=ProtectedSessionAuthority{android.os.SystemClock.elapsedRealtime()}
        val secret="isolated-diagnostic-fixture".toCharArray()
        try{
            (serverTls.sslContext().serverSocketFactory
                .createServerSocket(0,1,local) as SSLServerSocket).use{server->
                server.soTimeout=6000
                val target=checkNotNull(ResidentialDiagnosticEndpoint.parse("https://"+host+":"+server.localPort,"switch.plug"))
                val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
                val bound=protectedActionTarget(target.base,target.entity,"READ")
                val grant=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
                val gate=HomeRequestGate(a,grant,scope,bound)
                val receiver=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000;socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("GET /api/states/switch.plug ")==true)
                        while(true){val line=reader.readLine()?:error("Incomplete HTTP");if(line.isEmpty())break}
                        arrived.countDown();check(release.await(5,TimeUnit.SECONDS))
                        runCatching{
                            val data="""{"entity_id":"switch.plug","state":"on","attributes":{"device_class":"outlet"}}""".toByteArray()
                            socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+data.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                            socket.outputStream.write(data);socket.outputStream.flush()
                        }
                    }
                    server.soTimeout=900
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                val pending=workers.submit<String?>{ResidentialDiagnostic.read(target,secret,{true},gate,client)}
                assertTrue("authorized diagnostic did not reach TLS fixture",arrived.await(8,TimeUnit.SECONDS))
                a.revoke(grant)
                assertNull(pending.get(3,TimeUnit.SECONDS))
                assertNull(ResidentialDiagnostic.read(target,secret,{true},gate,client))
                release.countDown()
                assertTrue("unexpected second connection",receiver.get(5,TimeUnit.SECONDS))
            }
        }finally{a.revokeAll();release.countDown();workers.shutdownNow();secret.fill('\u0000');client.connectionPool.evictAll();client.dispatcher.executorService.shutdown()}
    }
    @Test fun versionedContextIsCheckedByActualDiagnosticConsumer(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("profile-a")
        val target=checkNotNull(ResidentialDiagnosticEndpoint.parse("https://192.168.100.25","switch.plug"))
        val bound=protectedActionTarget(target.base,target.entity,"READ")
        val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
        val g=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        val context=a.securityContext()
        val calls=AtomicInteger()
        val fixture=OkHttpClient.Builder().addInterceptor{chain->
            calls.incrementAndGet()
            okhttp3.Response.Builder().request(chain.request()).protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200).message("OK").body(
                    """{"entity_id":"switch.plug","state":"on","attributes":{"device_class":"outlet"}}"""
                        .toResponseBody("application/json".toMediaType())
                ).build()
        }.build()
        val token="diagnostic-test-fixture".toCharArray()
        try{
            for(value in listOf(null,context.copy(schemaVersion=0),context.copy(schemaVersion=2),
                context.copy(generation=-1),context.copy(profileId="other"))){
                val gate=HomeRequestGate(a,g,scope,bound,value)
                assertNull(ResidentialDiagnostic.read(target,token,{true},gate,fixture))
            }
            assertEquals(0,calls.get())
            val valid=HomeRequestGate(a,g,scope,bound,context)
            assertNotNull(ResidentialDiagnostic.read(target,token,{true},valid,fixture))
            assertEquals(1,calls.get())
            a.revoke(g)
            assertNull(ResidentialDiagnostic.read(target,token,{true},valid,fixture))
            assertEquals(1,calls.get())
        }finally{token.fill('\u0000')}
    }
    @Test fun diagnosticAndIndependentMatterCannotDispatchRevokedGrant(){
        val a=ProtectedSessionAuthority{100L}
        val target=checkNotNull(ResidentialDiagnosticEndpoint.parse("https://192.168.100.25","switch.plug"))
        val bound=protectedActionTarget(target.base,target.entity,"READ")
        val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
        assertNull(a.issue(a.generation(),scope,bound,false,true))
        val g=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        val gate=HomeRequestGate(a,g,scope,bound)
        a.revoke(g)
        val calls=AtomicInteger()
        val fixture=OkHttpClient.Builder().addInterceptor{calls.incrementAndGet();error("Revoked call")}.build()
        val secret="diagnostic-fixture-token".toCharArray()
        try{
            assertNull(ResidentialDiagnostic.read(target,secret,{true},gate,fixture))
            assertTrue(runCatching{
                GatedJsonCall.execute(fixture,Request.Builder().url("https://192.168.100.25/").build(),{true},gate,1024)
            }.isFailure)
            assertEquals(0,calls.get())
        }finally{secret.fill('\u0000')}
        val m=checkNotNull(a.issue(a.generation(),ProtectedScope.MATTER_READ,"fixture",true,true))
        val mg=HomeRequestGate(a,m,ProtectedScope.MATTER_READ,"fixture")
        a.revoke(m)
        assertTrue(runCatching{IndependentMatterClient.discover("https://192.168.100.25","a".repeat(64),{true},mg)}.isFailure)
    }
}

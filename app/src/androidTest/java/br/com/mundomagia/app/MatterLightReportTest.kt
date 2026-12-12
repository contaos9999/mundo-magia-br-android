package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import br.com.mundomagia.domain.*
import okhttp3.OkHttpClient
import okhttp3.tls.HeldCertificate
import okhttp3.tls.HandshakeCertificates
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.Proxy
import java.net.SocketTimeoutException
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MatterLightReportTest {
    private fun reply(on: Boolean, level: Int?, confirmed: Boolean) = JSONObject()
        .put("id", "lab-light").put("on", on).put("level", level ?: JSONObject.NULL)
        .put("confirmed", confirmed)

    @Test fun independentMatterTransportRejectsInvalidContextAndWrongLightBeforeRealTls(){
        val local=checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}
            .filterIsInstance<Inet4Address>().firstOrNull{IndependentMatterEndpoint.valid("https://"+it.hostAddress,"lab-light")&& !it.isLoopbackAddress})
        val host=checkNotNull(local.hostAddress)
        val certificate=HeldCertificate.Builder().commonName("Matter controller fixture").rsa2048().addSubjectAlternativeName(host).build()
        val serverTls=HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
        val clientTls=HandshakeCertificates.Builder().addTrustedCertificate(certificate.certificate).build()
        val workers=Executors.newSingleThreadExecutor()
        val http=OkHttpClient.Builder().sslSocketFactory(clientTls.sslSocketFactory(),clientTls.trustManager)
            .proxy(Proxy.NO_PROXY).retryOnConnectionFailure(false).followRedirects(false).followSslRedirects(false).callTimeout(8,TimeUnit.SECONDS).build()
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        authority.bindProfile("matter-fixture")
        val token="1".repeat(64)
        try{
            // This socket runs inside the emulator, not the host multiplayer server.
            (serverTls.serverSocketFactory.createServerSocket(8443,1,local) as SSLServerSocket).use{server->
                server.soTimeout=10000
                val origin="https://"+host+":8443"
                val id="lab-light"
                val bound=matterOperationTarget(origin,id,"read",null,null)
                val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.MATTER_READ,bound,true,true))
                val live=authority.securityContext()
                fun gate(context:SecurityContext?)=IndependentMatterGate(authority,grant,origin,id,"read",null,null,context)
                val transport=IndependentMatterTransport(http)
                val peer=workers.submit<Boolean>{
                    (server.accept() as SSLSocket).use{socket->
                        socket.soTimeout=5000;socket.startHandshake()
                        val reader=socket.inputStream.bufferedReader(Charsets.US_ASCII)
                        check(reader.readLine()?.startsWith("POST /v1/read ")==true)
                        var length=-1;var authorized=false
                        while(true){
                            val line=reader.readLine()?:error("Missing request")
                            if(line.isEmpty())break
                            if(line.substringBefore(':').equals("Content-Length",true))length=line.substringAfter(':').trim().toInt()
                            if(line=="Authorization: Bearer "+token)authorized=true
                        }
                        check(authorized&&length in 1..128)
                        val raw=CharArray(length);var offset=0
                        while(offset<raw.size){val n=reader.read(raw,offset,raw.size-offset);check(n>0);offset+=n}
                        check(JSONObject(String(raw)).getString("id")==id)
                        val body=reply(false,null,true).toString().toByteArray()
                        socket.outputStream.write(("HTTP/1.1 200 OK\r\nContent-Length: "+body.size+"\r\nConnection: close\r\n\r\n").toByteArray(Charsets.US_ASCII))
                        socket.outputStream.write(body);socket.outputStream.flush()
                    }
                    server.soTimeout=1200
                    try{server.accept().use{};false}catch(_:SocketTimeoutException){true}
                }
                for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
                    assertTrue(runCatching{transport.read(origin,token,id,{true},gate(bad))}.isFailure)
                }
                val valid=gate(live)
                assertTrue(runCatching{transport.read(origin,token,"other-light",{true},valid)}.isFailure)
                assertTrue(runCatching{transport.discover(origin,token,{true},valid)}.isFailure)
                assertEquals(MatterLightReport(false,null,true),transport.read(origin,token,id,{true},valid))
                authority.bindProfile("other")
                assertTrue(runCatching{transport.read(origin,token,id,{true},valid)}.isFailure)
                assertTrue("Unexpected additional TLS request",peer.get(5,TimeUnit.SECONDS))
            }
        }finally{authority.revokeAll();workers.shutdownNow();http.connectionPool.evictAll();http.dispatcher.executorService.shutdown()}
    }

    @Test fun brokerResponseMustMatchLightIdentityAndRequestedState() {
        val report = MatterLightReport.parse(reply(true, 127, true), "lab-light")
        assertTrue(report.confirmDispatch("on", null).confirmed)
        assertTrue(report.confirmDispatch("level", 127).confirmed)
        assertFalse(report.confirmDispatch("level", 126).confirmed)
        assertFalse(report.confirmDispatch("off", null).confirmed)
        assertFalse(MatterLightReport.parse(reply(false, null, false), "lab-light").confirmDispatch("off", null).confirmed)
        assertTrue(runCatching { MatterLightReport.parse(reply(true, 127, true), "other-light") }.isFailure)
        assertTrue(runCatching { MatterLightReport.parse(reply(false, 127, true), "lab-light") }.isFailure)
        assertTrue(runCatching {
            MatterLightReport.parse(reply(true, 127, true).put("level", "127"), "lab-light")
        }.isFailure)
    }
}

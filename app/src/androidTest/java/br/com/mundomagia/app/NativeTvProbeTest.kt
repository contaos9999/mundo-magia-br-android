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

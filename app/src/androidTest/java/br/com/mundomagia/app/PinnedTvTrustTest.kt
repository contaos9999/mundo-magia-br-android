package br.com.mundomagia.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import javax.net.ssl.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import okhttp3.Request
import okhttp3.tls.HeldCertificate
import okhttp3.tls.HandshakeCertificates

@RunWith(AndroidJUnit4::class)
class PinnedTvTrustTest{
    private fun pin(cert:X509Certificate)=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
    @Test fun actualCertificateOnlyExactPinAcceptedForEveryTvBrand(){
        val valid=HeldCertificate.Builder().commonName("TV fixture").rsa2048().build()
        val other=HeldCertificate.Builder().commonName("Other fixture").rsa2048().build()
        for(brand in NativeTvBrand.entries){
            val target=checkNotNull(NativeTvEndpoint.parse(brand,"192.168.10.21",pin(valid.certificate)))
            val trust=checkNotNull(PinnedTvTrust.parse(target,valid.certificatePem()))
            assertTrue(NativeTvProbe.pinned(target,valid.certificate))
            assertFalse(NativeTvProbe.pinned(target,other.certificate))
            assertNull(PinnedTvTrust.parse(target,other.certificatePem()))
            assertNull(PinnedTvTrust.parse(target,valid.certificatePem()+other.certificatePem()))
            assertNull(PinnedTvTrust.parse(target,"invalid"))
            assertTrue(trust.manager.acceptedIssuers.any{it.encoded.contentEquals(valid.certificate.encoded)})
        }
    }
    @Test fun certificateSignedByImportedAnchorIsNotThePinnedLeaf(){
        val anchor=HeldCertificate.Builder().commonName("fixture anchor").certificateAuthority(1).rsa2048().build()
        val child=HeldCertificate.Builder().commonName("other server").signedBy(anchor).rsa2048().build()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.10.21",pin(anchor.certificate)))
        val trust=checkNotNull(PinnedTvTrust.parse(target,anchor.certificatePem()))
        assertTrue(runCatching{trust.manager.checkServerTrusted(arrayOf(child.certificate,anchor.certificate),"RSA")}.exceptionOrNull() is java.security.cert.CertificateException)
        trust.manager.checkServerTrusted(arrayOf(anchor.certificate),"RSA")
    }
    @Test fun realTlsHandshakeOnlySendsApplicationDataToPinnedLeaf(){
        val expected=HeldCertificate.Builder().commonName("localhost").rsa2048().build()
        val wrong=HeldCertificate.Builder().commonName("localhost").rsa2048().build()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.10.21",pin(expected.certificate)))
        val trust=checkNotNull(PinnedTvTrust.parse(target,expected.certificatePem()))
        val pool=Executors.newSingleThreadExecutor()
        try{
            for(matches in listOf(true,false)){
                val held=if(matches)expected else wrong
                val serverContext=HandshakeCertificates.Builder().heldCertificate(held).build().sslContext()
                val received=AtomicBoolean(false)
                (serverContext.serverSocketFactory.createServerSocket(0,1,InetAddress.getLoopbackAddress()) as SSLServerSocket).use{server->
                    server.soTimeout=6000;server.enabledProtocols=arrayOf("TLSv1.2")
                    val worker=pool.submit<Throwable?>{
                        try{(server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake();received.set(socket.inputStream.read()==42)
                        };null}catch(e:Exception){e}
                    }
                    val result=runCatching{
                        (trust.context().socketFactory.createSocket(InetAddress.getLoopbackAddress(),server.localPort) as SSLSocket).use{socket->
                            socket.enabledProtocols=arrayOf("TLSv1.2");socket.soTimeout=5000
                            socket.startHandshake();check(trust.exactLeaf(socket.session))
                            socket.outputStream.write(42);socket.outputStream.flush()
                        }
                    }
                    val serverError=worker.get(8,TimeUnit.SECONDS)
                    if(matches){
                        result.getOrThrow()
                        if(serverError!=null)throw AssertionError("Test server handshake failed",serverError)
                        assertTrue(received.get())
                    }else{
                        assertTrue("Expected TLS rejection, got "+result.exceptionOrNull()?.javaClass?.name,result.exceptionOrNull() is SSLHandshakeException)
                        assertFalse(received.get())
                    }
                }
            }
        }finally{pool.shutdownNow()}
    }
    @Test fun lgProductionClientSendsDataOnlyToThePinnedIpAndLeaf() {
        val good = HeldCertificate.Builder().commonName("LG fixture").rsa2048().build()
        val other = HeldCertificate.Builder().commonName("Other LG fixture").rsa2048().build()
        val local = checkNotNull(NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress })
        val endpoint = checkNotNull(local.hostAddress)
        val target = checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS, endpoint, pin(good.certificate)))
        val trust = checkNotNull(PinnedTvTrust.parse(target, good.certificatePem()))
        val client = LgNativeRemote.pinnedClient(target, trust)
        val pool = Executors.newSingleThreadExecutor()
        try {
            val cases = listOf(
                Triple(good, local, true),
                Triple(other, local, false),
                Triple(good, InetAddress.getByName("127.0.0.1"), false),
            )
            for ((certificate, bindAddress, permit) in cases) {
                val tls = HandshakeCertificates.Builder().heldCertificate(certificate).build().sslContext()
                (tls.serverSocketFactory.createServerSocket(0, 1, bindAddress) as SSLServerSocket).use { server ->
                    server.soTimeout = 6000
                    val received = pool.submit<Boolean> {
                        (server.accept() as SSLSocket).use { socket ->
                            socket.soTimeout = 5000
                            try {
                                socket.startHandshake()
                                val reader = socket.inputStream.bufferedReader(Charsets.US_ASCII)
                                if (reader.readLine()?.startsWith("GET / ") != true) return@submit false
                                while (!reader.readLine().isNullOrEmpty()) { /* headers */ }
                                socket.outputStream.write(
                                    "HTTP/1.1 200 OK\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray(Charsets.US_ASCII)
                                )
                                socket.outputStream.flush()
                                true
                            } catch (error: IOException) {
                                if (permit) throw error
                                false
                            }
                        }
                    }
                    val request = Request.Builder().url("https://${bindAddress.hostAddress}:${server.localPort}/").build()
                    val result = runCatching { client.newCall(request).execute().use { it.code } }
                    if (permit) assertEquals(200, result.getOrThrow())
                    else assertTrue(result.exceptionOrNull() is SSLException)
                    assertEquals(permit, received.get(8, TimeUnit.SECONDS))
                }
            }
        } finally {
            pool.shutdownNow()
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun androidTvMutualTlsUsesNonexportablePerDeviceKeyAndRevokesIt(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val held=HeldCertificate.Builder().commonName("ATV fixture").rsa2048().build()
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.10.31",pin(held.certificate)))
        val trust=checkNotNull(PinnedTvTrust.parse(target,held.certificatePem()))
        val entry=AtvNative.key(target,true)
        assertNull(entry.privateKey.encoded)
        val pool=Executors.newSingleThreadExecutor()
        try{
            val other = HeldCertificate.Builder().commonName("Other ATV fixture").rsa2048().build()
            for ((serverIdentity, permit) in listOf(held to true, other to false)) {
                val serverContext = HandshakeCertificates.Builder().heldCertificate(serverIdentity)
                    .addTrustedCertificate(entry.certificate as X509Certificate).build().sslContext()
                (serverContext.serverSocketFactory.createServerSocket(0, 1, InetAddress.getLoopbackAddress()) as SSLServerSocket).use { server ->
                    server.soTimeout = 6000
                    server.enabledProtocols = arrayOf("TLSv1.2")
                    server.needClientAuth = true
                    val worker = pool.submit<Boolean> {
                        (server.accept() as SSLSocket).use { socket ->
                            socket.soTimeout = 5000
                            try {
                                socket.startHandshake()
                            } catch (e: SSLException) {
                                if (permit) throw e
                                return@submit false
                            }
                            assertTrue("Unverified server completed the mutual handshake", permit)
                            val peer = socket.session.peerCertificates.first() as X509Certificate
                            peer.encoded.contentEquals(entry.certificate.encoded) && socket.inputStream.read() == 42
                        }
                    }
                    val result = runCatching {
                        val factory = AtvNative.clientContext(trust, entry).socketFactory
                        (factory.createSocket(InetAddress.getLoopbackAddress(), server.localPort) as SSLSocket).use { socket ->
                            socket.enabledProtocols = arrayOf("TLSv1.2")
                            socket.soTimeout = 5000
                            socket.startHandshake()
                            assertTrue(trust.exactLeaf(socket.session))
                            socket.outputStream.write(42)
                            socket.outputStream.flush()
                        }
                    }
                    if (permit) result.getOrThrow()
                    else assertTrue(result.exceptionOrNull() is SSLHandshakeException)
                    assertEquals(permit, worker.get(8, TimeUnit.SECONDS))
                }
            }
            assertTrue(AtvNative.revoke(context,target,true))
            assertTrue(runCatching{AtvNative.key(target,false)}.isFailure)
        }finally{pool.shutdownNow();AtvNative.revoke(context,target,true)}
    }
}

package br.com.mundomagia.app
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.UUID
import java.net.InetAddress
import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import javax.net.ssl.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class PinnedTvTrustTest{
    @Test fun actualCertificateOnlyExactPinAcceptedForEveryTvBrand(){
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val alias="mmb-pin-test-"+UUID.randomUUID()
        val second=alias+"-other"
        fun create(name:String):X509Certificate{
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore").apply{
                initialize(KeyGenParameterSpec.Builder(name,KeyProperties.PURPOSE_SIGN).setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256).setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1).build())
            }.generateKeyPair()
            return ks.getCertificate(name) as X509Certificate
        }
        try{
            val cert=create(alias);val other=create(second)
            val pin=MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
            for(brand in NativeTvBrand.entries){
                val target=checkNotNull(NativeTvEndpoint.parse(brand,"192.168.10.21",pin))
                val trust=PinnedTvTrust(target)
                trust.checkServerTrusted(arrayOf(cert),"RSA")
                assertTrue(NativeTvProbe.pinned(target,cert))
                for(chain in listOf(emptyArray<X509Certificate>(),arrayOf(other),arrayOf(other,cert))){
                    try{trust.checkServerTrusted(chain,"RSA");fail("Untrusted leaf accepted")}catch(_:CertificateException){}
                }
                try{trust.checkClientTrusted(arrayOf(cert),"RSA");fail("Client certificate accepted")}catch(_:CertificateException){}
            }
        }finally{ks.deleteEntry(alias);ks.deleteEntry(second)}
    }
    @Test fun realTlsHandshakeOnlySendsApplicationDataToPinnedLeaf(){
        // Ephemeral software server key: production TV is the server, not Android Keystore.
        // The production client trust manager is unchanged and is exercised over a real TLS socket.
        val held=okhttp3.tls.HeldCertificate.Builder().commonName("localhost").rsa2048().build()
        val leaf=held.certificate
        val serverContext=okhttp3.tls.HandshakeCertificates.Builder().heldCertificate(held).build().sslContext()
        val pin=MessageDigest.getInstance("SHA-256").digest(leaf.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
        val pool=Executors.newSingleThreadExecutor()
        try{
            for(matches in listOf(true,false)){
                val expected=if(matches)pin else (if(pin[0]=='0')"1" else "0")+pin.drop(1)
                val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.10.21",expected))
                val received=AtomicBoolean(false)
                (serverContext.serverSocketFactory.createServerSocket(0,1,InetAddress.getLoopbackAddress()) as SSLServerSocket).use{server->
                    server.soTimeout=6000;server.enabledProtocols=arrayOf("TLSv1.2")
                    val worker=pool.submit<Throwable?>{
                        try{(server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake();received.set(socket.inputStream.read()==42)
                        };null}catch(e:Exception){e}
                    }
                    val result=runCatching{
                        (NativeTvProbe.tls(target).socketFactory.createSocket(InetAddress.getLoopbackAddress(),server.localPort) as SSLSocket).use{socket->
                            socket.enabledProtocols=arrayOf("TLSv1.2");socket.soTimeout=5000
                            socket.startHandshake()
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
}

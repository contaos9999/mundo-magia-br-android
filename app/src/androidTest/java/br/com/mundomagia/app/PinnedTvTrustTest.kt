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
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val alias="mmb-tls-test-"+UUID.randomUUID()
        val pool=Executors.newSingleThreadExecutor()
        try{
            KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA,"AndroidKeyStore").apply{
                initialize(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_SIGN).setKeySize(2048)
                    .setDigests(KeyProperties.DIGEST_SHA256,KeyProperties.DIGEST_SHA384,KeyProperties.DIGEST_SHA512)
                    .setSignaturePaddings(KeyProperties.SIGNATURE_PADDING_RSA_PKCS1,KeyProperties.SIGNATURE_PADDING_RSA_PSS).build())
            }.generateKeyPair()
            val entry=ks.getEntry(alias,null) as KeyStore.PrivateKeyEntry
            val leaf=entry.certificate as X509Certificate
            val pin=MessageDigest.getInstance("SHA-256").digest(leaf.encoded).joinToString(""){"%02x".format(it.toInt() and 255)}
            val manager=object:X509ExtendedKeyManager(){
                override fun getClientAliases(keyType:String?,issuers:Array<out Principal>?)=null
                override fun chooseClientAlias(keyType:Array<out String>?,issuers:Array<out Principal>?,socket:Socket?)=null
                override fun getServerAliases(keyType:String?,issuers:Array<out Principal>?):Array<String>?=if(keyType=="RSA")arrayOf(alias)else null
                override fun chooseServerAlias(keyType:String?,issuers:Array<out Principal>?,socket:Socket?):String?=if(keyType=="RSA")alias else null
                override fun getCertificateChain(name:String?):Array<X509Certificate>?=if(name==alias)arrayOf(leaf)else null
                override fun getPrivateKey(name:String?):PrivateKey?=if(name==alias)entry.privateKey else null
            }
            val serverContext=SSLContext.getInstance("TLS").apply{init(arrayOf<KeyManager>(manager),null,null)}
            for(matches in listOf(true,false)){
                val expected=if(matches)pin else (if(pin[0]=='0')"1" else "0")+pin.drop(1)
                val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,"192.168.10.21",expected))
                val received=AtomicBoolean(false)
                (serverContext.serverSocketFactory.createServerSocket(0,1,InetAddress.getLoopbackAddress()) as SSLServerSocket).use{server->
                    server.soTimeout=6000;server.enabledProtocols=arrayOf("TLSv1.2")
                    val worker=pool.submit{
                        try{(server.accept() as SSLSocket).use{socket->
                            socket.soTimeout=5000;socket.startHandshake();received.set(socket.inputStream.read()==42)
                        }}catch(_:Exception){}
                    }
                    val result=runCatching{
                        (NativeTvProbe.tls(target).socketFactory.createSocket(InetAddress.getLoopbackAddress(),server.localPort) as SSLSocket).use{socket->
                            socket.enabledProtocols=arrayOf("TLSv1.2");socket.soTimeout=5000
                            socket.startHandshake()
                            socket.outputStream.write(42);socket.outputStream.flush()
                        }
                    }
                    worker.get(8,TimeUnit.SECONDS)
                    assertEquals(matches,result.isSuccess);assertEquals(matches,received.get())
                }
            }
        }finally{pool.shutdownNow();ks.deleteEntry(alias)}
    }

}

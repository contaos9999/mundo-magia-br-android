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
}

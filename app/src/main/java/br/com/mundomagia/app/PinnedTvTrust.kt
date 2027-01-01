package br.com.mundomagia.app

import br.com.mundomagia.domain.NativeTvEndpoint
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.*
import okhttp3.CertificatePinner

/** The identity kept when an adult accepted the television (see TvFirstMeeting). It never changes by itself.
 * The platform trust manager uses only that certificate as its trust anchor. No global override.
 */
internal class PinnedTvTrust(private val target:NativeTvEndpoint,val certificate:X509Certificate){
    init{require(matches(target,certificate)){"Certificate fingerprint mismatch"}}
    private val platform:X509TrustManager=TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).run{
        val anchors=KeyStore.getInstance(KeyStore.getDefaultType()).apply{load(null);setCertificateEntry("verified-tv",certificate)}
        init(anchors)
        trustManagers.filterIsInstance<X509TrustManager>().single()
    }
    // Enforce the exact verified leaf during the handshake, not only after it.
    // PKIX is always consulted; a descendant signed by the imported certificate is not enough.
    @android.annotation.SuppressLint("CustomX509TrustManager")
    val manager:X509TrustManager=object:X509TrustManager{
        override fun getAcceptedIssuers()=platform.acceptedIssuers
        override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String){
            platform.checkClientTrusted(chain,authType)
        }
        override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
            platform.checkServerTrusted(chain,authType)
            if(chain.isEmpty()||!matches(target,chain[0]))throw java.security.cert.CertificateException("Server leaf does not match verified certificate")
        }
    }
    val pinner=CertificatePinner.Builder().add(target.ip,CertificatePinner.pin(certificate)).build()
    fun context(keys:Array<KeyManager>?=null)=SSLContext.getInstance("TLS").apply{init(keys,arrayOf<TrustManager>(manager),null)}
    fun exactLeaf(session:SSLSession):Boolean=runCatching{matches(target,session.peerCertificates.first() as X509Certificate)}.getOrDefault(false)
    fun exactHost(host:String,session:SSLSession)=host==target.ip&&exactLeaf(session)
    companion object{
        fun matches(target:NativeTvEndpoint,cert:X509Certificate):Boolean{
            cert.checkValidity()
            val expected=target.fingerprint.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
            val actual=MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return MessageDigest.isEqual(expected,actual)
        }
        fun parse(target:NativeTvEndpoint,pem:String):PinnedTvTrust?=runCatching{
            require(pem.length in 100..8192)
            val match=Regex("-----BEGIN CERTIFICATE-----\\s+([A-Za-z0-9+/=\\s]+)-----END CERTIFICATE-----").matchEntire(pem.trim())?:return null
            val raw=java.util.Base64.getDecoder().decode(match.groupValues[1].filterNot{it.isWhitespace()})
            require(raw.size in 100..6144)
            val input=ByteArrayInputStream(raw)
            val cert=CertificateFactory.getInstance("X.509").generateCertificate(input) as X509Certificate
            require(input.available()==0&&cert.encoded.contentEquals(raw))
            PinnedTvTrust(target,cert)
        }.getOrNull()
    }
}

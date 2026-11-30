package br.com.mundomagia.app
import br.com.mundomagia.domain.NativeTvEndpoint
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.X509TrustManager

/** No TOFU or global trust override. The responsible adult must obtain and verify
 * the exact leaf certificate fingerprint independently before the session. */
internal class PinnedTvTrust(private val target:NativeTvEndpoint):X509TrustManager{
    override fun getAcceptedIssuers()=emptyArray<X509Certificate>()
    override fun checkClientTrusted(chain:Array<X509Certificate>,authType:String):Unit=throw CertificateException("Client trust not supported")
    override fun checkServerTrusted(chain:Array<X509Certificate>,authType:String){
        if(authType.isBlank()||chain.isEmpty())throw CertificateException("Missing server identity")
        if(!matches(target,chain[0]))throw CertificateException("Server certificate fingerprint mismatch")
    }
    companion object{
        fun matches(target:NativeTvEndpoint,cert:X509Certificate):Boolean{
            cert.checkValidity()
            val expected=target.fingerprint.chunked(2).map{it.toInt(16).toByte()}.toByteArray()
            val actual=MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return MessageDigest.isEqual(expected,actual)
        }
    }
}

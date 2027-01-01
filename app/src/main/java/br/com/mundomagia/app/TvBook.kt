package br.com.mundomagia.app

import android.content.Context
import br.com.mundomagia.domain.NativeTvBrand
import br.com.mundomagia.domain.NativeTvEndpoint
import br.com.mundomagia.domain.WakePacket
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import java.util.Base64
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import org.json.JSONArray
import org.json.JSONObject

/** A television that an adult already accepted. [certificate] is its public identity and never changes by itself;
 * the key it gave stays in the phone's vault, never here. */
internal data class KnownTv(val brand: NativeTvBrand, val name: String, val ip: String, val fingerprint: String, val certificate: String, val macs: List<String> = emptyList()) {
    val target: NativeTvEndpoint? get() = NativeTvEndpoint.parse(brand, ip, fingerprint)
    fun sameDevice(other: KnownTv) = brand == other.brand && fingerprint == other.fingerprint
}

/** The televisions of the house, only on this phone: outside backups and outside the profile. */
internal class TvBook(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("known_tvs", Context.MODE_PRIVATE)

    fun all(): List<KnownTv> = synchronized(lock) {
        runCatching {
            val rows = JSONArray(prefs.getString("list", "[]"))
            (0 until rows.length()).mapNotNull { i ->
                val row = rows.getJSONObject(i)
                val tv = KnownTv(NativeTvBrand.valueOf(row.getString("brand")), cleanName(row.getString("name")), row.getString("ip"), row.getString("fingerprint"),
                    row.getString("certificate"), row.optString("macs").split(",").filter { WakePacket.build(it) != null })
                // What does not open any more is not a television of the house.
                tv.takeIf { it.target?.let { target -> PinnedTvTrust.parse(target, it.certificate) } != null }
            }
        }.getOrDefault(emptyList())
    }

    /** The one with the same address or the same identity gives its place to the new one. */
    fun save(tv: KnownTv): Boolean = synchronized(lock) {
        val target = tv.target ?: return@synchronized false
        if (PinnedTvTrust.parse(target, tv.certificate) == null) return@synchronized false
        write((all().filterNot { it.sameDevice(tv) || it.brand == tv.brand && it.ip == tv.ip } + tv.copy(name = cleanName(tv.name))).takeLast(12))
    }

    fun forget(tv: KnownTv): Boolean = synchronized(lock) { write(all().filterNot { it.sameDevice(tv) }) }

    private fun write(list: List<KnownTv>) = prefs.saved {
        putString("list", JSONArray(list.map { tv ->
            JSONObject().put("brand", tv.brand.name).put("name", tv.name).put("ip", tv.ip).put("fingerprint", tv.fingerprint).put("certificate", tv.certificate).put("macs", tv.macs.joinToString(","))
        }).toString())
    }

    private companion object {
        val lock = Any()
        fun cleanName(name: String) = name.filterNot(Char::isISOControl).trim().take(60).ifBlank { "TV" }
    }
}

/** The identity a television shows when it is met. */
internal class TvIdentity(val fingerprint: String, val certificate: String)

/** Reads who the television says it is and hangs up before anything is sent: the connection is refused on purpose,
 * so no command, key or name ever travels without a saved identity. */
internal object TvFirstMeeting {
    // It accepts nobody: every connection made with it ends in refusal, so there is no validation to weaken.
    @android.annotation.SuppressLint("CustomX509TrustManager")
    private class Reader : X509TrustManager {
        @Volatile var leaf: X509Certificate? = null
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String): Unit = throw CertificateException("Only reads identities")
        override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
            leaf = chain.firstOrNull()
            throw CertificateException("Only reads identities")
        }
    }

    fun read(brand: NativeTvBrand, ip: String, active: () -> Boolean): TvIdentity? {
        if (!active() || NativeTvEndpoint.parse(brand, ip, "0".repeat(64)) == null) return null
        val reader = Reader()
        runCatching {
            val tls = SSLContext.getInstance("TLS").apply { init(null, arrayOf<TrustManager>(reader), null) }
            Socket(Proxy.NO_PROXY).use { raw ->
                raw.connect(InetSocketAddress(ip, brand.port), 5_000); raw.soTimeout = 5_000
                (tls.socketFactory.createSocket(raw, ip, brand.port, true) as SSLSocket).use { it.startHandshake() }
            }
        }
        val leaf = reader.leaf ?: return null
        if (!active()) return null
        val print = MessageDigest.getInstance("SHA-256").digest(leaf.encoded).joinToString("") { "%02x".format(it.toInt() and 255) }
        val pem = "-----BEGIN CERTIFICATE-----\n" + Base64.getMimeEncoder(64, "\n".toByteArray()).encodeToString(leaf.encoded) + "\n-----END CERTIFICATE-----\n"
        return TvIdentity(print, pem)
    }
}

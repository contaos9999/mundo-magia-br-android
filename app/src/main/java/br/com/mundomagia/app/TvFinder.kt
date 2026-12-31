package br.com.mundomagia.app

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.net.Inet4Address
import kotlinx.coroutines.delay

internal data class FoundTv(val brand: NativeTvBrand, val name: String, val ip: String)

internal fun tvBrandName(brand: NativeTvBrand) = when (brand) {
    NativeTvBrand.SAMSUNG -> "TV Samsung"; NativeTvBrand.LG_WEBOS -> "TV LG"; NativeTvBrand.ANDROID_TV -> "TV com Google"
}

/** Listens to the names televisions announce on the Wi-Fi. It never connects to them nor sends a command,
 * and what it finds only fills the address: certificate, PIN and confirmation continue the same. */
internal class TvFinder(context: Context, private val onFound: (FoundTv) -> Unit) : AutoCloseable {
    private val nsd = context.applicationContext.getSystemService(NsdManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    // Android resolves one service at a time.
    private val waiting = ArrayDeque<Pair<NsdServiceInfo, String>>()
    private var resolving = false
    private var closed = false

    fun start(): Boolean {
        val manager = nsd ?: return false
        for (type in listOf(GOOGLE, SAMSUNG, AIRPLAY)) {
            val listener = object : NsdManager.DiscoveryListener {
                override fun onServiceFound(info: NsdServiceInfo) { main.post { if (!closed && waiting.size < 32) { waiting.add(info to type); next() } } }
                override fun onServiceLost(info: NsdServiceInfo) = Unit
                override fun onDiscoveryStarted(kind: String) = Unit
                override fun onDiscoveryStopped(kind: String) = Unit
                override fun onStartDiscoveryFailed(kind: String, code: Int) { main.post { listeners.remove(this) } }
                override fun onStopDiscoveryFailed(kind: String, code: Int) = Unit
            }
            if (runCatching { manager.discoverServices(type, NsdManager.PROTOCOL_DNS_SD, listener) }.isSuccess) listeners += listener
        }
        return listeners.isNotEmpty()
    }

    @Suppress("DEPRECATION")
    private fun next() {
        if (closed || resolving) return
        val (info, type) = waiting.removeFirstOrNull() ?: return
        resolving = true
        fun done(resolved: NsdServiceInfo?) = main.post {
            resolving = false
            if (!closed) { resolved?.let { television(it, type) }?.let(onFound); next() }
        }
        try {
            nsd?.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(failed: NsdServiceInfo, code: Int) { done(null) }
                override fun onServiceResolved(resolved: NsdServiceInfo) { done(resolved) }
            })
        } catch (_: RuntimeException) { done(null) }
    }

    @Suppress("DEPRECATION")
    private fun television(info: NsdServiceInfo, type: String): FoundTv? {
        val address = info.host as? Inet4Address ?: return null
        val maker = info.attributes["manufacturer"]?.toString(Charsets.UTF_8)
        return identify(type, info.serviceName.orEmpty(), maker, address.hostAddress ?: return null)
    }

    override fun close() {
        closed = true; waiting.clear()
        listeners.forEach { listener -> runCatching { nsd?.stopServiceDiscovery(listener) } }
        listeners.clear()
    }

    companion object {
        const val GOOGLE = "_androidtvremote2._tcp"
        const val SAMSUNG = "_samsungmsf._tcp"
        const val AIRPLAY = "_airplay._tcp"
        /** A speaker or a computer may use AirPlay too: there the maker has to be written. */
        fun identify(type: String, name: String, maker: String?, ip: String): FoundTv? {
            val brand = when {
                type == GOOGLE -> NativeTvBrand.ANDROID_TV
                type == SAMSUNG || maker?.startsWith("Samsung", true) == true -> NativeTvBrand.SAMSUNG
                maker?.startsWith("LG", true) == true -> NativeTvBrand.LG_WEBOS
                else -> return null
            }
            if (NativeTvEndpoint.parse(brand, ip, "0".repeat(64)) == null) return null
            return FoundTv(brand, name.filterNot(Char::isISOControl).trim().take(60).ifBlank { tvBrandName(brand) }, ip)
        }
    }
}

@Composable
internal fun TvFinderPanel(stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority, onChoose: (NativeTvBrand, String) -> Unit) {
    val context = LocalContext.current
    val found = remember { mutableStateListOf<FoundTv>() }
    var search by remember { mutableStateOf<SecurityContext?>(null) }
    var looked by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(stopEpoch) { if (search != null && search?.generation != stopEpoch) search = null }
    LaunchedEffect(search) {
        val security = search ?: return@LaunchedEffect
        fun live() = authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY
        TvFinder(context) { tv -> if (live() && found.none { it.ip == tv.ip && it.brand == tv.brand } && found.size < 12) found += tv }.use { finder ->
            failed = !finder.start()
            if (!failed) for (i in 0 until 100) { if (!live()) break; delay(100) }
        }
        looked = true; search = null
    }
    MagicStepGuide("find_tv", tvSteps)
    Button(enabled = search == null, onClick = { onStopAll(); found.clear(); looked = false; search = authority.securityContext() },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (search != null) "Procurando..." else "Procurar minha TV") }
    PictureGrid(found) { tv -> PictureCard(tv.name, { onChoose(tv.brand, tv.ip) }, note = tvBrandName(tv.brand), highlighted = true) { HomePicture(HomeDrawing.TV) } }
    if (looked && found.isEmpty()) MagicGuidance(if (failed) "O celular não conseguiu procurar." else "Não achei nenhuma TV. Escolha a marca.",
        details = "Algumas TVs não anunciam o nome na rede. Confira se a TV está ligada e no mesmo Wi-Fi, ou escolha a marca e escreva o número dela.")
    AccessibleSectionTitle("Qual é a marca?", large = false)
    PictureGrid(NativeTvBrand.entries) { brand -> PictureCard(tvBrandName(brand), { onChoose(brand, "") }) { HomePicture(HomeDrawing.CONTROL) } }
}

internal val tvSteps = listOf(
    MagicStep("Ligue a televisão.") { phase -> homeDrawing(HomeDrawing.TV, Pen(this, center, size.height / 110f), phase) },
    MagicStep("A TV e o celular usam o mesmo Wi-Fi.") { phase ->
        homeDrawing(HomeDrawing.TV, Pen(this, center.copy(x = size.width * .24f), size.height / 150f), phase)
        homeDrawing(HomeDrawing.WIFI, Pen(this, center, size.height / 120f), phase)
        Pen(this, center.copy(x = size.width * .78f), size.height / 110f).let { it.box(DeviceGold, -17f, -32f, 34f, 64f); it.box(Color(0xFF12305A), -13f, -27f, 26f, 50f) }
    },
    MagicStep("Toque em Procurar ou escolha a marca.") { phase -> homeDrawing(HomeDrawing.SEARCH, Pen(this, center, size.height / 110f), phase) },
)

/** First page of every television: its number on the Wi-Fi. */
@Composable
internal fun TvAddressStep(brand: NativeTvBrand, ip: String, enabled: Boolean, onIp: (String) -> Unit) {
    AccessibleSectionTitle("Qual é o número da TV?", large = false)
    HomePicture(HomeDrawing.WIFI, Modifier.fillMaxWidth().height(96.dp))
    MagicGuidance(if (tvAddressOk(brand, ip)) "Número certo! Continue." else "Um adulto olha na TV: Configurações e Rede.",
        details = "O número se chama endereço IP e costuma começar com 192.168. Se você usou Procurar minha TV, ele já vem preenchido.")
    OutlinedTextField(ip, { onIp(it.filter { c -> c in '0'..'9' || c == '.' }.take(15)) }, label = { Text("Número da TV") }, singleLine = true, enabled = enabled,
        modifier = Modifier.fillMaxWidth(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), shape = MMBRControlShape)
}
internal fun tvAddressOk(brand: NativeTvBrand, ip: String) = NativeTvEndpoint.parse(brand, ip, "0".repeat(64)) != null

/** Second page: the television proves who it is. The two values must come from different places. */
@Composable
internal fun TvCertificateStep(brand: NativeTvBrand, ip: String, fingerprint: String, pem: String, enabled: Boolean, onFingerprint: (String) -> Unit, onPem: (String) -> Unit) {
    AccessibleSectionTitle("Esta TV é mesmo a nossa?", large = false)
    HomePicture(HomeDrawing.CERTIFICATE, Modifier.fillMaxWidth().height(96.dp))
    val match = remember(brand, ip, fingerprint, pem) { NativeTvEndpoint.parse(brand, ip, fingerprint)?.let { PinnedTvTrust.parse(it, pem) } != null }
    MagicGuidance(if (match) "Combinou! É a nossa TV." else if (fingerprint.isBlank() || pem.isBlank()) "Um adulto confere o documento da TV." else "Ainda não combinou. Confira os dois.",
        details = "O documento é o certificado da TV. O aplicativo só conversa com a TV se o certificado combinar com o código SHA-256. Pegue o código por outro caminho, sem copiar do mesmo lugar do certificado: é isso que impede outro aparelho de se passar pela TV.")
    OutlinedTextField(fingerprint, { onFingerprint(it.take(64)) }, label = { Text("Código SHA-256 conferido") }, enabled = enabled, modifier = Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(pem, { onPem(it.take(8192)) }, label = { Text("Certificado da TV (PEM)") }, enabled = enabled, maxLines = 4, modifier = Modifier.fillMaxWidth(), shape = MMBRControlShape)
}

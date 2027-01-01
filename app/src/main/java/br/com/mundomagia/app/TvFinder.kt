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
 * and what it finds only fills the address: the television still has to be accepted. */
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
internal fun TvFinderPanel(stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority, guide: Boolean, enabled: Boolean, onChoose: (FoundTv) -> Unit) {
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
    if (guide) MagicStepGuide("find_tv", tvSteps)
    Button(enabled = enabled && search == null, onClick = { onStopAll(); found.clear(); looked = false; search = authority.securityContext() },
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (search != null) "Procurando..." else if (guide) "Procurar minha TV" else "Procurar outra TV") }
    PictureGrid(found) { tv -> PictureCard(tv.name, { search = null; onChoose(tv) }, enabled, note = tvBrandName(tv.brand), highlighted = true) { HomePicture(HomeDrawing.TV) } }
    if (looked && found.isEmpty()) MagicGuidance(if (failed) "O celular não conseguiu procurar." else "Não achei nenhuma TV. Ela está ligada e no mesmo Wi-Fi?",
        details = "Algumas TVs não anunciam o nome na rede. Nesse caso, um adulto escolhe a marca e escreve o número da TV, logo abaixo.")
    if (looked && found.isEmpty()) TvByNumber(enabled, onChoose) else AdultTools("Escrever o número da TV") { TvByNumber(enabled, onChoose) }
}

/** For the television that does not announce itself. */
@Composable
private fun TvByNumber(enabled: Boolean, onChoose: (FoundTv) -> Unit) {
    var brand by remember { mutableStateOf<NativeTvBrand?>(null) }
    var ip by remember { mutableStateOf("") }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        AccessibleSectionTitle("Qual é a marca?", large = false)
        PictureGrid(NativeTvBrand.entries) { one -> PictureCard(tvBrandName(one), { brand = one }, enabled, highlighted = brand == one) { HomePicture(HomeDrawing.CONTROL) } }
        MagicGuidance("Um adulto olha na TV: Configurações e Rede.", details = "O número se chama endereço IP e costuma começar com 192.168.")
        OutlinedTextField(ip, { ip = it.filter { c -> c in '0'..'9' || c == '.' }.take(15) }, label = { Text("Número da TV") }, singleLine = true, enabled = enabled,
            modifier = Modifier.fillMaxWidth(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal), shape = MMBRControlShape)
        val chosen = brand
        Button(enabled = enabled && chosen != null && tvAddressOk(chosen, ip), onClick = { if (chosen != null) onChoose(FoundTv(chosen, tvBrandName(chosen), ip)) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Usar este número") }
    }
}
internal fun tvAddressOk(brand: NativeTvBrand, ip: String) = NativeTvEndpoint.parse(brand, ip, "0".repeat(64)) != null

internal val tvSteps = listOf(
    MagicStep("Ligue a televisão.") { phase -> homeDrawing(HomeDrawing.TV, Pen(this, center, size.height / 110f), phase) },
    MagicStep("A TV e o celular usam o mesmo Wi-Fi.") { phase ->
        homeDrawing(HomeDrawing.TV, Pen(this, center.copy(x = size.width * .24f), size.height / 150f), phase)
        homeDrawing(HomeDrawing.WIFI, Pen(this, center, size.height / 120f), phase)
        Pen(this, center.copy(x = size.width * .78f), size.height / 110f).let { it.box(DeviceGold, -17f, -32f, 34f, 64f); it.box(Color(0xFF12305A), -13f, -27f, 26f, 50f) }
    },
    MagicStep("Toque em Procurar minha TV.") { phase -> homeDrawing(HomeDrawing.SEARCH, Pen(this, center, size.height / 110f), phase) },
)

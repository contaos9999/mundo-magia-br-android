package br.com.mundomagia.app

import android.content.Context
import android.net.nsd.NsdServiceInfo
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.net.Inet4Address
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject

/** A lamp as the house calls it. */
internal data class HouseLamp(val entity: String, val name: String) {
    companion object {
        fun fromStates(body: String): List<HouseLamp> {
            val rows = JSONArray(body)
            return (0 until rows.length()).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val id = row.optString("entity_id")
                if (!id.startsWith("light.") || HomeEndpoint.parse("https://192.168.0.1", id) == null) null
                else HouseLamp(id, clean(row.optJSONObject("attributes")?.optString("friendly_name").orEmpty(), id))
            }.distinctBy { it.entity }.sortedBy { it.name.lowercase() }.take(200)
        }
        fun clean(name: String, id: String) = name.filterNot(Char::isISOControl).trim().take(60).ifBlank { id.substringAfter('.').replace('_', ' ') }
    }
}

/** The lamps chosen by an adult, for one profile. The key of the house stays in the vault, one lock for each lamp. */
internal data class LampHouse(val base: String, val lamps: List<HouseLamp>)

internal class LampBook(context: Context, private val profile: String?) {
    private val prefs = context.applicationContext.getSharedPreferences("known_lamps", Context.MODE_PRIVATE)
    private val key get() = "house:" + profile.orEmpty()
    fun read(): LampHouse? = runCatching {
        val saved = JSONObject(prefs.getString(key, null) ?: return null)
        val base = saved.getString("base"); val rows = saved.getJSONArray("lamps")
        val lamps = (0 until rows.length()).map { rows.getJSONObject(it) }.map { HouseLamp(it.getString("entity"), HouseLamp.clean(it.getString("name"), it.getString("entity"))) }
            .filter { HomeEndpoint.parse(base, it.entity)?.base == base }
        LampHouse(base, lamps).takeIf { lamps.isNotEmpty() }
    }.getOrNull()
    fun save(house: LampHouse?): Boolean = prefs.saved {
        if (house == null || house.lamps.isEmpty()) remove(key)
        else putString(key, JSONObject().put("base", house.base).put("lamps", JSONArray(house.lamps.map { JSONObject().put("entity", it.entity).put("name", it.name) })).toString())
    }
}

/** A house that announced itself. [base] is null when its address has no lock (https), and then the key is never sent. */
internal data class FoundHouse(val name: String, val base: String?) {
    companion object {
        const val TYPE = "_home-assistant._tcp"
        fun identify(name: String, addresses: List<String?>, ip: String?, port: Int): FoundHouse {
            val told = addresses.filterNotNull().firstNotNullOfOrNull { HomeEndpoint.parse(it, "light.probe")?.base }
            val locked = addresses.any { it?.startsWith("https://") == true }
            return FoundHouse(name.filterNot(Char::isISOControl).trim().take(60).ifBlank { "Casa" }, told ?: if (locked && ip != null) HomeEndpoint.parse("https://$ip:$port", "light.probe")?.base else null)
        }
        @Suppress("DEPRECATION")
        fun of(info: NsdServiceInfo): FoundHouse {
            fun text(key: String) = info.attributes[key]?.toString(Charsets.UTF_8)
            return identify(text("location_name") ?: info.serviceName.orEmpty(), listOf(text("internal_url"), text("base_url")), (info.host as? Inet4Address)?.hostAddress, info.port)
        }
    }
}

/** Finds the house, asks its key once and then every lamp is one tap. */
@Composable
internal fun HouseLampsPanel(stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority, tls: okhttp3.tls.HandshakeCertificates? = null) {
    val context = LocalContext.current
    val profile = authority.securityContext().profileId
    val book = remember(profile) { LampBook(context, profile) }
    val vault = remember(context) { HomeAssistantCredentialVault(context) }
    val owner = LocalDeviceOwner.current
    val scope = rememberCoroutineScope()
    var house by remember(profile) { mutableStateOf(book.read()) }
    var adding by remember(profile) { mutableStateOf(false) }
    var base by remember(profile) { mutableStateOf("") }
    val found = remember { mutableStateListOf<FoundHouse>() }
    var searching by remember { mutableStateOf<SecurityContext?>(null) }
    var looked by remember { mutableStateOf(false) }
    val secret = remember(profile) { SecretText() }
    var token by secret
    var offered by remember(profile) { mutableStateOf<List<HouseLamp>>(emptyList()) }
    val chosen = remember(profile) { mutableStateListOf<HouseLamp>() }
    var asked by remember { mutableStateOf<HouseLamp?>(null) }
    var forgetting by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val notice = remember { NoticeState("") }
    var status by notice
    fun clear() { token = ""; offered = emptyList(); chosen.clear() }
    LaunchedEffect(stopEpoch) { if (!busy) { asked = null; forgetting = false; if (searching?.generation != stopEpoch) searching = null } }
    LaunchedEffect(searching) {
        val security = searching ?: return@LaunchedEffect
        fun live() = authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY
        val started = ServiceFinder(context, listOf(FoundHouse.TYPE)) { info, _ -> FoundHouse.of(info).let { if (live() && it !in found && found.size < 6) found += it } }.use { finder ->
            finder.start().also { if (it) for (i in 0 until 80) { if (!live() || found.isNotEmpty() && i > 20) break; delay(100) } }
        }
        found.singleOrNull()?.base?.let { base = it }
        looked = true; searching = null
        if (!started) status = "O celular não conseguiu procurar."
    }
    /** One permission for one conversation with the house. */
    suspend fun <T> RequestSteps.allowed(access: ProtectedScope, target: String, verified: Boolean = false, work: (ProtectedSessionAuthority.Grant, SecurityContext) -> T): T? {
        val grant = issue(access, target, verified) ?: return null
        val security = authority.securityContext()
        return try { withContext(Dispatchers.IO) { work(grant, security) } } finally { finish(grant) }
    }
    fun working(block: suspend RequestSteps.() -> Unit) {
        if (busy) return
        busy = true; status = ""; onStopAll()
        val steps = RequestSteps(authority)
        scope.launch { try { steps.block() } catch (e: CancellationException) { throw e } catch (_: Exception) { status = "A casa não respondeu. Tente de novo." } finally { busy = false } }
    }
    fun transport(key: CharArray, grant: ProtectedSessionAuthority.Grant, security: SecurityContext, access: ProtectedScope, target: String) =
        HomeAssistantTransport(key, { authority.decisionForContext(grant, access, target, security) == PolicyDecision.ALLOW }, tls, HomeRequestGate(authority, grant, access, target, security))
    fun look() = working {
        val address = HomeEndpoint.parse(base, "light.probe")?.base
        if (address == null) { status = "Este endereço não serve. Ele começa com https e usa o número da casa."; return@working }
        val key = token.toCharArray(); val target = protectedActionTarget(address, "lights")
        try {
            val lamps = allowed(ProtectedScope.HOME_ASSISTANT_READ, target) { grant, security ->
                check(authority.beginOnceForContext(grant, ProtectedScope.HOME_ASSISTANT_READ, target, security))
                transport(key, grant, security, ProtectedScope.HOME_ASSISTANT_READ, target).lights(address)
            }
            base = address; offered = lamps.orEmpty(); chosen.clear(); chosen.addAll(offered)
            status = when { lamps == null -> "A casa não aceitou. Confira o endereço e a chave."; lamps.isEmpty() -> "A casa respondeu, mas não tem lâmpadas."; else -> "Achei ${lamps.size} lâmpadas. Escolha quais vão brilhar aqui." }
        } finally { key.fill('\u0000') }
    }
    fun keep() = working {
        val answer = owner.confirm("Guardar a chave da casa")
        if (answer != DeviceOwnerAnswer.CONFIRMED) { status = answer.message; return@working }
        // The phone asked for the finger: the work starts in a new session.
        onStopAll(); val steps = RequestSteps(authority)
        val key = token.toCharArray(); val lamps = chosen.toList()
        try {
            val kept = lamps.filter { lamp ->
                val endpoint = HomeEndpoint.parse(base, lamp.entity) ?: return@filter false
                steps.allowed(ProtectedScope.HOME_ASSISTANT_CREDENTIAL, haCredentialTarget(endpoint, true), true) { grant, security -> vault.saveAuthorized(endpoint, key, authority, grant, security) } == true
            }
            val before = book.read()?.takeIf { it.base == base }?.lamps.orEmpty()
            if (kept.size == lamps.size && book.save(LampHouse(base, (before + kept).distinctBy { it.entity }))) { clear(); adding = false; status = "Pronto! Agora é só tocar na lâmpada." }
            else status = "Nem todas as lâmpadas foram guardadas. Tente de novo."
            house = book.read()
        } finally { key.fill('\u0000') }
    }
    fun power(lamp: HouseLamp, on: Boolean) = working {
        val endpoint = house?.base?.let { HomeEndpoint.parse(it, lamp.entity) } ?: return@working
        val operation = if (on) HomeOperation.TURN_ON else HomeOperation.TURN_OFF
        val target = protectedActionTarget(endpoint.base, endpoint.entity, operation.name); val access = ProtectedScope.HOME_ASSISTANT_POWER
        val result = allowed(access, target) { grant, security ->
            val key = vault.readForOperation(endpoint, operation, authority, grant, security) ?: return@allowed null
            try { ExplicitHomeAction.execute(endpoint, operation, authority, grant, transport(key, grant, security, access, target)) } finally { key.fill('\u0000') }
        }
        status = when (result?.result) {
            HomeResult.CONFIRMED -> if (on) "${lamp.name} acendeu!" else "${lamp.name} apagou."
            HomeResult.REQUESTED_UNCONFIRMED -> "Não sei se funcionou. Olhe a lâmpada."
            null -> "A chave desta lâmpada sumiu. Um adulto pode juntar a casa de novo."
            else -> "A lâmpada não respondeu."
        }
    }
    fun forget() = working {
        val old = house ?: return@working
        val answer = owner.confirm("Apagar a chave da casa")
        if (answer != DeviceOwnerAnswer.CONFIRMED) { status = answer.message; return@working }
        onStopAll(); val steps = RequestSteps(authority)
        val left = old.lamps.filterNot { lamp ->
            val endpoint = HomeEndpoint.parse(old.base, lamp.entity) ?: return@filterNot true
            steps.allowed(ProtectedScope.HOME_ASSISTANT_CREDENTIAL, haCredentialTarget(endpoint, false), true) { grant, security -> vault.revokeAuthorized(endpoint, authority, grant, security) } == true
        }
        val saved = book.save(LampHouse(old.base, left)); house = book.read()
        status = if (saved && left.isEmpty()) "Esqueci a casa e a chave dela." else "Nem tudo foi apagado. Tente de novo."
    }

    val home = house
    androidx.activity.compose.BackHandler(offered.isNotEmpty() || adding && home != null) { if (!busy) { if (offered.isEmpty()) adding = false; clear() } }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        if (home != null && !adding) {
            AccessibleSectionTitle("As luzes da casa", large = false)
            PictureGrid(home.lamps) { lamp -> PictureCard(lamp.name, { asked = lamp }, !busy) { HomePicture(HomeDrawing.LAMP) } }
            AdultTools("Ajustes da casa") {
                OutlinedButton(onClick = { adding = true; base = home.base; clear() }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Juntar mais lâmpadas") }
                OutlinedButton(onClick = { forgetting = true }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Esquecer a casa") }
            }
        } else if (offered.isNotEmpty()) {
            AccessibleSectionTitle("Quais lâmpadas?", large = false)
            MagicGuidance("Toque para escolher.")
            PictureGrid(offered) { lamp -> PictureCard(lamp.name, { if (!chosen.remove(lamp)) chosen += lamp }, !busy, highlighted = lamp in chosen, chosen = lamp in chosen) { HomePicture(if (lamp in chosen) HomeDrawing.LAMP else HomeDrawing.LAMP_OFF) } }
            Button(onClick = ::keep, enabled = !busy && chosen.isNotEmpty(), modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Usar estas lâmpadas") }
            OutlinedButton(onClick = ::clear, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Voltar") }
        } else {
            MagicGuidance("Chame um adulto para juntar a casa.", details = "No Home Assistant, abra o seu perfil, entre em Segurança e crie um token de acesso de longa duração. Copie e cole aqui. A chave fica cifrada neste celular, só para as lâmpadas escolhidas, e não entra na cópia de segurança. A chave só é enviada a um endereço com cadeado (https) e certificado válido.")
            Button(onClick = { onStopAll(); found.clear(); looked = false; status = ""; searching = authority.securityContext() }, enabled = !busy && searching == null, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (searching != null) "Procurando..." else "Procurar minha casa") }
            found.forEach { one ->
                PictureCard(one.name, { one.base?.let { base = it } }, !busy && one.base != null, note = if (one.base == null) "O endereço dela não tem cadeado (https)" else null, highlighted = one.base != null && one.base == base) { HomePicture(HomeDrawing.HUB) }
            }
            if (looked && found.isEmpty()) MagicGuidance("Não achei a casa. Escreva o endereço dela.")
            OutlinedTextField(base, { base = it.take(100) }, label = { Text("Endereço da casa (https)") }, enabled = !busy, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = MMBRControlShape)
            SecretField(secret, "Cole a chave da casa", 2048, !busy)
            Button(onClick = ::look, enabled = !busy && base.isNotBlank() && token.isNotBlank() && token.none { it.isWhitespace() || it.isISOControl() }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Mostrar as lâmpadas") }
            if (home != null) OutlinedButton(onClick = { adding = false; clear() }, enabled = !busy, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Voltar") }
        }
        NoticeText(status, revision = notice.revision, persistent = busy)
    }
    asked?.let { lamp -> LampQuestion(lamp.name, { asked = null }) { on -> asked = null; power(lamp, on) } }
    if (forgetting) MagicConfirmDialog(onDismissRequest = { forgetting = false }, title = { Text("Tem certeza?") }, text = { Text("Vou esquecer a casa e apagar a chave dela.") },
        confirmButton = { Button(onClick = { forgetting = false; forget() }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Sim, esquecer") } },
        dismissButton = { TextButton(onClick = { forgetting = false }) { Text("Não") } })
}

/** The lamp was touched: what happens next is the confirmation. */
@Composable
internal fun LampQuestion(name: String, onClose: () -> Unit, onPower: (Boolean) -> Unit) = MagicConfirmDialog(onDismissRequest = onClose, title = { Text(name) },
    text = { Text("Tem certeza? A luz de verdade vai mudar.") },
    confirmButton = {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Button(onClick = { onPower(true) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Acender") }
            Button(onClick = { onPower(false) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Apagar") }
        }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Deixar como está") } })

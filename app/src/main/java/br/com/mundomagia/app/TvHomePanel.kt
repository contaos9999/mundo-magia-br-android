package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*

/** The televisions of the house: search, pick, accept on the television. Then, two big buttons. */
@Composable
internal fun TvHomePanel(stopEpoch: Int, onStopAll: () -> Unit, authority: ProtectedSessionAuthority) {
    val context = LocalContext.current
    val book = remember(context) { TvBook(context) }
    val keeper = remember(context) { TvKeeper(context) }
    val scope = rememberCoroutineScope()
    var mine by remember { mutableStateOf(book.all()) }
    var meeting by remember { mutableStateOf<FoundTv?>(null) }
    var question by remember { mutableStateOf<Pair<KnownTv, TvOrder>?>(null) }
    var working by remember { mutableStateOf<Job?>(null) }
    val active = remember { AtomicBoolean(false) }
    var session by remember { mutableStateOf<Int?>(null) }
    var code by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf<CompletableDeferred<String>?>(null) }
    val notice = remember { NoticeState("") }
    var status by notice
    fun cancel() { active.set(false); waiting?.cancel(); waiting = null; code = ""; question = null }
    LaunchedEffect(stopEpoch) { if (session != stopEpoch) cancel() }
    DisposableEffect(Unit) { onDispose { cancel() } }

    fun talk(order: TvOrder, brand: NativeTvBrand, ip: String, identity: String, work: suspend (VersionedOperationGate) -> TvAnswer) {
        if (working != null) return
        onStopAll()
        val security = authority.securityContext(); val generation = security.generation
        session = generation; active.set(true); status = ""
        val target = protectedActionTarget(brand.name, ip, identity, order.name)
        working = scope.launch {
            val grant = authority.issue(generation, order.scope, target, active.get())
            try {
                val gate = VersionedOperationGate(authority, grant, security, order.scope, target) { active.get() }
                val answer = if (gate.begin()) work(gate) else TvAnswer("O pedido não foi aceito.")
                if (active.get() && authority.generation() == generation) { status = answer.text; if (answer.done) meeting = null }
            } catch (_: TimeoutCancellationException) { status = "O tempo acabou. Tente de novo." }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = "A TV não confirmou." }
            finally { authority.revoke(grant); cancel(); mine = book.all(); working = null }
        }
    }
    fun order(tv: KnownTv, order: TvOrder) = talk(order, tv.brand, tv.ip, tv.fingerprint) { gate -> keeper.order(tv, order, gate) }
    fun meet(found: FoundTv) = talk(TvOrder.MEET, found.brand, found.ip, "") { gate ->
        keeper.meet(found, gate) {
            withContext(Dispatchers.Main) {
                val typed = CompletableDeferred<String>(); waiting = typed
                try { withTimeout(90_000) { typed.await() } } finally { waiting = null; code = "" }
            }
        }
    }

    val busy = working != null
    val one = meeting
    androidx.activity.compose.BackHandler(one != null) { if (busy) { onStopAll(); cancel() }; meeting = null; status = "" }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
        if (one != null) TvMeetingPage(one, busy, waiting != null, code, { code = it }, { waiting?.complete(code) }, { meet(one) }) { meeting = null; status = "" }
        else {
            mine.forEach { tv -> KnownTvCard(tv, !busy, { order(tv, TvOrder.READ) }) { question = tv to it } }
            TvFinderPanel(stopEpoch, onStopAll, authority, mine.isEmpty(), !busy) { meeting = it; status = "" }
        }
        if (busy) OutlinedButton(onClick = { onStopAll(); cancel(); status = "Cancelado. Um pedido já enviado ainda pode acontecer." }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Cancelar") }
        NoticeText(status, revision = notice.revision, persistent = busy)
    }
    question?.let { (tv, what) ->
        MagicConfirmDialog(onDismissRequest = { question = null }, title = { Text("Tem certeza?") },
            text = { Text(when (what) {
                TvOrder.ON -> "Vou ligar ${tv.name}."
                TvOrder.OFF -> "Vou desligar ${tv.name}. Alguém pode estar assistindo."
                else -> "Vou esquecer ${tv.name}. Para usar de novo, é só procurar."
            }) },
            confirmButton = { Button(onClick = { question = null; order(tv, what) }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(when (what) { TvOrder.ON -> "Sim, ligar"; TvOrder.OFF -> "Sim, desligar"; else -> "Sim, esquecer" }) } },
            dismissButton = { TextButton(onClick = { question = null }) { Text("Não") } })
    }
}

@Composable
private fun KnownTvCard(tv: KnownTv, enabled: Boolean, onLook: () -> Unit, onAsk: (TvOrder) -> Unit) = MMBRSectionCard(tv.name) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
        HomePicture(HomeDrawing.TV, Modifier.fillMaxWidth().height(190.dp))
        Button(enabled = enabled, onClick = { onAsk(TvOrder.ON) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Ligar a TV", style = MaterialTheme.typography.titleMedium) }
        Button(enabled = enabled, onClick = { onAsk(TvOrder.OFF) }, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Desligar a TV", style = MaterialTheme.typography.titleMedium) }
        OutlinedButton(enabled = enabled, onClick = onLook, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Ver se está ligada") }
        AdultTools("Ajustes de ${tv.name}") {
            Text("${tvBrandName(tv.brand)}, número ${tv.ip}. Para conferir a identidade por outro caminho, compare o código SHA-256 do certificado: ${tv.fingerprint.chunked(4).joinToString(" ")}", style = MaterialTheme.typography.bodyMedium.merge(JustifiedParagraph))
            OutlinedButton(enabled = enabled, onClick = { onAsk(TvOrder.FORGET) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Esquecer esta TV") }
        }
    }
}

@Composable
private fun TvMeetingPage(tv: FoundTv, busy: Boolean, asking: Boolean, code: String, onCode: (String) -> Unit, onSend: () -> Unit, onMeet: () -> Unit, onBack: () -> Unit) {
    AccessibleSectionTitle(tv.name, large = false)
    HomePicture(if (busy) HomeDrawing.LINK else HomeDrawing.TV, Modifier.fillMaxWidth().height(190.dp))
    when {
        asking -> {
            MagicGuidance("Digite o código que apareceu na TV.")
            OutlinedTextField(code, { onCode(it.filter { c -> c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' }.take(6)) }, label = { Text("Código que apareceu na TV") }, singleLine = true,
                modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), shape = MMBRControlShape)
            Button(enabled = code.length == 6, onClick = onSend, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Pronto") }
        }
        busy -> MagicGuidance(if (tv.brand == NativeTvBrand.ANDROID_TV) "Olhe a TV. Um código vai aparecer." else "Olhe a TV. Escolha Permitir com o controle dela.")
        else -> {
            MagicGuidance("Esta é a TV da nossa casa?", details = "Faça isto só no Wi-Fi de casa. No primeiro encontro o aplicativo guarda a identidade da TV. Depois, se outro aparelho tentar se passar por ela, nada é enviado e um aviso aparece. Samsung e LG pedem para aceitar com o controle; a TV com Google mostra um código.")
            Button(onClick = onMeet, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Sim, conectar") }
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Não, voltar") }
        }
    }
}

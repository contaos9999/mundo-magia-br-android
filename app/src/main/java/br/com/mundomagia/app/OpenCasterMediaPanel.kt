package br.com.mundomagia.app

import android.media.AudioManager
import android.os.SystemClock
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.mundomagia.domain.*
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*

/** Optional local library. This screen has no gesture, scoring, BLE or residential output. */
@Composable
internal fun OpenCasterMediaPanel(
    authority: ProtectedSessionAuthority,
    stopEpoch: Int,
    motionAllowed: Boolean,
    storageRoot: File? = null,
) {
    val context = LocalContext.current
    val root = storageRoot ?: File(context.noBackupFilesDir, "opencaster_media_v1")
    val pack = remember(root) { OpenCasterMediaPack(root) }
    val names = remember { CanonicalSpell62.records.associate { it.spell.id to setOf(it.spell.name) } }
    val scope = rememberCoroutineScope()
    var installed by remember(pack) { mutableStateOf<OpenCasterMediaPack.Installed?>(null) }
    var loading by remember(pack) { mutableStateOf(true) }
    var refresh by remember(pack) { mutableIntStateOf(0) }
    var authorized by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf<Job?>(null) }
    var operationContext by remember { mutableStateOf<SecurityContext?>(null) }
    var notice by remember { mutableStateOf("") }
    val progress = remember { AtomicLong(0L) }
    var processed by remember { mutableLongStateOf(0L) }
    var category by remember { mutableStateOf<OpenCasterMediaPack.Kind?>(null) }
    var query by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<MediaPreviewRequest?>(null) }
    val currentMotion by rememberUpdatedState(motionAllowed)
    val index = remember(installed, names) { installed?.let { OpenCasterMediaCatalog(it, names) } }

    fun local(security: SecurityContext?) = authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY

    LaunchedEffect(pack, refresh) {
        loading = true
        installed = withContext(Dispatchers.IO) { pack.installed() }
        loading = false
    }
    LaunchedEffect(stopEpoch, motionAllowed) {
        if (operationContext?.let { !local(it) } == true) operation?.cancel()
        if (preview?.let { !local(it.security) || !motionAllowed } == true) preview = null
    }
    LaunchedEffect(importing) {
        while (importing) {
            processed = progress.get()
            delay(250)
        }
    }
    DisposableEffect(pack) {
        onDispose { operation?.cancel() }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && authorized && !busy && !loading && installed == null) {
            val security = authority.securityContext()
            if (!local(security)) {
                notice = "Contexto local indisponível."
            } else {
                busy = true
                importing = true
                operationContext = security
                progress.set(0L)
                processed = 0L
                notice = "Autenticando e importando o pacote local."
                operation = scope.launch {
                    try {
                        val job = checkNotNull(currentCoroutineContext()[Job])
                        val result = withContext(Dispatchers.IO) {
                            context.contentResolver.openInputStream(uri)?.use { input ->
                                pack.install(input, { !job.isActive || !local(security) }, progress::set)
                            } ?: error("Arquivo indisponível")
                        }
                        if (local(security)) {
                            installed = result
                            notice = "Pacote autenticado. Biblioteca disponível offline."
                        } else notice = "Sessão encerrada. Atualize a biblioteca para conferir a instalação."
                    } catch (e: CancellationException) {
                        notice = "Importação interrompida. Atualize a biblioteca antes de tentar novamente."
                        throw e
                    } catch (_: OpenCasterMediaPack.Cancelled) {
                        notice = "Importação interrompida. Atualize a biblioteca para conferir o estado."
                    } catch (_: Exception) {
                        notice = "Não foi possível importar. Confira a integridade, o espaço e se já existe uma instalação."
                    } finally {
                        importing = false
                        busy = false
                        operationContext = null
                        operation = null
                    }
                }
            }
        }
    }

    fun startPreview(item: OpenCasterMediaPack.Media) {
        val security = authority.securityContext()
        if (busy || preview != null || !currentMotion || !local(security) || item.file.extension != "mp4") return
        busy = true
        operationContext = security
        notice = "Verificando o vídeo selecionado."
        operation = scope.launch {
            try {
                val verified = withContext(Dispatchers.IO) { pack.verify(item) }
                if (verified && local(security) && currentMotion) {
                    preview = MediaPreviewRequest(item, security)
                    notice = "Demonstração local sem som; não confirma um feitiço."
                } else notice = "Vídeo indisponível, alterado ou não autorizado no contexto atual."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "Não foi possível verificar o vídeo."
            } finally {
                busy = false
                operationContext = null
                operation = null
            }
        }
    }

    AccessibleSectionTitle("Central Multimídia Magic Caster", large = true)
    Text("Pacote adicional opcional. A biblioteca canônica de sons e narrações permanece independente.")
    Text("Os arquivos ficam no armazenamento do aplicativo, fora do backup. Não são enviados ao GitHub.")
    if (loading) Text("Consultando biblioteca local…")
    else if (installed == null) {
        Text("Nenhum pacote adicional disponível.")
        AccessibleCheckbox("Tenho autorização de uso dos arquivos que vou importar", authorized, !busy, { authorized = it })
        OutlinedButton(
            enabled = authorized && !busy,
            modifier = Modifier.testTag("opencaster-import"),
            onClick = { picker.launch(arrayOf("application/zip", "application/octet-stream")) },
        ) { Text("Importar ZIP autorizado") }
    }
    OutlinedButton(enabled = !busy && !loading && preview == null, onClick = { refresh++ }) { Text("Atualizar biblioteca") }
    if (importing) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Processados: " + processed / (1024L * 1024L) + " MiB (leitura e extração).")
    }
    if (busy) OutlinedButton(onClick = { operation?.cancel() }) { Text("Cancelar operação multimídia") }
    if (notice.isNotEmpty()) Text(notice)
    if (!motionAllowed) Text("Movimento reduzido: prévias de vídeo desativadas.")
    preview?.let { request ->
        key(request) {
            Text("Demonstração: " + request.media.subject.replace('_', ' '))
            MutedMediaPreview(request, authority, motionAllowed) { message ->
                preview = null
                notice = message
            }
            OutlinedButton(onClick = { preview = null; notice = "Demonstração encerrada." }) { Text("Parar vídeo") }
        }
    }
    index?.let { catalog ->
        Text("Arquivos audiovisuais disponíveis: " + catalog.items.size)
        Text("Patronos com identificação inequívoca: " + catalog.patronuses.size)
        Text("A presença no catálogo não comprova decodificação em todos os dispositivos.")
        FilterChip(selected = category == null, onClick = { category = null; offset = 0 }, label = { Text("Todos") })
        for (kind in OpenCasterMediaPack.Kind.entries) {
            if (catalog.count(kind) > 0) FilterChip(
                selected = category == kind,
                onClick = { category = kind; offset = 0 },
                label = { Text(mediaKindTitle(kind) + " (" + catalog.count(kind) + ")") },
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(128); offset = 0 },
            label = { Text("Buscar mídia") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val page = remember(catalog, category, query, offset) { catalog.browse(category, query, offset, 20) }
        Text("Resultados: " + page.total)
        page.items.forEach { item ->
            val title = item.media.subject.replace('_', ' ')
            Text(title + " · " + mediaKindTitle(item.media.kind))
            item.spellId?.let { Text("Feitiço canônico: " + it) }
            if (item.media.file.extension == "mp4") {
                OutlinedButton(enabled = motionAllowed && !busy && preview == null, onClick = { startPreview(item.media) }) {
                    Text("Ver " + title)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = offset > 0, onClick = { offset = (offset - 20).coerceAtLeast(0) }) { Text("Anterior") }
            OutlinedButton(enabled = offset + 20 < page.total, onClick = { offset += 20 }) { Text("Próxima") }
        }
    }
}

private data class MediaPreviewRequest(val media: OpenCasterMediaPack.Media, val security: SecurityContext)

private fun mediaKindTitle(kind: OpenCasterMediaPack.Kind) = when (kind) {
    OpenCasterMediaPack.Kind.SPELL_SOUND -> "Sons de feitiços"
    OpenCasterMediaPack.Kind.SPELL_VIDEO -> "Vídeos de feitiços"
    OpenCasterMediaPack.Kind.PATRONUS -> "Patronos"
    OpenCasterMediaPack.Kind.MISHAP -> "Falhas"
    OpenCasterMediaPack.Kind.CELEBRATION -> "Celebrações"
    OpenCasterMediaPack.Kind.DUEL_INTRO -> "Abertura de duelo"
    OpenCasterMediaPack.Kind.WAKE -> "Despertar"
    OpenCasterMediaPack.Kind.MOVEMENT -> "Movimento"
    OpenCasterMediaPack.Kind.HOUSE -> "Casas"
    OpenCasterMediaPack.Kind.SUPPLEMENTAL -> "Suplementares"
}

/** Explicit, silent educational preview only; no second confirmation-audio path. */
@Composable
private fun MutedMediaPreview(
    request: MediaPreviewRequest,
    authority: ProtectedSessionAuthority,
    motionAllowed: Boolean,
    onFinish: (String) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val motion by rememberUpdatedState(motionAllowed)
    val finishCallback by rememberUpdatedState(onFinish)
    val view = remember(request, context) { VideoView(context) }
    val ended = remember(request, view) { AtomicBoolean(false) }
    fun live() = !ended.get() && motion &&
        owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        authority.decisionForLocalContext(request.security) == PolicyDecision.LOCAL_ONLY
    fun finish(message: String) {
        if (ended.compareAndSet(false, true)) {
            runCatching { view.stopPlayback() }
            finishCallback(message)
        }
    }
    DisposableEffect(view, owner, request) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY)
                finish("Demonstração encerrada ao sair do primeiro plano.")
        }
        owner.lifecycle.addObserver(observer)
        try {
            view.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE)
            view.setOnPreparedListener { player ->
                if (live()) {
                    player.setVolume(0f, 0f)
                    player.isLooping = false
                    view.start()
                } else finish("Demonstração revogada.")
            }
            view.setOnCompletionListener { finish("Demonstração concluída.") }
            view.setOnErrorListener { _, _, _ -> finish("Vídeo incompatível ou indisponível."); true }
            if (live()) view.setVideoPath(request.media.file.absolutePath) else finish("Demonstração indisponível.")
        } catch (_: RuntimeException) {
            finish("Não foi possível preparar a demonstração.")
        }
        onDispose {
            ended.set(true)
            owner.lifecycle.removeObserver(observer)
            view.setOnPreparedListener(null)
            view.setOnCompletionListener(null)
            view.setOnErrorListener(null)
            runCatching { view.stopPlayback() }
        }
    }
    LaunchedEffect(view, request) {
        val start = SystemClock.elapsedRealtime()
        while (!ended.get()) {
            if (!live() || SystemClock.elapsedRealtime() - start > 120_000L) {
                finish("Demonstração encerrada por contexto ou limite de tempo.")
                break
            }
            delay(50)
        }
    }
    AndroidView(
        factory = { view },
        modifier = Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = "Vídeo demonstrativo sem som" },
    )
}

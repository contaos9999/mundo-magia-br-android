package br.com.mundomagia.app

import android.media.AudioManager
import android.os.SystemClock
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.platform.LocalConfiguration
import android.media.MediaPlayer
import android.util.Log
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
    speech: LocalSpeechLab? = null,
    initialSpellId: String? = null,
) {
    val context = LocalContext.current
    val root = storageRoot ?: File(context.noBackupFilesDir, "opencaster_media_v1")
    val pack = remember(root) { OpenCasterMediaPack(root) }
    val bundledVideos = remember(context) { V3nSpellVideoLibrary(context) }
    val names = remember { CanonicalSpell62.records.associate { it.spell.id to setOf(it.spell.name) } }
    val scope = rememberCoroutineScope()
    var installed by remember(pack) { mutableStateOf<OpenCasterMediaPack.Installed?>(null) }
    var diagnostics by remember(pack) { mutableStateOf<OpenCasterLibraryMaintenance.Diagnostics?>(null) }
    var loading by remember(pack) { mutableStateOf(true) }
    var refresh by remember(pack) { mutableIntStateOf(0) }
    val profileId = authority.securityContext().profileId
    var authorized by remember(profileId) { mutableStateOf(false) }
    var pickerRequest by remember { mutableStateOf<MediaImportRequest?>(null) }
    var busy by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf<Job?>(null) }
    var operationContext by remember { mutableStateOf<SecurityContext?>(null) }
    val noticeState=remember{NoticeState("")};var notice by noticeState
    val progress = remember { AtomicLong(0L) }
    var processed by remember { mutableLongStateOf(0L) }
    var spellFilter by remember(initialSpellId) { mutableStateOf(initialSpellId) }
    var category by remember { mutableStateOf<OpenCasterMediaPack.Kind?>(null) }
    var query by remember { mutableStateOf("") }
    var offset by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<MediaPreviewRequest?>(null) }
    val currentMotion by rememberUpdatedState(motionAllowed)
    val index = remember(installed, names) { installed?.let { OpenCasterMediaCatalog(it, names) } }
    val preferenceStore = remember(context) { ExperienceMediaPreferences(context) }
    var profilePreference by remember(profileId, stopEpoch) { mutableStateOf<OpenCasterMediaPreferences.Value?>(null) }

    fun local(security: SecurityContext?) = authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY

    LaunchedEffect(pack, refresh) {
        loading = true
        val result = withContext(Dispatchers.IO) { pack.installed() to pack.diagnostics() }
        installed = result.first
        diagnostics = result.second
        loading = false
    }
    LaunchedEffect(profileId, stopEpoch) {
        val security = authority.securityContext()
        profilePreference = if (profileId == null) null else {
            val value = withContext(Dispatchers.IO) { preferenceStore.read(profileId) }
            value.takeIf { local(security) }
        }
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
        val request = pickerRequest
        pickerRequest = null
        if (uri != null && request != null && authorized && !busy && !loading &&
            request.profileId == authority.securityContext().profileId &&
            (request.repair || installed == null) && preview == null && speech?.speaking != true) {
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
                                val cancelled = { !job.isActive || !local(security) }
                                if (request.repair) pack.repair(input, cancelled, progress::set)
                                else pack.install(input, cancelled, progress::set)
                            } ?: error("Arquivo indisponível")
                        }
                        if (local(security)) {
                            installed = result
                            diagnostics = withContext(Dispatchers.IO) { pack.diagnostics() }
                            notice = if (request.repair) "Pacote reparado e autenticado. Biblioteca disponível offline."
                                else "Pacote autenticado. Biblioteca disponível offline."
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

    fun savePreference(value: OpenCasterMediaPreferences.Value) {
        val security = authority.securityContext()
        val profile = security.profileId ?: return
        if (busy || profilePreference == null || profile != profileId || !local(security)) return
        busy = true
        operationContext = security
        operation = scope.launch {
            try {
                val job = checkNotNull(currentCoroutineContext()[Job])
                val saved = withContext(Dispatchers.IO) {
                    preferenceStore.save(profile, value) { job.isActive && local(security) }
                }
                if (saved && local(security)) {
                    profilePreference = value
                    notice = "Preferência multimídia deste perfil atualizada."
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { notice = "Não foi possível salvar a preferência." }
            finally { busy = false; operationContext = null; operation = null }
        }
    }

    fun startPreview(item: OpenCasterMediaPack.Media) {
        val security = authority.securityContext()
        val video = item.file.extension == "mp4"
        val audio = item.file.extension == "mp3"
        if (busy || preview != null || speech?.speaking == true || !local(security)) return
        if ((!video && !audio) || (video && !currentMotion) || (audio && speech?.spellAudioEnabled != true)) return
        busy = true
        operationContext = security
        notice = "Verificando a mídia selecionada."
        operation = scope.launch {
            try {
                val verified = withContext(Dispatchers.IO) { pack.verify(item) }
                if (verified && local(security) && speech?.speaking != true) {
                    if (video && currentMotion) {
                        preview = MediaPreviewRequest(item, security)
                        notice = "Demonstração local sem som; não confirma um feitiço."
                    } else if (audio && speech?.previewSupplementalMedia(item, security) == true) {
                        notice = "Áudio complementar solicitado; não confirma um feitiço."
                    } else notice = "Apresentação bloqueada pelas preferências ou contexto."
                } else notice = "Mídia indisponível, alterada ou não autorizada no contexto atual."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                notice = "Não foi possível verificar a mídia."
            } finally {
                busy = false
                operationContext = null
                operation = null
            }
        }
    }

    AccessibleSectionTitle("Central Multimídia Magic Caster", large = true)
    spellFilter?.let { id ->
        Text("Mídias do verbete: " + id.replace('_', ' '))
        OutlinedButton(onClick = { spellFilter = null; offset = 0; category = null; query = "" }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Mostrar biblioteca completa") }
    }
    MagicGuidance("Aqui ficam mais vídeos e sons, se um adulto quiser instalar.",details="Pacote adicional opcional. A biblioteca canônica de sons e narrações permanece independente.")
    MagicGuidance("Os vídeos ficam guardados só neste aplicativo.",details="Os arquivos ficam no armazenamento do aplicativo, fora do backup. Não são enviados ao GitHub. A desinstalação remove a biblioteca local.")
    diagnostics?.let { info ->
        Text("Armazenamento livre: " + info.freeBytes / (1024L * 1024L) + " MiB")
        Text("Mídias locais: " + info.presentBytes / (1024L * 1024L) + " MiB; ausentes: " + info.missing + "; inválidas por estrutura/tamanho: " + info.invalid)
        if (info.state == OpenCasterLibraryMaintenance.State.MANIFEST_INVALID || info.state == OpenCasterLibraryMaintenance.State.INCOMPLETE)
            MagicGuidance("Faltam vídeos. Peça a um adulto para consertar.",details="Biblioteca incompleta ou inválida. Utilize a reparação com o ZIP autorizado.")
    }
    if (loading) Text("Consultando biblioteca local…")
    else {
        if (installed == null) MagicGuidance("Nenhum pacote adicional disponível.")
        val canSelect = !busy && preview == null && speech?.speaking != true && pickerRequest == null
        AccessibleCheckbox("Tenho autorização de uso dos arquivos que vou importar", authorized, canSelect, { authorized = it })
        if (installed == null) OutlinedButton(
            enabled = authorized && canSelect,
            modifier = Modifier.testTag("opencaster-import"),
            onClick = {
                pickerRequest = MediaImportRequest(false, authority.securityContext().profileId)
                picker.launch(arrayOf("application/zip", "application/octet-stream"))
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()
        ) { Text("Importar ZIP autorizado") }
        OutlinedButton(
            enabled = authorized && canSelect,
            modifier = Modifier.testTag("opencaster-repair"),
            onClick = {
                pickerRequest = MediaImportRequest(true, authority.securityContext().profileId)
                picker.launch(arrayOf("application/zip", "application/octet-stream"))
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()
        ) { Text("Reparar biblioteca com ZIP autorizado") }
        MagicGuidance("Um adulto pode consertar os vídeos aqui.",details="A reparação verifica o mesmo pacote antes de substituir a instalação. Não é um novo download.")
    }
    OutlinedButton(enabled = !busy && !loading && preview == null, onClick = { refresh++ }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Atualizar biblioteca") }
    if (importing) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        Text("Processados: " + processed / (1024L * 1024L) + " MiB (leitura e extração).")
    }
    if (busy) OutlinedButton(onClick = { operation?.cancel() }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Cancelar operação multimídia") }
    if (notice.isNotEmpty()) NoticeText(notice,revision=noticeState.revision,persistent=busy||importing)
    if (!motionAllowed) MagicGuidance("Movimento reduzido: prévias de vídeo desativadas.")
    preview?.let { request ->
        key(request) {
            Text("Demonstração: " + request.media.subject.replace('_', ' '))
            MutedMediaPreview(request, authority, motionAllowed) { message, _ ->
                preview = null
                notice = message
            }
            OutlinedButton(onClick = { preview = null; notice = "Demonstração encerrada." }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Parar vídeo") }
        }
    }
    if (speech?.supplementalPreviewActive == true) {
        if(speech.silent)MagicGuidance("O som está desligado. Veja os desenhos e os textos.")
        else MagicGuidance(speech.status)
        OutlinedButton(onClick = { speech.stop(); notice = "Áudio complementar encerrado." }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Parar áudio complementar") }
    }
    profilePreference?.let { p ->
        AccessibleCheckbox("Vídeos de execução após gesto correto", p.spellVideos, !busy,
            { savePreference(p.copy(spellVideos = it)) })
    }
    Text("Animações integradas: " + V3nSpellVideoCatalogue.entries.size)
    var builtinOffset by remember(spellFilter) { mutableIntStateOf(0) }
    val builtinEntries = remember(spellFilter) {
        V3nSpellVideoCatalogue.entries.filter { spellFilter == null || it.spellId == spellFilter }
    }
    MMBROptionGrid(builtinEntries.drop(builtinOffset).take(8)) { entry ->
        val name = CanonicalSpell62.find(entry.spellId)?.spell?.name ?: entry.spellId
        OutlinedButton(enabled = motionAllowed && !busy && preview == null && speech?.speaking != true,
            onClick = {
                val security = authority.securityContext()
                if (local(security)) {
                    busy = true
                    operationContext = security
                    operation = scope.launch {
                        try {
                            val media = withContext(Dispatchers.IO) { bundledVideos.resolve(entry.spellId) }
                            if (media != null && local(security) && currentMotion && speech?.speaking != true)
                                preview = MediaPreviewRequest(media, security)
                            else notice = "Animação indisponível no contexto atual."
                        } finally { busy = false; operationContext = null; operation = null }
                    }
                }
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Ver " + name) }
    }
    if (builtinEntries.size > 8) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = builtinOffset > 0, onClick = { builtinOffset -= 8 }) { Text("Anteriores") }
        OutlinedButton(enabled = builtinOffset + 8 < builtinEntries.size, onClick = { builtinOffset += 8 }) { Text("Próximas") }
    }
    index?.let { catalog ->
        val preference = profilePreference
        if (profileId == null) MagicGuidance("Escolha o seu perfil para ter o seu Patrono.",details="Selecione um perfil para personalizar vídeos e Patronos.")
        else if (preference == null) MagicGuidance("Um instante...")
        else {
            AccessibleCheckbox("Vídeos opcionais de tentativas rejeitadas no treino", preference.mishapVideos, !busy,
                { savePreference(preference.copy(mishapVideos = it)) })
            val selected = catalog.patronuses.singleOrNull { OpenCasterMediaPreferences.patronusKey(it) == preference.patronusKey }
            Text(when (preference.patronusMode) {
                OpenCasterMediaPreferences.PatronusMode.NONE -> "Patrono: não selecionado"
                OpenCasterMediaPreferences.PatronusMode.RANDOM -> "Patrono: escolha aleatória"
                OpenCasterMediaPreferences.PatronusMode.FIXED -> "Patrono: " + (selected?.subject?.replace('_', ' ') ?: "seleção indisponível")
            })
            OutlinedButton(enabled = !busy, onClick = {
                savePreference(preference.copy(patronusMode = OpenCasterMediaPreferences.PatronusMode.NONE, patronusKey = null))
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Sem Patrono adicional") }
            OutlinedButton(enabled = !busy && catalog.patronuses.isNotEmpty(), onClick = {
                savePreference(preference.copy(patronusMode = OpenCasterMediaPreferences.PatronusMode.RANDOM, patronusKey = null))
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Patrono aleatório") }
        }
        Text("Arquivos audiovisuais disponíveis: " + catalog.items.size)
        Text("Patronos com identificação inequívoca: " + catalog.patronuses.size)
        MagicGuidance("Alguns vídeos podem não abrir neste celular.",details="A presença no catálogo não comprova decodificação em todos os dispositivos.")
        FilterChip(selected = category == null, onClick = { category = null; offset = 0 }, label = { Text("Todos") }, shape = MMBRControlShape, colors = MMBRChoiceColors())
        MMBROptionGrid(OpenCasterMediaPack.Kind.entries.filter { catalog.count(it)>0 }) { kind ->
            if (catalog.count(kind) > 0) FilterChip(
                selected = category == kind,
                onClick = { category = kind; offset = 0 },
                label = { Text(mediaKindTitle(kind) + " (" + catalog.count(kind) + ")") }, shape = MMBRControlShape, colors = MMBRChoiceColors()
            )
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it.take(128); offset = 0 },
            label = { Text("Buscar mídia") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(), shape = MMBRControlShape
        )
        val page = remember(catalog, category, query, offset, spellFilter) {
            spellFilter?.let { catalog.browseSpell(it, category, query, offset, 20) }
                ?: catalog.browse(category, query, offset, 20)
        }
        Text("Resultados: " + page.total)
        MMBROptionGrid(page.items.toList()) { item ->
            val title = item.media.subject.replace('_', ' ')
            Text(title + " · " + mediaKindTitle(item.media.kind))
            item.spellId?.let { Text("Feitiço canônico: " + it) }
            if (item.media.file.extension == "mp4") {
                OutlinedButton(enabled = motionAllowed && !busy && preview == null && speech?.speaking != true,
                    onClick = { startPreview(item.media) }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Ver " + title) }
            } else if (item.media.file.extension == "mp3" && speech != null) {
                OutlinedButton(enabled = speech.spellAudioEnabled && !speech.speaking && !busy && preview == null,
                    onClick = { startPreview(item.media) }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Ouvir " + title) }
            }
            if (preference != null && item.media.kind == OpenCasterMediaPack.Kind.PATRONUS && item.media in catalog.patronuses) {
                OutlinedButton(enabled = !busy, onClick = {
                    savePreference(preference.copy(patronusMode = OpenCasterMediaPreferences.PatronusMode.FIXED,
                        patronusKey = OpenCasterMediaPreferences.patronusKey(item.media)))
                }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Escolher " + title + " como Patrono") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = offset > 0, onClick = { offset = (offset - 20).coerceAtLeast(0) }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Anterior") }
            OutlinedButton(enabled = offset + 20 < page.total, onClick = { offset += 20 }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Próxima") }
        }
    }
}

private data class MediaImportRequest(val repair: Boolean, val profileId: String?)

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

private val optionalVideoArbiter by lazy { OpenCasterVideoArbiter() }

/** Silent presentation only; no second confirmation-audio path. */
@Composable
private fun MutedMediaPreview(
    request: MediaPreviewRequest,
    authority: ProtectedSessionAuthority,
    motionAllowed: Boolean,
    heightDp: Int = 220,
    priority: OpenCasterVideoArbiter.Priority = OpenCasterVideoArbiter.Priority.PREVIEW,
    stillAllowed: () -> Boolean = { true },
    avGate: SpellAvStartGate? = null,
    traceSerial: Long? = null,
    onFinish: (String, Boolean) -> Unit,
) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val motion by rememberUpdatedState(motionAllowed)
    val finishCallback by rememberUpdatedState(onFinish)
    val permitted by rememberUpdatedState(stillAllowed)
    val view = remember(request, context) { VideoView(context) }
    val ended = remember(request, view) { AtomicBoolean(false) }
    val lease = remember(request, view) { arrayOfNulls<OpenCasterVideoArbiter.Lease>(1) }
    fun stopRenderer() {
        view.stopPlayback()
        optionalVideoArbiter.release(lease[0])
    }
    fun live() = !ended.get() && optionalVideoArbiter.current(lease[0]) && motion &&
        owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
        authority.decisionForLocalContext(request.security) == PolicyDecision.LOCAL_ONLY &&
        runCatching { permitted() }.getOrDefault(false)
    fun finish(message: String, completed: Boolean = false) {
        if (ended.compareAndSet(false, true)) {
            runCatching { stopRenderer() }
            finishCallback(message, completed)
        }
    }
    DisposableEffect(view, owner, request) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY)
                finish("Demonstração encerrada ao sair do primeiro plano.")
        }
        owner.lifecycle.addObserver(observer)
        try {
            lease[0] = optionalVideoArbiter.acquire(priority) {
                stopRenderer()
                if (ended.compareAndSet(false, true)) finishCallback("Apresentação substituída por outra prioritária.", false)
            }
            if (lease[0] == null) finish("Outra apresentação tem prioridade.")
            else {
            view.setAudioFocusRequest(AudioManager.AUDIOFOCUS_NONE)
            view.setOnPreparedListener { player ->
                if (live()) {
                    try {
                        player.setVolume(0f, 0f)
                        player.isLooping = false
                        val startVideo:()->Unit = { if(live()) { try { view.start() } catch (_:RuntimeException) { finish("Vídeo indisponível.") } } else finish("Demonstração revogada.") }
                        if(avGate!=null) avGate.videoReady(startVideo) else startVideo()
                    } catch (_: RuntimeException) { finish("Vídeo indisponível.") }
                } else finish("Demonstração revogada.")
            }
            view.setOnInfoListener { _, what, _ ->
                if(what==MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START && traceSerial!=null)
                    Log.i("MMBR_AV", "serial=$traceSerial video_render_ms=${SystemClock.elapsedRealtime()}")
                false
            }
            view.setOnCompletionListener { finish("Demonstração concluída.", true) }
            view.setOnErrorListener { _, _, _ -> finish("Vídeo incompatível ou indisponível."); true }
            if (live()) view.setVideoPath(request.media.file.absolutePath) else finish("Demonstração indisponível.")
            }
        } catch (_: RuntimeException) {
            finish("Não foi possível preparar a demonstração.")
        }
        onDispose {
            ended.set(true)
            owner.lifecycle.removeObserver(observer)
            view.setOnInfoListener(null)
            view.setOnPreparedListener(null)
            view.setOnCompletionListener(null)
            view.setOnErrorListener(null)
            runCatching { stopRenderer() }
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
        modifier = Modifier.fillMaxWidth().height(heightDp.dp).semantics { contentDescription = "Vídeo demonstrativo sem som" },
    )
}

/** Silent visual feedback derived from an accepted canonical receipt, independent of audio availability. */
@Composable
internal fun OpenCasterAutomaticFeedback(
    cue: OptionalSpellVisualCue?,
    authority: ProtectedSessionAuthority,
    motionAllowed: Boolean,
    onDismiss: (Long) -> Unit,
    onEmergencyStop: () -> Unit,
) {
    if (cue == null) return
    val dismiss by rememberUpdatedState(onDismiss)
    val motion by rememberUpdatedState(motionAllowed)
    val profile = cue.security.profileId
    if (!motionAllowed || profile == null) {
        LaunchedEffect(cue.serial, motionAllowed) { dismiss(cue.serial) }
        return
    }
    val context = LocalContext.current
    val pack = remember(context) { OpenCasterMediaPack(File(context.noBackupFilesDir, "opencaster_media_v1")) }
    val store = remember(context) { ExperienceMediaPreferences(context) }
    val names = remember { CanonicalSpell62.records.associate { it.spell.id to setOf(it.spell.name) } }
    var queue by remember(cue.serial) { mutableStateOf<List<OpenCasterMediaPack.Media>>(emptyList()) }
    var position by remember(cue.serial) { mutableIntStateOf(0) }
    var fallback by remember(cue.serial) { mutableStateOf<OpenCasterMediaPack.Media?>(null) }
    var unavailable by remember(cue.serial) { mutableStateOf(false) }
    fun live() = motion && runCatching { cue.stillLive() }.getOrDefault(false) &&
        authority.decisionForLocalContext(cue.security) == PolicyDecision.LOCAL_ONLY
    LaunchedEffect(cue.serial) {
        if (!live()) { dismiss(cue.serial); return@LaunchedEffect }
        val selected = withContext(Dispatchers.IO) {
            val preference = store.read(profile)
            if (!preference.spellVideos) return@withContext Triple(emptyList<OpenCasterMediaPack.Media>(), null, false)
            val plan = pack.installed()?.let {
                val catalog = OpenCasterMediaCatalog(it, names)
                val randomIndex = if (catalog.patronuses.isEmpty()) -1 else kotlin.random.Random.nextInt(catalog.patronuses.size)
                OpenCasterMediaPreferences.presentation(catalog, cue.spellId, preference, true, randomIndex)
            }
            val bundled = V3nSpellVideoLibrary(context).resolve(cue.spellId)
            val external = plan?.video?.takeIf(pack::verify)?.takeUnless { cue.avGate!=null }
            Triple(listOfNotNull(external ?: bundled, plan?.patronus?.takeIf(pack::verify)), bundled?.takeIf { external != null && it.sha256 != external.sha256 }, true)
        }
        if (!live() || !selected.third) dismiss(cue.serial) else {
            queue=selected.first; fallback=selected.second
            if(queue.isEmpty()) unavailable=true
        }
    }
    val item = queue.getOrNull(position)
    if(item==null && !unavailable)return
    val configuration=LocalConfiguration.current
    val cinematicHeight=minOf((configuration.screenWidthDp*.88f).toInt(),(configuration.screenHeightDp*.48f).toInt()).coerceAtLeast(120)
    key(cue.serial, item?.member ?: "unavailable") {
        Dialog(onDismissRequest = { dismiss(cue.serial) }, properties=DialogProperties(usePlatformDefaultWidth=false)) {
            Surface(shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth(.94f)) {
                Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick=onEmergencyStop, modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),
                        colors=ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error, contentColor=MaterialTheme.colorScheme.onError)) { Text("Parar tudo") }
                    val spellName = CanonicalSpell62.find(cue.spellId)?.spell?.name ?: cue.spellId
                    Text("Feitiço reconhecido: " + spellName, style = MaterialTheme.typography.titleMedium)
                    if(unavailable) Text("Vídeo indisponível. O feitiço foi reconhecido.")
                    else if(item!=null) MutedMediaPreview(MediaPreviewRequest(item, cue.security), authority, motionAllowed,
                        heightDp = cinematicHeight, priority = OpenCasterVideoArbiter.Priority.SPELL, stillAllowed = { live() }, avGate = cue.avGate, traceSerial = cue.serial) { message, completed ->
                        if (!live()) dismiss(cue.serial)
                        else if (completed && position + 1 < queue.size) position++
                        else if (completed) dismiss(cue.serial)
                        else if (position==0 && fallback!=null && message in setOf("Vídeo incompatível ou indisponível.","Vídeo indisponível.","Não foi possível preparar a demonstração.")) {
                            val replacement=checkNotNull(fallback)
                            fallback=null
                            queue=listOf(replacement)+queue.drop(1)
                        } else if (message in setOf("Vídeo incompatível ou indisponível.","Vídeo indisponível.","Não foi possível preparar a demonstração.")) unavailable=true
                        else dismiss(cue.serial)
                    }
                    OutlinedButton(onClick = { dismiss(cue.serial) }, shape = MMBRControlShape,
                        colors = MMBRSecondaryColors()) { Text("Dispensar vídeo") }
                }
            }
        }
    }
}

/** Only already-accepted game presentation events arrive here; no scoring, transport or effects. */
internal fun duelMediaEvent(move: DuelMove) = when (move) {
    DuelMove.ATTACK -> OpenCasterEventMedia.Event.DUEL_ATTACK
    DuelMove.DEFEND -> OpenCasterEventMedia.Event.DUEL_DEFEND
    DuelMove.REST -> OpenCasterEventMedia.Event.DUEL_REST
}

@Composable
internal fun OpenCasterDuelFeedback(
    cue: OpenCasterEventMedia.Cue?,
    security: SecurityContext?,
    authority: ProtectedSessionAuthority,
    motionAllowed: Boolean,
    stillAllowed: () -> Boolean,
    onDismiss: (OpenCasterEventMedia.Cue) -> Unit,
) {
    if (cue == null || security == null) return
    val permission by rememberUpdatedState(stillAllowed)
    val dismiss by rememberUpdatedState(onDismiss)
    val motion by rememberUpdatedState(motionAllowed)
    val profile = security.profileId
    fun live() = profile != null && motion &&
        authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY &&
        runCatching { permission() }.getOrDefault(false)
    val context = LocalContext.current
    val pack = remember(context) { OpenCasterMediaPack(File(context.noBackupFilesDir, "opencaster_media_v1")) }
    val store = remember(context) { ExperienceMediaPreferences(context) }
    val names = remember { CanonicalSpell62.records.associate { it.spell.id to setOf(it.spell.name) } }
    var media by remember(cue, security) { mutableStateOf<OpenCasterMediaPack.Media?>(null) }
    LaunchedEffect(cue, security) {
        if (!live() || profile == null) { dismiss(cue); return@LaunchedEffect }
        val item = withContext(Dispatchers.IO) {
            if (!store.read(profile).spellVideos) return@withContext null
            val installed = pack.installed() ?: return@withContext null
            OpenCasterEventMedia.select(OpenCasterMediaCatalog(installed, names), cue.event)
                ?.takeIf { it.file.extension == "mp4" && pack.verify(it) }
        }
        if (!live() || item == null) dismiss(cue) else media = item
    }
    val selected = media ?: return
    key(cue, security) {
        Text("Apresentação opcional do duelo")
        MutedMediaPreview(MediaPreviewRequest(selected, security), authority, motionAllowed,
            heightDp = 140, priority = OpenCasterVideoArbiter.Priority.DUEL, stillAllowed = { live() }) { _, _ -> dismiss(cue) }
        OutlinedButton(onClick = { dismiss(cue) }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Dispensar vídeo do duelo") }
    }
}

/** A rejected trace is never a confirmation or progression event. Same silent renderer and arbiter. */
@Composable
internal fun OpenCasterPracticeMishapFeedback(
    cue: Int?,
    security: SecurityContext?,
    authority: ProtectedSessionAuthority,
    motionAllowed: Boolean,
    stillAllowed: () -> Boolean,
    onDismiss: (Int) -> Unit,
) {
    if (cue == null || security == null) return
    val permission by rememberUpdatedState(stillAllowed)
    val dismiss by rememberUpdatedState(onDismiss)
    val motion by rememberUpdatedState(motionAllowed)
    val profile = security.profileId
    fun live() = profile != null && motion &&
        authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY &&
        runCatching { permission() }.getOrDefault(false)
    val context = LocalContext.current
    val pack = remember(context) { OpenCasterMediaPack(File(context.noBackupFilesDir, "opencaster_media_v1")) }
    val store = remember(context) { ExperienceMediaPreferences(context) }
    val names = remember { CanonicalSpell62.records.associate { it.spell.id to setOf(it.spell.name) } }
    var media by remember(cue, security) { mutableStateOf<OpenCasterMediaPack.Media?>(null) }
    LaunchedEffect(cue, security) {
        if (!live() || profile == null) { dismiss(cue); return@LaunchedEffect }
        val item = withContext(Dispatchers.IO) {
            val preference = store.read(profile)
            if (!preference.mishapVideos) return@withContext null
            val installed = pack.installed() ?: return@withContext null
            OpenCasterMediaPreferences.practiceMishap(OpenCasterMediaCatalog(installed, names), preference, true)
                ?.takeIf { it.file.extension == "mp4" && pack.verify(it) }
        }
        if (!live() || item == null) dismiss(cue) else media = item
    }
    val selected = media ?: return
    key(cue, security) {
        Text("Tentativa não aceita. Vídeo opcional, sem avanço.")
        MutedMediaPreview(MediaPreviewRequest(selected, security), authority, motionAllowed,
            heightDp = 140, priority = OpenCasterVideoArbiter.Priority.PREVIEW, stillAllowed = { live() }) { _, _ -> dismiss(cue) }
        OutlinedButton(onClick = { dismiss(cue) }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Dispensar vídeo da tentativa") }
    }
}

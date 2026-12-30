package br.com.mundomagia.app

import android.Manifest
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import br.com.mundomagia.domain.*
import java.util.UUID
import android.os.Build
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

private enum class MagicSection(val title: String) {
    WAND("Varinha e caixa"),
    SCHOOL("Perfis, livro e escola"),
    MULTIPLAYER("Multiplayer"),
    HOME("Casa encantada"),
    ADVENTURE_SCENES("Cena opcional da aventura"),
    TV("Televisões"),
    VISUAL("Efeitos e realidade aumentada"),
    SETTINGS("Configurações e diagnóstico"),
    ABOUT("Sobre o criador"),
}

class MainActivity: androidx.fragment.app.FragmentActivity() {
    private lateinit var lab: BleLab
    private var stopEpoch by mutableIntStateOf(0)
    private val protectedSessions=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private lateinit var speech:LocalSpeechLab
    private lateinit var pinVault:ParentPinVault
    private var nativeHome:NativeHomeLightAccess?=null
    private val policy=SessionPolicy()
    private val fake=SimulatedWand()
    private lateinit var preferenceStore: LocalPreferencesStore
    private var preferences by mutableStateOf(LocalPreferences())
    private var preferencesReady by mutableStateOf(false)
    private var audioProfileId:String?=null
    private var audioProfilePreferences:ProfilePracticePreferences?=null
    private var audioProfileJob:kotlinx.coroutines.Job?=null
    private var audioProfileReadContext:SecurityContext?=null
    private fun featurePolicy()=protectedSessions.settingsPolicy(if(preferencesReady)PreferencesSchema.VERSION else null,preferences.takeIf{preferencesReady})
    private var saving by mutableStateOf(false)
    private val preferenceStatusNotice=NoticeState("Carregando configurações...")
    private var preferenceStatus by preferenceStatusNotice
    private val exportStatusNotice=NoticeState("Nenhum relatório exportado")
    private var exportStatus by exportStatusNotice
    private var pendingReport: String? by mutableStateOf(null)
    private var pendingReportUri:android.net.Uri? by mutableStateOf(null)
    private var diagnosticWriting by mutableStateOf(false)
    private val exportDocument=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri==null||pendingReport==null){
            pendingReport=null;pendingReportUri=null;exportStatus="Exportação cancelada"
        }else{
            pendingReportUri=uri
            exportStatus="Destino selecionado. Confirme a exportação dentro do aplicativo."
        }
    }
    private var syntheticCalibration:MotionCalibration? by mutableStateOf(null)
    private var session: String? by mutableStateOf(null)
    private val resultNotice=NoticeState("Nenhuma tentativa")
    private var result by resultNotice
    private val emergencyStatusNotice=NoticeState<String?>(null)
    private var emergencyStatus by emergencyStatusNotice
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        result=if(lab.hasPermissions())"Permissões concedidas. Toque novamente para buscar." else "Permissões Bluetooth negadas"
    }
    override fun onCreate(savedInstanceState: Bundle?){
        super.onCreate(savedInstanceState);lab=BleLab(this,protectedSessions);speech=LocalSpeechLab(this,protectedSessions,visualHostAvailable=true);pinVault=ParentPinVault(this);preferenceStore=LocalPreferencesStore(this)
        nativeHome=try{createNativeHomeLightAccess(this)}catch(_:Exception){null}
        lifecycleScope.launch { try { preferences=preferenceStore.read();preferencesReady=true;refreshAudioPolicy();preferenceStatus="Preferências carregadas" } catch(e:CancellationException){throw e} catch(_:Exception){preferenceStatus="Preferências incompatíveis ou indisponíveis; dados preservados"} }
        val selectionStore=ActiveProfileSelection(this)
        val roomServers=RoomServerStore(this)
        setContent {
            var selectionReady by remember { mutableStateOf(false) }
            var roomServer by remember { mutableStateOf(roomServers.read()) }
            var section by rememberSaveable { mutableStateOf<MagicSection?>(null) }
            var selectedProfileId by remember { mutableStateOf<String?>(null) }
            var adventureStoryId by rememberSaveable { mutableStateOf<String?>(null) }
            var schoolDestination by rememberSaveable { mutableStateOf<SchoolDestination?>(null) }
            var mediaSpellFilter by rememberSaveable { mutableStateOf<String?>(null) }
            fun selectProfile(next:String?) {
                val changed=protectedSessions.securityContext().profileId!=next
                if(changed){
                    pendingReport=null;pendingReportUri=null
                    val stopped=EmergencyStopCoordinator.stop(protectedSessions,LightingScheduleVault(this@MainActivity),::closeLocalSessions)
                    if(!stopped.local||!stopped.schedule){
                        emergencyStatus="Troca de perfil recusada: revogação não confirmada. Confira os equipamentos e a programação."
                        selectedProfileId=protectedSessions.securityContext().profileId
                        adventureStoryId=null
                        return
                    }
                    stopEpoch=protectedSessions.bindProfile(next)
                    selectionStore.save(next)
                }
                if(changed||audioProfileId!=next||(next!=null&&audioProfilePreferences==null&&audioProfileJob?.isActive!=true))loadProfileAudio(next)
                if (selectedProfileId != next) adventureStoryId = null
                selectedProfileId=next
            }
            // Restore only a locally persisted selection that still exists in Room.
            // A profile id is presentation state, never a persisted session grant.
            LaunchedEffect(Unit) {
                try {
                    val restored=selectionStore.restore(LocalDatabase.get(this@MainActivity))
                    selectProfile(restored)
                    // Absence is not an explicit user choice; an imported selection may be recovered on a later launch.
                }catch(e:CancellationException){throw e}
                catch(_:Exception){emergencyStatus="Não foi possível recuperar o perfil ativo. Selecione o perfil novamente."}
                finally{selectionReady=true}
            }
            // Navigation and emergency revocation invalidate in-flight reads. Retry
            // only a missing preference for the current profile and fresh context.
            LaunchedEffect(selectionReady,selectedProfileId,stopEpoch) {
                val id=selectedProfileId
                val security=protectedSessions.securityContext()
                if(selectionReady&&id!=null&&security.profileId==id&&audioProfilePreferences==null&&
                    (audioProfileJob?.isActive!=true||audioProfileReadContext!=security))loadProfileAudio(id)
            }
            var restorationNavDestination by rememberSaveable {
                mutableStateOf<SchoolDestination?>(null)
            }

            var featureId by rememberSaveable { mutableStateOf<String?>(null) }
            var returnToBook by rememberSaveable { mutableStateOf(false) }
            var trainMovement by rememberSaveable { mutableStateOf<String?>(null) }
            val bookStateHolder=rememberSaveableStateHolder()

            fun open(next: MagicSection?, destination: SchoolDestination? = null) {
                stopAll()
                featureId = null
                returnToBook = false
                schoolDestination = destination
                restorationNavDestination = destination
                mediaSpellFilter = null
                section = next
            }

            fun openFeature(id: String) {
                stopAll()
                trainMovement = null
                schoolDestination = null
                featureId = id
            }
            fun goBack() {
                when {
                    section == MagicSection.ADVENTURE_SCENES -> {
                        open(MagicSection.SCHOOL, SchoolDestination.ADVENTURES)
                        featureId = "missions"
                    }
                    returnToBook -> open(MagicSection.SCHOOL, SchoolDestination.BOOK)
                    featureId != null -> {
                        stopAll()
                        featureId = if (guardianFeatures.any { it.id == featureId }) "guardian" else null
                        mediaSpellFilter = null
                        pendingReport = null
                        pendingReportUri = null
                    }
                    else -> open(null)
                }
            }

            BackHandler(enabled = section != null) { goBack() }
            if(!selectionReady) {
                MaterialTheme(colorScheme = essentialColorScheme(), typography = essentialTypography()) {
                    Surface(Modifier.fillMaxSize()) {
                        Column(Modifier.safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                            MagicHomeHeader(::emergencyStop)
                            MagicLoadingCard("Preparando sua jornada","Recuperando o perfil e as preferências salvas neste aparelho.")
                        }
                    }
                }
            } else MaterialTheme(colorScheme = essentialColorScheme(), typography = essentialTypography()) {
                Surface(Modifier.fillMaxSize()) {
                    MagicNoticeScope(selectedProfileId,onEmergency=::emergencyStop,motionAllowed=featurePolicy().motion) {
                    selectedProfileId?.let{id->MagicJourneyCelebrations(LocalDatabase.get(this@MainActivity),id)}
                    val voice=remember{MagicVoice(
                        available={speech.canSpeakText&&!speech.gestureConfirmationBusy},
                        speak={text,finished->speech.speakAuthorized(text,protectedSessions.securityContext(),finished)},
                        stop={if(speech.speaking&&!speech.gestureConfirmationBusy)speech.stop()},
                        speaking={speech.speaking})}
                    CompositionLocalProvider(LocalMagicVoice provides voice) {
                    Column(
                        Modifier
                            .privateStarBackground()
                            .safeDrawingPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val current = section
                        if (current == null) {
                            MagicHomeHeader(::emergencyStop)
                        } else {
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.weight(1f)) {
                                    OutlinedButton(onClick = { onBackPressedDispatcher.onBackPressed() }) {
                                        Text(when { current == MagicSection.ADVENTURE_SCENES -> "Voltar à aventura"; returnToBook -> "Voltar ao livro"; featureId != null -> "Voltar ao menu"; else -> "Voltar ao início" })
                                    }
                                }
                                AccessibleEmergencyStop(::emergencyStop)
                            }
                        }
                        emergencyStatus?.let { message ->
                            val displayedRevision=emergencyStatusNotice.revision
                            NoticeText(message,revision=displayedRevision,critical=true,onAcknowledged={if(emergencyStatusNotice.revision==displayedRevision)emergencyStatus=null})
                        }
                        OpenCasterAutomaticFeedback(speech.optionalVisualCue, protectedSessions, featurePolicy().motion,
                            speech::dismissOptionalVisual, ::emergencyStop)
                        val category = when (current) {
                            MagicSection.SCHOOL -> when (restorationNavDestination) {
                                SchoolDestination.TRAINING -> "training"
                                SchoolDestination.ADVENTURES -> "adventures"
                                SchoolDestination.BOOK -> "book"
                                else -> "profile"
                            }
                            else -> current?.name.orEmpty()
                        }
                        val subFeatures = visibleSubFeatures(category, roomServer)
                        val selectedFeature = (subFeatures + if (current == MagicSection.SETTINGS) guardianFeatures else emptyList()).firstOrNull { it.id == featureId }
                        if (current == null) Spacer(Modifier.height(12.dp))
                        val page: @Composable () -> Unit = {
                        key(current, restorationNavDestination, featureId) {
                            val pageScroll=rememberScrollState()
                            MagicNoticeViewport(Modifier.fillMaxWidth().weight(1f), cinematicActive = speech.optionalVisualCue != null) {
                            Column(
                                Modifier.fillMaxSize().verticalScroll(pageScroll),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (current != null) {
                                    MagicSceneHeader(
        selectedFeature?.title ?: if (current == MagicSection.SCHOOL)
            when (restorationNavDestination) {
                SchoolDestination.BOOK ->
                    "Livro de feitiços"
                SchoolDestination.TRAINING ->
                    "Sala de treinamento"
                SchoolDestination.ADVENTURES ->
                    "Aventuras"
                else -> "Perfil"
            }
        else current.title,
        artwork = selectedFeature?.artwork ?: restorationSceneArtwork(category)
    )
                                }
                                if (current != null && subFeatures.isNotEmpty() && selectedFeature == null) {
                                    RestorationFeatureGrid(subFeatures, ::openFeature)
                                } else MMBROperationalFrame(
                                    enabled = current != null && category != "book" && current != MagicSection.ABOUT &&
                                        featureId !in setOf("my_profile", "companion", "personal_spells")
                                ) {
                                when (current) {
                                    null -> {
                                        RestorationFeatureGrid(restorationHomeFeatures) { id ->
                                            when (id) {
                                                "BOOK" -> open(MagicSection.SCHOOL, SchoolDestination.BOOK)
                                                "TRAINING" -> open(MagicSection.SCHOOL, SchoolDestination.TRAINING)
                                                "ADVENTURES" -> open(MagicSection.SCHOOL, SchoolDestination.ADVENTURES)
                                                else -> MagicSection.entries.firstOrNull { it.name == id }?.let { open(it) }
                                            }
                                        }
                                    }
                                    MagicSection.ABOUT -> AboutCreatorScreen(featurePolicy().motion)
                                    MagicSection.WAND -> {
                                        if (featureId == "wand_control") {
                                        Button(enabled=!lab.scanning,onClick={if(lab.hasPermissions())lab.scan() else permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))}){Text(if(lab.scanning)"Buscando..." else "Buscar dispositivos Bluetooth")}
                                        MagicGuidance(lab.state)
                                        if (lab.diagnostics.reconnectAttempts > 0) {
                                            Text("Tentativas de reconexão: ${lab.diagnostics.reconnectAttempts}")
                                        }
                                        for ((cause, total) in lab.diagnostics.failures) {
                                            Text("${cause.title}: $total")
                                        }
                                        MMBROptionGrid(lab.devices.toList()) { d -> OutlinedButton(onClick={lab.connect(d)}){Text(d.label)} }
                                        if(lab.canReconnect)OutlinedButton(enabled=!lab.connecting,onClick={lab.reconnect()}){Text("Reconectar ao último dispositivo")}
                                        OutlinedButton(onClick=lab::requestDisconnect){Text("Desconectar")}
                                        MMBRSectionCard("Inventário do dispositivo") { lab.inventory.forEach{Text(it,style=MaterialTheme.typography.bodySmall)} }
                                        HorizontalDivider()
                                        CasterPanel(lab.caster,pinVault,stopEpoch,speech)
                                        } else {
                                        MagicGuidance(lab.state)
                                        if (lab.diagnostics.reconnectAttempts > 0) {
                                            Text("Tentativas de reconexão: ${lab.diagnostics.reconnectAttempts}")
                                        }
                                        for ((cause, total) in lab.diagnostics.failures) {
                                            Text("${cause.title}: $total")
                                        }
                                            MMBRSectionCard("Inventário do dispositivo") { lab.inventory.forEach{Text(it,style=MaterialTheme.typography.bodySmall)} }
                                        }
                                    }
                                    MagicSection.SCHOOL -> {
IndependentV1Panel(
                                            ::stopAll, speech, stopEpoch, this@MainActivity, pinVault,
                                            selectedProfileId, ::selectProfile, if(preferencesReady)preferences else null, protectedSessions,
                                            onProfilePreferences=::acceptProfileAudio,
                                            adventureStoryId = adventureStoryId,
                                            onOpenAdventureScenes = { storyId ->
                                                adventureStoryId = storyId
                                                open(MagicSection.ADVENTURE_SCENES)
                                            },
                                            destination = schoolDestination,
bookOnly = restorationNavDestination == SchoolDestination.BOOK,
screenDestination = restorationNavDestination,
                                            featureId = featureId,
                                            bookScroll = pageScroll,
                                            onResumeJourney = { adventureStoryId=null;open(MagicSection.SCHOOL, SchoolDestination.ADVENTURES);featureId="missions" },
                                            onDestinationReached = { schoolDestination = null },
                                            onOpenSpellMedia = { id -> open(MagicSection.VISUAL); mediaSpellFilter = id; featureId = "media"; returnToBook = true },
                                            motionAllowed = featurePolicy().motion,
                                            trainMovement = trainMovement,
                                            onTrainMovement = { gesture -> openFeature("gesture"); trainMovement = gesture.id },
                                        )
                                    }
                                    MagicSection.MULTIPLAYER -> {
                                        when (featureId) {
                                            "arena" -> {
                                        LocalArenaEntry(pinVault,stopEpoch,::stopAll,this@MainActivity,protectedSessions,::selectProfile,featurePolicy().motion)
                                            }
                                            "lan" -> {
                                        LanDuelPanel(pinVault,stopEpoch,::stopAll,protectedSessions,::selectProfile,lab,speech,motionAllowed=featurePolicy().motion){
                                            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))
                                        }
                                            }
                                            "private_room" -> {
                                        roomServer?.let { PrivateRoomPanel(pinVault, stopEpoch, ::stopAll, protectedSessions, it, featurePolicy().motion) }
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.HOME -> {
                                        when (featureId) {
                                            "virtual_home" -> {
                                        VirtualHomePanel(::stopAll,protectedSessions,stopEpoch)
                                            }
                                            "integration" -> {
                                        HomeIntegrationPanel(pinVault,stopEpoch,protectedSessions,::stopAll)
                                            }
                                            "scenes" -> {
                                        ResidentialScenePanel(pinVault,protectedSessions,stopEpoch,::stopAll)
                                            }
                                            "home_diag" -> {
                                        ResidentialDiagnosticPanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "commission" -> {
                                        MatterCommissionPanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "independent_matter" -> {
                                        IndependentMatterPanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "embedded_matter" -> {
                                        EmbeddedMatterPanel(pinVault, protectedSessions, stopEpoch, ::stopAll)
                                            }
                                            "lighting" -> {
                                        NativeHomeLightPanel(nativeHome,pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "schedule" -> {
                                        LightingSchedulePanel(pinVault,protectedSessions,stopEpoch,::stopAll)
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.ADVENTURE_SCENES -> {
                                        ResidentialScenePanel(pinVault,protectedSessions,stopEpoch,::stopAll)
                                    }
                                    MagicSection.TV -> {
                                        when (featureId) {
                                            "tv_probe" -> {
                                        NativeTvProbePanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "lg" -> {
                                        LgWakePanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "atv" -> {
                                        AtvNativePanel(pinVault,stopEpoch,::stopAll,protectedSessions)
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.VISUAL -> {
                                        when (featureId) {
                                            "effects" -> {
                                        LocalVisualPanel(::stopAll)
                                            }
                                            "media" -> {
                                        OpenCasterMediaPanel(protectedSessions, stopEpoch, featurePolicy().motion, speech = speech, initialSpellId = mediaSpellFilter)
                                            }
                                            "camera" -> {
                                        if(featurePolicy().motion){
                                            CameraEffectsPanel(this@MainActivity,stopEpoch,::stopAll,protectedSessions,featurePolicy().motion)
                                        }else MagicGuidance("A câmera mágica está desligada. A caça aos símbolos continua.",details="Movimento reduzido: câmera e realidade aumentada desativadas.")
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.SETTINGS -> {
                                        when (featureId) {
                                            "guardian" -> {
                                                MagicGuidance("Aqui ficam as ferramentas para um adulto.")
                                                RestorationFeatureGrid(guardianFeatures, ::openFeature)
                                            }
                                            "backup" -> MagicRoomSurface {
                                            // Profiles are read again when the Perfil page opens.
                                            LocalBackupPanel(LocalDatabase.get(this@MainActivity),::stopAll,protectedSessions)
                                            }
                                            "media_tools" -> OpenCasterMediaPanel(protectedSessions, stopEpoch, featurePolicy().motion, speech = speech, maintenance = true)
                                            "room_server" -> RoomServerPanel(pinVault, roomServers) { roomServer = roomServers.read() }
                                            "simulator" -> {
AccessibleSectionTitle("Simulador isolado",large=true)
                                        MMBROptionGrid(listOf(0,1)) { action ->
                                            when(action) {
                                                0 -> { Button(onClick={val id=UUID.randomUUID().toString();policy.start(id);session=id;syntheticCalibration=null;result="Sessão simulada iniciada"}){Text("Iniciar sessão simulada")} }
                                                1 -> { Button(enabled=session!=null,onClick={syntheticCalibration=MotionCalibrator.calibrate("local",Source.SIMULATED,TrajectoryRecognizer.stillFixture(SystemClock.elapsedRealtime()));result=if(syntheticCalibration!=null)"Calibração sintética válida" else "Calibração rejeitada"}){Text("Calibrar simulador")} }
                                                else -> Unit
                                            }
                                        }
                                        MMBROptionGrid(LabGesture.entries.toList()) { gesture -> OutlinedButton(enabled=session!=null&&syntheticCalibration!=null,onClick={simulate(gesture)}){Text("Simular "+when(gesture){LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"})} }
                                        OutlinedButton(enabled=session!=null&&syntheticCalibration!=null,onClick={simulate(LabGesture.UP,false)}){Text("Testar toque incompleto")}
                                        NoticeText(result,revision=resultNotice.revision,persistent=session!=null&&result=="Sessão simulada iniciada")
                                        key(stopEpoch){VirtualCasterPanel()}
                                        LocalSpeechPanel(speech)
                                        HorizontalDivider()
                                            }
                                            "pin" -> MagicRoomSurface {
                                            ParentPinSetupPanel(pinVault,::stopAll)
                                            }
                                            "preferences" -> MagicRoomSurface {
                                            PreferencesPanel(preferences,preferencesReady&&!saving,::savePreferences,preferenceStatus,preferenceStatusNotice.revision)
                                            }
                                            "diagnostics" -> {
                                        AccessibleSectionTitle("Diagnóstico técnico",large=true)
                                        MagicGuidance("Um adulto pode guardar um relatório para pedir ajuda.",details="Exportação voluntária: versão do Android, estado BLE, bateria, firmware e códigos de falha. Sem nomes, MAC, áudio ou credenciais.")
                                        MMBROptionGrid(listOf(0,1)) { action ->
                                            when(action) {
                                                0 -> { Button(enabled=pendingReport==null&&!diagnosticWriting,onClick={exportReport(DiagnosticMode.PHYSICAL_LAB)}){Text("Exportar diagnóstico BLE")} }
                                                1 -> { OutlinedButton(enabled=pendingReport==null&&!diagnosticWriting,onClick={exportReport(DiagnosticMode.SIMULATOR)}){Text("Exportar diagnóstico simulado")} }
                                                else -> Unit
                                            }
                                        }
                                        if(pendingReportUri!=null){
                                            Button(enabled=!diagnosticWriting,onClick={confirmDiagnosticExport()}){Text("Confirmar gravação do diagnóstico")}
                                            OutlinedButton(onClick={pendingReport=null;pendingReportUri=null;exportStatus="Exportação cancelada"}){Text("Cancelar diagnóstico")}
                                        }
                                        NoticeText(exportStatus,revision=exportStatusNotice.revision,persistent=pendingReportUri!=null)
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                                }
                            }
                            }
                        }
                        }
                        if(current==MagicSection.SCHOOL&&restorationNavDestination==SchoolDestination.BOOK&&featureId==null){
                            bookStateHolder.SaveableStateProvider("book:"+(selectedProfileId?:"none")){page()}
                        }else page()
                        RestorationNavigation(
                            selected = current?.title,
                            selectedDestination = restorationNavDestination,
                            onBook = {
                                open(MagicSection.SCHOOL, SchoolDestination.BOOK)
                            },
                            onMultiplayer = {
                                open(MagicSection.MULTIPLAYER)
                            },
                            onDevices = {
                                open(MagicSection.WAND)
                            },
                            onProfile = {
                                open(MagicSection.SCHOOL)
                            },
                        )
                    }
                    }
                    }
                }
            }
        }
    }

    private fun effectiveAudioAllowed()=ProfileAudioPolicy.allows(featurePolicy().audio,
        protectedSessions.securityContext().profileId,audioProfileId,audioProfilePreferences)
    private fun refreshAudioPolicy(){speech.applyPreferences(preferences.takeIf{effectiveAudioAllowed()})}
    private fun loadProfileAudio(id:String?){
        audioProfileJob?.cancel()
        audioProfileId=id;audioProfilePreferences=null;audioProfileReadContext=null
        refreshAudioPolicy() // A new or unavailable profile remains silent until its data is validated.
        if(id==null)return
        val original=protectedSessions.securityContext()
        audioProfileReadContext=original
        audioProfileJob=lifecycleScope.launch{
            try{
                val repo=ProfilePracticeRepository(LocalDatabase.get(this@MainActivity),ProfilePracticeStore(this@MainActivity))
                val value=repo.read(id){original.profileId==id&&protectedSessions.decisionForLocalContext(original)==PolicyDecision.LOCAL_ONLY}
                if(audioProfileId==id&&original.profileId==id&&protectedSessions.decisionForLocalContext(original)==PolicyDecision.LOCAL_ONLY){
                    audioProfilePreferences=value;refreshAudioPolicy()
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){/* Keep the selected profile silent. */}
        }
    }
    private fun acceptProfileAudio(id:String,value:ProfilePracticePreferences,original:SecurityContext){
        if(audioProfileId!=id||original.profileId!=id||protectedSessions.decisionForLocalContext(original)!=PolicyDecision.LOCAL_ONLY)return
        audioProfileJob?.cancel()
        audioProfilePreferences=value;refreshAudioPolicy()
    }

    private fun simulate(gesture:LabGesture,contacts:Boolean=true){
        val id=session?:return
        val t=SystemClock.elapsedRealtime();val trace=TrajectoryRecognizer.fixture(gesture,"local",t,contacts)
        val candidate=TrajectoryRecognizer.recognize(trace,syntheticCalibration,t,preferences.sensitivity.minConfidence)
        val spell=candidate.spellId?.takeIf{candidate.confidence>=preferences.sensitivity.minConfidence}?:run{result="Gesto desconhecido ou abaixo da sensibilidade";return}
        val intent=EffectIntent(SpellConfirmed(Envelope(sessionId=id,profileId="local",source=Source.SIMULATED,monotonicTimeMs=t),spell,candidate.confidence,Context.LAB),Capability.LED,40,1000)
        val rendered=policy.allowSimulation(intent,t)&&fake.render(intent)
        result=if(rendered) "SIMULADO: "+spell+" reconhecido; LED virtual" else "Ação bloqueada"
        if(rendered && fake.lastEffect!=null && effectiveAudioAllowed() && preferences.spellSound){
            LabGesture.entries.firstOrNull{it.id==spell}?.let{
                speech.playSimulationEffect(it,protectedSessions.securityContext())
            }
        }
        fake.stop()
    }
    private fun savePreferences(next:LocalPreferences){
        if(!preferencesReady || saving)return
        saving=true
        if((next.reducedMotion&&!preferences.reducedMotion)||(!next.sound&&preferences.sound)||(!next.narrationSound&&preferences.narrationSound)||(!next.spellSound&&preferences.spellSound))stopAll()
        lifecycleScope.launch { try{preferenceStore.save(next);preferences=next;refreshAudioPolicy();preferenceStatus="Preferências salvas"}catch(e:CancellationException){throw e}catch(_:Exception){preferenceStatus="Falha ao salvar; configuração anterior mantida"}finally{saving=false} }
    }
    internal fun prepareDiagnosticExport(mode: DiagnosticMode): String? {
        val c = lab.caster
        val report = DiagnosticReport.create(mode, Build.VERSION.SDK_INT, c.kind, c.subscribed, c.batteryPercent,
            c.firmware, lab.lastScanError, lab.lastGattStatus)
        return DiagnosticEnvelope.encodeAuthorized(report, protectedSessions, protectedSessions.securityContext())
    }

    private fun exportReport(mode:DiagnosticMode){
        if(pendingReport!=null)return
        val raw=prepareDiagnosticExport(mode)
        if(raw==null){exportStatus="Contexto de diagnóstico indisponível";return}
        pendingReport=raw
        try{exportDocument.launch("mundo-magia-diagnostico.json")}catch(_:Exception){
            pendingReport=null;pendingReportUri=null;exportStatus="Seletor indisponível"
        }
    }
    private fun confirmDiagnosticExport(){
        val report=pendingReport?:return
        val uri=pendingReportUri?:return
        if(diagnosticWriting)return
        pendingReport=null;pendingReportUri=null;diagnosticWriting=true
        val security=protectedSessions.securityContext()
        lifecycleScope.launch{
            try{
                val ok=withContext(Dispatchers.IO){
                    check(protectedSessions.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)
                    contentResolver.openOutputStream(uri,"wt")?.use{
                        DiagnosticEnvelope.writeAuthorized(it,report,protectedSessions,security)
                    }?:false
                }
                exportStatus=if(ok)"Relatório sanitizado salvo" else "Gravação não confirmada; confira o destino."
            }catch(e:CancellationException){throw e}catch(_:Exception){exportStatus="Não foi possível salvar o relatório"}
            finally{diagnosticWriting=false}
        }
    }
    private fun emergencyStop() {
        pendingReport=null;pendingReportUri=null
        val stopped=EmergencyStopCoordinator.stop(protectedSessions,LightingScheduleVault(this),::closeLocalSessions)
        emergencyStatus=when{
            stopped.local&&stopped.schedule->"Sessões encerradas. Confira se os efeitos físicos cessaram."
            !stopped.schedule->"Revogação da programação não confirmada; confira os equipamentos."
            else->"Programação revogada; encerramento de uma sessão local não confirmado."
        }
    }
    // Navigation/lifecycle revokes local sessions silently on success.
    // A failed cleanup must remain visible, even without an emergency-button press.
    private fun stopAll(){
        val revoked=runCatching{protectedSessions.revokeAll()}.isSuccess
        val closed=runCatching{closeLocalSessions(protectedSessions.generation())}.isSuccess
        if(!revoked||!closed)emergencyStatus="Encerramento de sessão local não confirmado; confira os equipamentos."
    }
    private fun closeLocalSessions(epoch:Int){
        // Try every cleanup independently. The coordinator must not report
        // success if a local operation throws, nor skip the remaining consumers.
        var closed=true
        fun attempt(action:()->Unit){if(runCatching(action).isFailure)closed=false}
        attempt{stopEpoch=epoch}
        attempt{session=null}
        attempt{syntheticCalibration=null}
        attempt{result=""}
        attempt{speech.stop()}
        attempt{policy.stop()}
        attempt{fake.stop()}
        attempt{lab.disconnect()}
        check(closed){"Encerramento local não confirmado"}
    }
    /** Read-only virtual evidence of acquisition ownership, not a hardware energy measurement. */
    internal fun essentialAcquisitionIdle()=lab.acquisitionIdle()&&speech.acquisitionIdle()
    override fun onStop(){stopAll();super.onStop()}
    override fun onDestroy(){speech.close();super.onDestroy()}
}

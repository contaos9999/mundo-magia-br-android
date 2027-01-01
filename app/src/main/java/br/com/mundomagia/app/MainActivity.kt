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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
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
    TOWER("Ajustes"),
}

private val towerSections = setOf(MagicSection.SETTINGS, MagicSection.TV, MagicSection.ABOUT)

class MainActivity: androidx.fragment.app.FragmentActivity() {
    private lateinit var lab: BleLab
    private var stopEpoch by mutableIntStateOf(0)
    private val protectedSessions=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private lateinit var speech:LocalSpeechLab
    private lateinit var audioLimit:AudioLimit
    private lateinit var castleSound:CastleSound
    private lateinit var castleSoundChoice:CastleSoundChoice
    private var onScreen by mutableStateOf(false)
    /** "Parar tudo" also silences the castle, until the next door is crossed. */
    private var castleQuiet by mutableStateOf(false)
    private var nativeHome:NativeHomeLightAccess?=null
    private val policy=SessionPolicy()
    private val fake=SimulatedWand()
    private lateinit var preferenceStore: LocalPreferencesStore
    private var preferences by mutableStateOf(LocalPreferences())
    private var preferencesReady by mutableStateOf(false)
    private var audioProfileId by mutableStateOf<String?>(null)
    private var audioProfilePreferences by mutableStateOf<ProfilePracticePreferences?>(null)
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
    private var closings by mutableStateOf<List<AppClosing>>(emptyList())
    private val exportDocument=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        if(uri==null||pendingReport==null){
            pendingReport=null;pendingReportUri=null;exportStatus="Exportação cancelada"
        }else{
            pendingReportUri=uri
            exportStatus="Lugar escolhido. Agora toque em Confirmar e guardar."
        }
    }
    private var syntheticCalibration:MotionCalibration? by mutableStateOf(null)
    private var session: String? by mutableStateOf(null)
    private val resultNotice=NoticeState("Nenhuma tentativa")
    private var result by resultNotice
    private val emergencyStatusNotice=NoticeState<String?>(null)
    private var emergencyStatus by emergencyStatusNotice
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        // The answer shows on the page that asked for it: the search starts, or the page says what is missing.
        if(lab.hasPermissions())lab.scan() else lab.permissionRefused(
            listOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT).any(::shouldShowRequestPermissionRationale))
    }
    override fun onCreate(savedInstanceState: Bundle?){
        super.onCreate(savedInstanceState);lab=BleLab(this,protectedSessions);speech=LocalSpeechLab(this,protectedSessions,visualHostAvailable=true);audioLimit=AudioLimit(this);castleSound=CastleSound(this){audioLimit.percent()};castleSoundChoice=CastleSoundChoice(this);preferenceStore=LocalPreferencesStore(this)
        nativeHome=try{createNativeHomeLightAccess(this)}catch(_:Exception){null}
        lifecycleScope.launch { try { preferences=preferenceStore.read();preferencesReady=true;refreshAudioPolicy();preferenceStatus="" } catch(e:CancellationException){throw e} catch(_:Exception){preferenceStatus="Preferências incompatíveis ou indisponíveis; dados preservados"} }
        val selectionStore=ActiveProfileSelection(this)
        val roomServers=RoomServerStore(this)
        val deviceOwner=AndroidDeviceOwner(this)
        lifecycleScope.launch(Dispatchers.IO){runCatching{audioLimit.forgetFormerPin()}}
        setContent {
            // The screen stays on while the wand is connected; a locked phone would end the connection.
            val wandOn=lab.caster.kind!=null||lab.connecting||lab.reconnecting
            SideEffect{if(wandOn)window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)}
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
                        emergencyStatus="Não deu para trocar de perfil. Olhe os aparelhos e o horário marcado e tente de novo."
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
                    // Opening the app is not a change of profile: an hour already marked by this profile stays marked.
                    if(restored!=null&&protectedSessions.securityContext().profileId==null){
                        val vault=LightingScheduleVault(this@MainActivity)
                        withContext(Dispatchers.IO){vault.keepOnlyFor(restored)}
                        if(protectedSessions.securityContext().profileId==null){
                            stopEpoch=protectedSessions.bindProfile(restored)
                            selectionStore.save(restored)
                        }
                    }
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
            var returnToDuels by rememberSaveable { mutableStateOf(false) }
            // The castle door leads to the library; the book opens there. Shortcuts go straight to the book.
            var inLibrary by rememberSaveable { mutableStateOf(false) }
            val wizard by remember(selectedProfileId) { selectedProfileId?.let { LocalDatabase.get(this@MainActivity).dao().observeProfile(it) } ?: kotlinx.coroutines.flow.flowOf(null) }
                .collectAsState(null)
            val house = wizard?.house.orEmpty()
            var gatePassed by remember { mutableStateOf(CastleGate.passed) }
            var crossing by remember { mutableIntStateOf(0) }
            var lastDoor by remember { mutableStateOf<Offset?>(null) }
            var castleSoundOn by remember { mutableStateOf(castleSoundChoice.on()) }
            var trainMovement by rememberSaveable { mutableStateOf<String?>(null) }
            var tvAddress by rememberSaveable { mutableStateOf("") }
            val bookStateHolder=rememberSaveableStateHolder()

            fun open(next: MagicSection?, destination: SchoolDestination? = null) {
                stopAll()
                featureId = null
                returnToBook = false
                returnToDuels = false
                inLibrary = false
                schoolDestination = destination
                restorationNavDestination = destination
                mediaSpellFilter = null
                section = next
            }

            fun openFeature(id: String) {
                stopAll()
                trainMovement = null
                tvAddress = ""
                schoolDestination = null
                featureId = id
            }
            // The wand plays in the whole school. Teaching it is one tap away and returns to the castle.
            val wandPlay = rememberWandPlay(lab.caster, selectedProfileId) { open(MagicSection.WAND); featureId = "wand_control" }
            val spellCue = speech.optionalVisualCue
            LaunchedEffect(spellCue?.serial) { if (section == MagicSection.SCHOOL) spellCue?.let { lab.caster.castLight(it.spellId) } }
            fun goBack() {
                when {
                    section == MagicSection.ADVENTURE_SCENES -> {
                        open(MagicSection.SCHOOL, SchoolDestination.ADVENTURES)
                        featureId = "missions"
                    }
                    returnToBook -> open(MagicSection.SCHOOL, SchoolDestination.BOOK)
                    returnToDuels -> open(MagicSection.MULTIPLAYER)
                    featureId != null -> {
                        stopAll()
                        featureId = if (guardianFeatures.any { it.id == featureId }) "guardian" else null
                        mediaSpellFilter = null
                        pendingReport = null
                        pendingReportUri = null
                    }
                    section in towerSections -> open(MagicSection.TOWER)
                    section == MagicSection.SCHOOL && restorationNavDestination == SchoolDestination.BOOK && !inLibrary -> { stopAll(); inLibrary = true }
                    else -> open(null)
                }
            }
            /** Every door of the castle, of the duel hall and of the tower. */
            fun cross(door: CastleDoor) {
                castleQuiet = false
                crossing++
                if (section == null) lastDoor = door.door
                when (door.id) {
                    "BOOK" -> { open(MagicSection.SCHOOL, SchoolDestination.BOOK); inLibrary = true }
                    libraryDoor.id -> open(MagicSection.SCHOOL, SchoolDestination.BOOK)
                    "TRAINING" -> open(MagicSection.SCHOOL, SchoolDestination.TRAINING)
                    "ADVENTURES" -> open(MagicSection.SCHOOL, SchoolDestination.ADVENTURES)
                    "training_duel" -> { open(MagicSection.SCHOOL, SchoolDestination.TRAINING); featureId = door.id; returnToDuels = true }
                    "arena", "lan", "private_room", "my_profile", "companion", "personal_spells" -> openFeature(door.id)
                    else -> open(MagicSection.valueOf(door.id))
                }
            }
            val library = section == MagicSection.SCHOOL && restorationNavDestination == SchoolDestination.BOOK && inLibrary
            val commonRoom = section == MagicSection.SCHOOL && restorationNavDestination == null && featureId == null
            val inPlace = section == null || section == MagicSection.TOWER || section == MagicSection.MULTIPLAYER && featureId == null || library || commonRoom
            // The whole app has a soundtrack: in front in the castle and its halls, behind in the rooms.
            val ambience = when {
                !onScreen || castleQuiet || !castleSoundOn || !preferencesReady || !effectiveAudioAllowed() -> null
                else -> when (section) {
                    null -> CastleAmbience.CASTLE
                    MagicSection.MULTIPLAYER -> if (inPlace) CastleAmbience.DUELS else CastleAmbience.DUEL_ROOM
                    MagicSection.TOWER -> CastleAmbience.TOWER
                    MagicSection.SETTINGS, MagicSection.TV -> CastleAmbience.SETTINGS
                    MagicSection.ABOUT -> CastleAmbience.CREATOR
                    MagicSection.WAND -> CastleAmbience.TRAINING
                    MagicSection.HOME -> CastleAmbience.HOME
                    MagicSection.VISUAL -> CastleAmbience.EFFECTS
                    MagicSection.ADVENTURE_SCENES -> CastleAmbience.ADVENTURES
                    MagicSection.SCHOOL -> when (restorationNavDestination) {
                        SchoolDestination.BOOK -> if (library) CastleAmbience.LIBRARY else CastleAmbience.BOOK
                        SchoolDestination.TRAINING -> if (returnToDuels) CastleAmbience.DUEL_ROOM else CastleAmbience.TRAINING
                        SchoolDestination.ADVENTURES -> CastleAmbience.ADVENTURES
                        null -> if (commonRoom) CastleAmbience.COMMON_ROOM else CastleAmbience.PROFILE
                    }
                }
            }
            val presence = when {
                speech.speaking -> CastlePresence.UNDER_VOICE
                inPlace -> CastlePresence.FRONT
                else -> CastlePresence.BEHIND
            }
            LaunchedEffect(ambience, presence) { castleSound.ambience(ambience, presence) }
            fun castleEffect(effect: CastleEffect) {
                if (castleSoundOn && preferencesReady && effectiveAudioAllowed() && !speech.speaking) castleSound.play(effect)
            }

            val mission = todayMission(LocalDatabase.get(this@MainActivity), selectedProfileId.takeIf { section == null })
            var letterOpen by rememberSaveable { mutableStateOf(false) }
            var pointsOpen by rememberSaveable { mutableStateOf(false) }
            val members = houseMembers(LocalDatabase.get(this@MainActivity), house).orEmpty()
            /** The letter leads straight to where its mission happens. */
            fun accept(today: DailyMission) {
                letterOpen = false
                castleQuiet = false
                crossing++
                open(MagicSection.SCHOOL, if (today.kind == MissionKind.STORY || today.kind == MissionKind.LESSON) SchoolDestination.ADVENTURES else SchoolDestination.TRAINING)
                adventureStoryId = today.story?.id
                featureId = when (today.kind) { MissionKind.STORY -> "missions"; MissionKind.LESSON -> "school"; MissionKind.PRACTICE -> "gesture"; MissionKind.DUEL -> "training_duel" }
                returnToDuels = today.kind == MissionKind.DUEL
            }
            BackHandler(enabled = section != null) { goBack() }
            if(!gatePassed && section == null) {
                MaterialTheme(colorScheme = essentialColorScheme(), typography = essentialTypography()) {
                    CastleArrival(featurePolicy().motion, onGate = { castleEffect(CastleEffect.GATE) }) {
                        if (!gatePassed) { CastleGate.passed = true; gatePassed = true; crossing++ }
                    }
                }
            } else if(!selectionReady) {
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
                    CompositionLocalProvider(LocalMagicVoice provides voice, LocalDeviceOwner provides deviceOwner, LocalHouse provides house) {
                    val notices: @Composable () -> Unit = {
                        emergencyStatus?.let { message ->
                            val displayedRevision=emergencyStatusNotice.revision
                            NoticeText(message,revision=displayedRevision,critical=true,onAcknowledged={if(emergencyStatusNotice.revision==displayedRevision)emergencyStatus=null})
                        }
                        OpenCasterAutomaticFeedback(speech.optionalVisualCue, protectedSessions, featurePolicy().motion,
                            speech::dismissOptionalVisual, ::emergencyStop)
                    }
                    Box(Modifier.fillMaxSize()) {
                    if (inPlace) {
                        val motion = featurePolicy().motion
                        val hall = section == MagicSection.MULTIPLAYER
                        if (section == null) PrepareRooms(house)
                        key(section, house.takeIf { commonRoom }) {
                            CastlePlace(
                                picture = when { section == null -> R.drawable.castle_menu; hall -> R.drawable.castle_duels; library -> R.drawable.castle_library
                                    commonRoom -> commonRoomPicture(house); else -> R.drawable.castle_tower },
                                motion = motion, from = lastDoor.takeIf { section == null },
                                onDoor = ::cross, onStart = { castleEffect(CastleEffect.DOOR) },
                                life = { phase -> when { section == null -> castleLife(phase); hall -> hallLife(phase); library -> libraryLife(phase); commonRoom -> commonRoomLife(phase, houseLight(house)); else -> towerLife(phase) } },
                            ) { enter ->
                                val top: @Composable () -> Unit = {
                                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                                        if (section == null) CastleSoundButton(castleSoundOn, preferencesReady && effectiveAudioAllowed()) { castleSoundOn = it; castleQuiet = false; castleSoundChoice.save(it) }
                                        else OutlinedButton(onClick = { onBackPressedDispatcher.onBackPressed() }) { Text("Voltar ao castelo") }
                                        AccessibleEmergencyStop(::emergencyStop)
                                    }
                                    notices()
                                }
                                when {
                                    section == null -> CastleMenu(top, mission?.let { today -> { MissionSign(today) { letterOpen = true } } }, enter)
                                    library -> CastleLibrary(top, enter)
                                    commonRoom -> CastleRoomMenu(commonRoomTitle(house), wizard?.let { "Que bom te ver, ${it.nickname}!" } ?: "Conte quem você é para começar.", profileDoors, top,
                                        if (selectedProfileId == null) null else { { HousePointsCard(members, house, selectedProfileId) { pointsOpen = true } } }, enter)
                                    hall -> CastleRoomMenu("Clube de Duelos", "Com quem você quer duelar?", duelDoors(roomServer), top, enter = enter)
                                    else -> CastleRoomMenu("Ajustes", "A torre onde tudo se acerta.", towerDoors, top, enter = enter)
                                }
                            }
                        }
                    } else Column(
                        Modifier
                            .privateStarBackground()
                            .houseBackground(house)
                            .safeDrawingPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val current = section
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(Modifier.weight(1f)) {
                                OutlinedButton(onClick = { onBackPressedDispatcher.onBackPressed() }) {
                                    Text(when { current == MagicSection.ADVENTURE_SCENES -> "Voltar à aventura"; returnToBook -> "Voltar ao livro"; returnToDuels -> "Voltar aos duelos"; featureId != null && current == MagicSection.SCHOOL && restorationNavDestination == null -> "Voltar ao salão"; featureId != null -> "Voltar ao menu"; current == MagicSection.SCHOOL && restorationNavDestination == SchoolDestination.BOOK -> "Voltar à biblioteca"; current in towerSections -> "Voltar aos ajustes"; else -> "Voltar ao castelo" })
                                }
                            }
                            AccessibleEmergencyStop(::emergencyStop)
                        }
                        notices()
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
                        val page: @Composable () -> Unit = {
                        key(current, restorationNavDestination, featureId) {
                            val pageScroll=rememberScrollState()
                            MagicNoticeViewport(Modifier.fillMaxWidth().weight(1f).pageArrival(Triple(current, restorationNavDestination, featureId), featurePolicy().motion), cinematicActive = speech.optionalVisualCue != null) {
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
        artwork = selectedFeature?.artwork ?: restorationSceneArtwork(category),
        // The arena below is already the picture of the page.
        low = featureId in setOf("training_duel", "arena", "lan", "private_room"),
    )
                                }
                                if (current != null && subFeatures.isNotEmpty() && selectedFeature == null) {
                                    RestorationFeatureGrid(subFeatures, ::openFeature)
                                } else MMBROperationalFrame(
                                    enabled = current != null && category != "book" && current != MagicSection.ABOUT &&
                                        featureId !in setOf("my_profile", "companion", "personal_spells")
                                ) {
                                when (current) {
                                    null, MagicSection.TOWER -> Unit
                                    MagicSection.ABOUT -> AboutCreatorScreen(featurePolicy().motion)
                                    MagicSection.WAND -> {
                                        if (featureId == "wand_control") DevicesPanel(lab, stopEpoch, speech) {
                                            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))
                                        } else DeviceStatePanel(lab) { openFeature("wand_control") }
                                    }
                                    MagicSection.SCHOOL -> CompositionLocalProvider(LocalWandPlay provides wandPlay) {
IndependentV1Panel(
                                            ::stopAll, speech, stopEpoch, this@MainActivity,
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
                                        LocalArenaEntry(stopEpoch,::stopAll,this@MainActivity,protectedSessions,::selectProfile,featurePolicy().motion)
                                            }
                                            "lan" -> {
                                        LanDuelPanel(stopEpoch,::stopAll,protectedSessions,::selectProfile,lab,speech,motionAllowed=featurePolicy().motion){
                                            permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))
                                        }
                                            }
                                            "private_room" -> {
                                        roomServer?.let { PrivateRoomPanel(stopEpoch, ::stopAll, protectedSessions, it, featurePolicy().motion) }
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.HOME -> {
                                        when (featureId) {
                                            "virtual_home" -> {
                                        VirtualHomePanel(::stopAll,protectedSessions,stopEpoch)
                                            }
                                            "scenes" -> {
                                        ResidentialScenePanel(protectedSessions,stopEpoch,::stopAll)
                                            }
                                            "home_diag" -> {
                                        ResidentialDiagnosticPanel(stopEpoch,::stopAll,protectedSessions)
                                            }
                                            "lighting" -> LampPanel(nativeHome,stopEpoch,::stopAll,protectedSessions){openFeature("scenes")}
                                            "schedule" -> {
                                        LightingSchedulePanel(protectedSessions,stopEpoch,::stopAll){openFeature("scenes")}
                                            }
                                            else -> Unit
                                        }
                                    }
                                    MagicSection.ADVENTURE_SCENES -> {
                                        ResidentialScenePanel(protectedSessions,stopEpoch,::stopAll)
                                    }
                                    MagicSection.TV -> {
                                        when (featureId) {
                                            "tv_probe" -> {
                                        TvFinderPanel(stopEpoch,::stopAll,protectedSessions){brand,ip->
                                            openFeature(when(brand){NativeTvBrand.SAMSUNG->"samsung";NativeTvBrand.LG_WEBOS->"lg";NativeTvBrand.ANDROID_TV->"atv"})
                                            tvAddress=ip
                                        }
                                            }
                                            "samsung" -> {
                                        NativeTvProbePanel(stopEpoch,::stopAll,protectedSessions,address=tvAddress)
                                            }
                                            "lg" -> {
                                        LgWakePanel(stopEpoch,::stopAll,protectedSessions,tvAddress)
                                            }
                                            "atv" -> {
                                        AtvNativePanel(stopEpoch,::stopAll,protectedSessions,tvAddress)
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
                                            "room_server" -> RoomServerPanel(roomServers) { roomServer = roomServers.read() }
                                            "simulator" -> {
AccessibleSectionTitle("Simulador isolado",large=true)
                                        MMBROptionGrid(listOf(0,1)) { action ->
                                            when(action) {
                                                0 -> { Button(onClick={val id=UUID.randomUUID().toString();policy.start(id);session=id;syntheticCalibration=null;result="Sessão simulada iniciada"}){Text("Começar a simulação")} }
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
                                            GuardianSafetyPanel(audioLimit,::stopAll)
                                            }
                                            "preferences" -> MagicRoomSurface {
                                            PreferencesPanel(preferences,preferencesReady&&!saving,::savePreferences,preferenceStatus,preferenceStatusNotice.revision)
                                            }
                                            "diagnostics" -> {
                                        MagicGuidance("Guarde um relatório para pedir ajuda.",details="Você escolhe onde guardar e confirma antes. Nada é enviado pela internet.")
                                        LaunchedEffect(Unit){closings=withContext(Dispatchers.IO){CrashNotes.read(applicationContext)}}
                                        AppClosingsCard(closings)
                                        MMBRSectionCard("O que vai no relatório"){
                                            Text("Vai: versão do Android e do aplicativo e, da última conexão com a varinha, a bateria, o firmware e os códigos de falha. Se o aplicativo fechou sozinho, vai também o motivo.")
                                            Text("Não vai: nomes, endereço do aparelho, senhas ou movimentos.")
                                        }
                                        Button(enabled=pendingReport==null&&!diagnosticWriting,onClick={exportReport(DiagnosticMode.PHYSICAL_LAB)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){Text("Guardar o relatório")}
                                        AdultTools("Teste do relatório"){OutlinedButton(enabled=pendingReport==null&&!diagnosticWriting,onClick={exportReport(DiagnosticMode.SIMULATOR)}){Text("Guardar um relatório de teste")}}
                                        if(pendingReportUri!=null){
                                            Button(enabled=!diagnosticWriting,onClick={confirmDiagnosticExport()}){Text("Confirmar e guardar")}
                                            OutlinedButton(onClick={pendingReport=null;pendingReportUri=null;exportStatus="Exportação cancelada"}){Text("Cancelar")}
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
                    if (section == null && letterOpen && mission != null) MissionLetter(mission, house, ::accept) { letterOpen = false }
                    if (commonRoom && pointsOpen && selectedProfileId != null) HousePointsPage(members, house, selectedProfileId) { pointsOpen = false }
                    CastleDoorLight(crossing, featurePolicy().motion)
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
        // Without a live link, the last reading is what can help.
        val last = lab.lastSeen.takeIf { c.kind == null }
        val report = DiagnosticReport.create(mode, Build.VERSION.SDK_INT, c.kind ?: last?.kind, c.subscribed, c.batteryPercent ?: last?.battery,
            last?.firmware ?: c.firmware, lab.lastScanError, lab.lastGattStatus, closings = closings)
        return DiagnosticEnvelope.encodeAuthorized(report, protectedSessions, protectedSessions.securityContext())
    }

    private fun exportReport(mode:DiagnosticMode){
        if(pendingReport!=null)return
        val raw=prepareDiagnosticExport(mode)
        if(raw==null){exportStatus="Não deu para preparar o relatório. Tente de novo.";return}
        pendingReport=raw
        try{exportDocument.launch("mundo-magia-diagnostico.json")}catch(_:Exception){
            pendingReport=null;pendingReportUri=null;exportStatus="O celular não abriu a escolha de arquivo."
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
                exportStatus=if(ok)"Relatório guardado!" else "Não sei se foi guardado. Confira o lugar escolhido."
            }catch(e:CancellationException){throw e}catch(_:Exception){exportStatus="Não foi possível salvar o relatório"}
            finally{diagnosticWriting=false}
        }
    }
    private fun emergencyStop() {
        castleQuiet=true;runCatching{castleSound.stop()}
        pendingReport=null;pendingReportUri=null
        val stopped=EmergencyStopCoordinator.stop(protectedSessions,LightingScheduleVault(this)){epoch->
            // The wand goes first: nothing else may delay it.
            val wand=runCatching{lab.disconnect(WandEventCause.EMERGENCY)}.isSuccess
            closeLocalSessions(epoch)
            check(wand){"Encerramento local não confirmado"}
        }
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
        attempt{lab.endSession()}
        check(closed){"Encerramento local não confirmado"}
    }
    /** Read-only virtual evidence of acquisition ownership, not a hardware energy measurement. */
    internal fun essentialAcquisitionIdle()=lab.acquisitionIdle()&&speech.acquisitionIdle()
    internal fun castleSounding()=!castleSound.idle
    override fun onStart(){super.onStart();onScreen=true;lab.onForeground()}
    override fun onStop(){onScreen=false;castleSound.stop();stopAll();lab.onBackground();super.onStop()}
    override fun onDestroy(){lab.disconnect(WandEventCause.CLOSED);speech.close();castleSound.stop();super.onDestroy()}
}

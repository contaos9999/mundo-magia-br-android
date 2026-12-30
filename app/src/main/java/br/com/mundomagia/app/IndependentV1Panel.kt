package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import java.util.UUID

/** Local V1 preview; never invokes a physical effect or microphone. */
@Composable fun IndependentV1Panel(onProfileChange:()->Unit,speech:LocalSpeechLab,stopEpoch:Int,activity:androidx.activity.ComponentActivity,pinVault:ParentPinVault, selectedProfileId: String?, onSelectedProfile: (String?) -> Unit, globalPreferences:LocalPreferences?=null,authority:ProtectedSessionAuthority,adventureStoryId:String? = null,onOpenAdventureScenes:((String)->Unit)? = null,onProfilePreferences:(String,ProfilePracticePreferences,SecurityContext)->Unit={_,_,_->},destination:SchoolDestination?=null,onDestinationReached:()->Unit={},motionAllowed:Boolean=false,onOpenSpellMedia:((String)->Unit)?=null,bookOnly:Boolean=false,screenDestination:SchoolDestination?=null,featureId:String?=null,onResumeJourney:(()->Unit)?=null,bookScroll:androidx.compose.foundation.ScrollState?=null){
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    val dao=db.dao()
    val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var active by remember{mutableStateOf<ProfileRow?>(null)}
    var nickname by remember{mutableStateOf("")}
    var house by remember{mutableStateOf("")}
    var left by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    val statusNotice=remember{NoticeState("Carregando perfis locais") };var status by statusNotice
    var attempts by remember{mutableStateOf(0)}
    var successes by remember{mutableStateOf(0)}
    var query by rememberSaveable{mutableStateOf("")}
    var selectedArtworkId by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogueReturnScroll by rememberSaveable { mutableStateOf(0) }
    var restoreCatalogueScroll by rememberSaveable { mutableStateOf(false) }
    var difficulty by rememberSaveable{mutableStateOf<Difficulty?>(null)}
    var favorites by remember{mutableStateOf<Set<String>>(emptySet())}
    var favoritesOnly by rememberSaveable{mutableStateOf(false)}
    val catalogueGridState=rememberLazyGridState()
    var guideSpell by remember(active?.id){mutableStateOf<String?>(null)}
    var target by remember(active?.id){mutableStateOf(LabGesture.UP)}
    var touchHint by remember(active?.id){mutableStateOf<String?>(null)}
    val practiceStore=remember(context,db){ProfilePracticeRepository(db,ProfilePracticeStore(context))}
    var profilePreferences by remember(active?.id){mutableStateOf<ProfilePracticePreferences?>(null)}
    val practiceStatusNotice=remember(active?.id){NoticeState("Carregando preferências do perfil.") };var practiceStatus by practiceStatusNotice
    var savingPractice by remember(active?.id){mutableStateOf(false)}
    val preferenceProfile=active?.id
    LaunchedEffect(preferenceProfile,stopEpoch){
        // A revocation can interrupt the initial Room read. Retry a missing
        // value with the fresh generation; do not reset a loaded preference.
        if(preferenceProfile!=null&&profilePreferences==null&&!savingPractice)try{val security=authority.securityContext()
            val value=practiceStore.read(preferenceProfile){security.profileId==preferenceProfile&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY}
            profilePreferences=value;onProfilePreferences(preferenceProfile,value,security);practiceStatus="Preferências do perfil carregadas."}
        catch(e:CancellationException){throw e}catch(_:Exception){practiceStatus="Preferências incompatíveis; treino configurável indisponível."}
    }
    val effectivePreferences=profilePreferences.takeIf{globalPreferences!=null&&!savingPractice}
    // The learned threshold could only make recognition stricter, so touch play no longer applies it. Stored data stays.
    val minConfidence=effectivePreferences?.threshold(checkNotNull(globalPreferences),AdaptiveThreshold.baseline)?:1.0
    suspend fun refresh(profileId:String?,security:SecurityContext=authority.securityContext()){
        val next=checkNotNull(ProfileSnapshots.loadAuthorized(db,profileId,authority,security))
        check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)
        profiles=next.profiles;attempts=next.attempts;successes=next.successes;favorites=next.favorites
        active=next.active
        if(next.active?.id!=profileId)onSelectedProfile(null)
    }
    fun clearActive(){active=null;attempts=0;successes=0;favorites=emptySet();favoritesOnly=false;guideSpell=null}
    LaunchedEffect(dao,stopEpoch) {
        if(ready)return@LaunchedEffect
        try {
            onSelectedProfile(selectedProfileId)
            refresh(selectedProfileId)
            active?.let {
                nickname = it.nickname
                left = it.handedness == "LEFT"
                house = it.house
            }
            ready = true
            status = if(active!=null) "" else "Escolha ou crie um perfil."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "Banco indisponível; dados preservados."
        }
    }
    val showBook = bookOnly ||
        screenDestination == SchoolDestination.BOOK
    val showTraining =
        screenDestination == SchoolDestination.TRAINING
    val showAdventures =
        screenDestination == SchoolDestination.ADVENTURES
    val showProfile =
        !showBook && !showTraining && !showAdventures


    fun display(id: String) = featureId == null || featureId == id

    MagicRoomSurface(
        arrivalRequested = ready && active == null &&
            (destination == SchoolDestination.TRAINING || destination == SchoolDestination.ADVENTURES),
        // The book has its own page; here only its notices remain, without an empty frame.
        frame = !showBook,
    ) {
    if (!showBook) {
    if ((showProfile && display("my_profile")) || (active == null && featureId != "backup")) {
    AccessibleSectionTitle("Meu perfil",large=true)
    ProfileHouseIdentity(active?.nickname, active?.house.orEmpty())
    active?.let { current -> PlayerJourneySummary(db,current.id,attempts,successes,favorites.size,onResumeJourney) }
    MagicGuidance("Escolha o seu nome, a sua mão e a sua casa.")
    OutlinedTextField(value=nickname,onValueChange={nickname=it.take(30)},label={Text("Apelido do perfil")},singleLine=true,enabled=ready&&!busy)
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        FilterChip(selected=!left,onClick={left=false},enabled=ready&&!busy,label={Text("Destro")})
        FilterChip(selected=left,onClick={left=true},enabled=ready&&!busy,label={Text("Canhoto")})
    }
    ProfileHousePicker(house,ready&&!busy){selected->
        if(house!=selected&&validProfileHouse(selected)){
            house=selected
            speech.playHouseSelection(authority.securityContext())
        }
    }
    Button(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy&&house.isNotEmpty()&&validProfileHouse(house)&&ProfileRules.normalizeNickname(nickname)!=null,onClick={
        val name=ProfileRules.normalizeNickname(nickname)?:return@Button;busy=true;onProfileChange();clearActive()
        val row=ProfileRow(UUID.randomUUID().toString(),name,if(left)"LEFT" else "RIGHT",house)
        val security=authority.securityContext()
        scope.launch{try{check(ProfileSnapshots.createAuthorized(db,row,authority,security));check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY);onSelectedProfile(row.id);refresh(row.id);nickname=row.nickname;house=row.house;status=if(active?.id==row.id)"Perfil criado e ativo: "+row.nickname else "Perfil criado; ativação não confirmada."}catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível criar o perfil"}finally{busy=false}}
    }){Text(if(active==null)"Criar perfil" else "Criar outro perfil")}
    MMBROptionGrid(profiles.toList()) { p -> OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy,onClick={
        busy=true;onProfileChange();clearActive();onSelectedProfile(p.id);val security=authority.securityContext();scope.launch{try{refresh(p.id,security);nickname=p.nickname;left=p.handedness=="LEFT";house=p.house;status=""}catch(e:CancellationException){throw e}catch(_:Exception){active=null;status="Falha ao carregar perfil"}finally{busy=false}}
    }){Text(if(active?.id==p.id)"Ativo: "+p.nickname else "Selecionar "+p.nickname)}
    }
    }
    }
    active?.let{p->ProfileScopedContent(p.id){
        if (showProfile && display("my_profile")) {
        Button(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy&&house.isNotEmpty()&&validProfileHouse(house)&&ProfileRules.normalizeNickname(nickname)!=null,onClick={
            val name=ProfileRules.normalizeNickname(nickname)?:return@Button;busy=true;onProfileChange()
            val edited=p.copy(nickname=name,handedness=if(left)"LEFT" else "RIGHT",house=house)
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.updateAuthorized(db,edited,authority,security));refresh(edited.id,security);status="Perfil atualizado"}catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao atualizar perfil"}finally{busy=false}}
        }){Text("Salvar alterações do perfil")}
        }
        if (showTraining && display("performance")) {
        Text("Treino simulado: "+successes+" acertos / "+attempts+" tentativas")
        MMBROptionGrid(LabGesture.entries.toList()) { g -> OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy,onClick={
            busy=true
            val now=SystemClock.elapsedRealtime();val cal=MotionCalibrator.calibrate(p.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
            val candidate=TrajectoryRecognizer.recognize(TrajectoryRecognizer.fixture(g,p.id,now),cal,now,0.85)
            val accepted=candidate.matches(g,0.85)
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.recordAuthorized(db,PracticeRow(UUID.randomUUID().toString(),p.id,g.id,accepted,true,System.currentTimeMillis()),authority,security));refresh(p.id,security);status=if(accepted)"Trajetória simulada reconhecida" else "Trajetória simulada rejeitada"}catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível registrar tentativa"}finally{busy=false}}
        }){Text("Amostra simulada: "+when(g){LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"})}
        }
        }
        if (showTraining && (display("gesture") || display("practice_settings"))) {
        MagicRoomSurface(
            arrivalRequested = destination == SchoolDestination.TRAINING,
            onArrived = onDestinationReached,
        ) {
        if (display("practice_settings")) ProfilePracticeSettingsPanel(profilePreferences,savingPractice,{next->
            if(!savingPractice){savingPractice=true;onProfileChange();val selected=p.id;val security=authority.securityContext()
                scope.launch{try{practiceStore.save(selected,next){security.profileId==selected&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY};if(active?.id==selected){profilePreferences=next;onProfilePreferences(selected,next,security);practiceStatus="Preferências salvas."}}
                catch(e:CancellationException){throw e}catch(_:Exception){if(active?.id==selected)practiceStatus="Falha ao salvar; configuração anterior mantida."}
                finally{if(active?.id==selected)savingPractice=false}}
            }
        },practiceStatus,practiceStatusNotice.revision)
        if (display("gesture") && effectivePreferences != null) GestureTrainingPanel(p,stopEpoch,onProfileChange,minConfidence,authority,speech)
        }
        HorizontalDivider()
        }
        if (showAdventures && display("school")) {
        SchoolPanel(db,p,ready&&!busy,onProfileChange,speech)
        HorizontalDivider()
        }
        if (showAdventures && display("adaptive")) {
        AdaptiveAdventurePanel(db,p,attempts,onProfileChange,speech)
        HorizontalDivider()
        }
        if (showProfile && display("companion")) {
        CompanionPanel(db,p,speech,onProfileChange)
        HorizontalDivider()
        }
        if (showProfile && display("personal_spells")) {
        key(p.id){PersonalSpellPanel(db,p,pinVault,stopEpoch,onProfileChange,speech,authority)}
        HorizontalDivider()
        }
        if (showAdventures && display("minigames")) {
        key(p.id){MiniGamesPanel(db,p,speech,stopEpoch,onProfileChange,minConfidence,effectivePreferences!=null,authority)}
        HorizontalDivider()
        }
        if (showAdventures && display("missions")) {
        MagicRoomSurface(
            arrivalRequested = destination == SchoolDestination.ADVENTURES,
            onArrived = onDestinationReached,
        ) {
            AdditionalAdventurePanel(db,p,speech,onProfileChange,stopEpoch,minConfidence,effectivePreferences!=null,authority,adventureStoryId,onOpenAdventureScenes)
        }
        HorizontalDivider()
        }
        if (showTraining && display("training_duel")) {
        VirtualDuelPanel(db,p,profiles,ready&&!busy,onProfileChange,stopEpoch,activity,pinVault,authority,motionAllowed)
        HorizontalDivider()
        }
        // PersonalThresholdPanel is not offered: it could only make recognition stricter. Stored models are kept.
        if (showTraining && display("touch")) {
        AccessibleSectionTitle("Treino por toque — trajetória sintética",large=false)
        MMBROptionGrid(LabGesture.entries.toList()) { g -> FilterChip(modifier=Modifier.heightIn(min=48.dp),selected=target==g,onClick={target=g;touchHint=null},enabled=!busy,label={Text(g.ptName())}) }
        GestureHint(touchHint)
        TouchTrainingPad(target,ready&&!busy&&effectivePreferences!=null,onStart=onProfileChange,onComplete={points->
            if(!busy){
                busy=true
                val now=SystemClock.elapsedRealtime()
                val cal=MotionCalibrator.calibrate(p.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                val result=TrajectoryRecognizer.recognize(GestureTrace(p.id,Source.SIMULATED,points,true),cal,now,minConfidence)
                val expected=target;val feedback=LocalTutor.assessAuthorized(expected,result,minConfidence,false,p.id,authority,authority.securityContext());val accepted=feedback.verdict==TutorVerdict.ACCEPTED
                val security=authority.securityContext()
                scope.launch{try{
                    check(ProfileSnapshots.recordAuthorized(db,PracticeRow(UUID.randomUUID().toString(),p.id,expected.id,accepted,true,System.currentTimeMillis()),authority,security))
                    refresh(p.id,security)
                    touchHint=if(accepted)"Muito bem! Você fez o movimento." else GestureCoach.hint(expected,points,LabGesture.entries.firstOrNull{it.id==result.spellId})
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível salvar o treino"}finally{busy=false}}
            }
        })
        }
    }}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status=="Carregando perfis locais"||status=="Escolha ou crie um perfil.")
    if(!ready&&!busy&&status!="Carregando perfis locais")MagicGuidance(status)
    if(!showBook)HorizontalDivider()
    if (showProfile && display("backup")) {
    LocalBackupPanel(db,onRestored={val keep=active?.id;val security=authority.securityContext();scope.launch{try{refresh(keep,security);status=if(keep==null)"Perfis importados; selecione um perfil" else "Dados importados; perfil ativo preservado"}catch(e:CancellationException){throw e}catch(_:Exception){status="Reabra o aplicativo para atualizar os perfis"}}},onStart=onProfileChange,authority=authority)
    HorizontalDivider()
    }
    }
    if (showBook) {
    MagicRoomSurface(
        arrivalRequested = destination == SchoolDestination.BOOK,
        onArrived = onDestinationReached,
    ) {
    AccessibleCatalogueContent(AccessibleUI()){targetSize->
    Column(Modifier.fillMaxWidth().turningPage("livro",cover=true),verticalArrangement=Arrangement.spacedBy(10.dp)){
    val visibleSpells=SpellBook.search(query,difficulty).filter{!favoritesOnly||it.id in favorites}
    val selectedArtwork = visibleSpells.firstOrNull { it.id == selectedArtworkId }
    // An open page takes the whole book: search and filters wait until it closes.
    if(selectedArtwork==null){
    AccessibleSectionTitle("Escolha um feitiço",large=true)
    MagicGuidance("Toque em um desenho para abrir a página dele.",details="Explore os ${SpellBook.entries.size} feitiços, ouça suas referências e pratique os gestos no modo virtual. O treino virtual não aciona dispositivos.")
    OutlinedTextField(value=query,onValueChange={query=it.take(80)},label={Text("Pesquisar feitiço")},singleLine=true,modifier=Modifier.fillMaxWidth().testTag("catalogueSearch"))
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==null&&query.isBlank()&&!favoritesOnly,onClick={if(selectedArtworkId!=null){onProfileChange();selectedArtworkId=null;guideSpell=null;restoreCatalogueScroll=true};difficulty=null;query="";favoritesOnly=false},label={Text("Todos")}) }
            1 -> { FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==Difficulty.BASIC,onClick={difficulty=Difficulty.BASIC},label={Text("Básico")}) }
            2 -> { FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==Difficulty.INTERMEDIATE,onClick={difficulty=Difficulty.INTERMEDIATE},label={Text("Intermediário")}) }
            3 -> { FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=favoritesOnly,onClick={favoritesOnly=!favoritesOnly},enabled=active!=null,label={Text("Favoritos do perfil")}) }
            else -> Unit
        }
    }
    Text("${visibleSpells.size} de ${SpellBook.entries.size} feitiços",Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
    if(visibleSpells.isEmpty())MagicGuidance("Não achei esse feitiço. Toque em Todos para ver o livro inteiro.",modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    }
    fun closeArtwork(){
        onProfileChange();guideSpell=null;selectedArtworkId=null;restoreCatalogueScroll=true
    }
    androidx.activity.compose.BackHandler(enabled=selectedArtwork!=null){closeArtwork()}
    LaunchedEffect(selectedArtworkId,restoreCatalogueScroll){
        if(selectedArtworkId==null&&restoreCatalogueScroll){
            val scroll=bookScroll
            if(scroll!=null){
                androidx.compose.runtime.withFrameNanos { }
                kotlinx.coroutines.withTimeoutOrNull(1500){
                    snapshotFlow{scroll.maxValue}.first{it>=catalogueReturnScroll}
                }
                scroll.scrollTo(catalogueReturnScroll.coerceIn(0,scroll.maxValue))
            }
            restoreCatalogueScroll=false
        }
    }
    if (selectedArtwork == null) {
        val catalogueFontScale=androidx.compose.ui.platform.LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val catalogueColumns=if(maxWidth<300.dp||catalogueFontScale>=1.35f)1 else 2
        // A bounded lazy viewport avoids composing and decoding all 62 cards at once.
        val viewport=(LocalConfiguration.current.screenHeightDp.dp*.58f).coerceIn(240.dp,620.dp)
        LazyVerticalGrid(columns=GridCells.Fixed(catalogueColumns),state=catalogueGridState,
            modifier=Modifier.fillMaxWidth().height(viewport).testTag("catalogueLazyGrid"),
            verticalArrangement=Arrangement.spacedBy(10.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            items(visibleSpells,key={it.id}){spell->
                RestorationSpellArtwork(spell.name, CatalogueGuides.entries.getValue(spell.id), Modifier.fillMaxWidth()) {
                    onProfileChange()
                    guideSpell=null
                    catalogueReturnScroll=bookScroll?.value?:0
                    selectedArtworkId=spell.id
                    bookScroll?.let{scroll->scope.launch{scroll.scrollTo(0)}}
                }
            }
        }
        }
        PersonalCataloguePanel(db,active,query,difficulty==null&&!favoritesOnly)
    } else {
        val spell = selectedArtwork
        OutlinedButton(onClick = { closeArtwork() }, modifier = Modifier.heightIn(min = targetSize)) { Text("Voltar ao livro de feitiços") }
        key(spell.id) {
        MagicRoomSurface {
        Column(Modifier.fillMaxWidth().turningPage("pagina-"+spell.id,cover=false),verticalArrangement=Arrangement.spacedBy(10.dp)){
        RestorationSpellDetailHeader(
            spellName = spell.name,
            meaning = br.com.mundomagia.domain.NarrationContent.spell(spell),
            steps = CatalogueGuides.entries.getValue(spell.id),
        )
        val profile=active
        if(profile!=null){
            Button(modifier=Modifier.fillMaxWidth().heightIn(min=targetSize),onClick={onProfileChange();guideSpell=if(guideSpell==spell.id)null else spell.id}){Text(if(guideSpell==spell.id)"Fechar guia virtual" else "Praticar "+spell.name)}
            if(guideSpell==spell.id&&effectivePreferences!=null)key(profile.id,spell.id){CataloguePracticePanel(spell,profile.id,speech,stopEpoch,onProfileChange,minConfidence,authority,motionAllowed){practice,id,security->
                val saved=ProfileSnapshots.recordGuideAuthorized(db,practice,id,authority,security)
                if(saved&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)refresh(profile.id,security)
                saved
            }}
        }
        if(profile!=null)OutlinedButton(modifier=Modifier.heightIn(min=targetSize),enabled=ready&&!busy,onClick={
            busy=true
            val security=authority.securityContext();val remove=spell.id in favorites
            scope.launch{try{check(ProfileSnapshots.favoriteAuthorized(db,FavoriteRow(profile.id,spell.id),remove,authority,security));refresh(profile.id,security)}
            catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao salvar favorito"}finally{busy=false}}
        }){Text(if(spell.id in favorites)"Remover "+spell.name+" dos favoritos" else "Adicionar "+spell.name+" aos favoritos")}
        MMBRSectionCard("Áudio e mídias do feitiço") {
        OutlinedButton(modifier=Modifier.heightIn(min=targetSize),enabled=speech.spellAudioEnabled,onClick={onProfileChange();speech.speakSpellReference(spell)}){Text("Ouvir pronúncia individual de "+spell.name)}
        OutlinedButton(modifier=Modifier.heightIn(min=targetSize).testTag("catalogueExplanation-"+spell.id),enabled=speech.ttsReady,onClick={onProfileChange();speech.speak(spell)}){Text("Ouvir explicação de "+spell.name)}
        val alternatives=V3kAudioCatalogue.alternatives(spell.id)
        if(alternatives.isNotEmpty()){
            Text("Gravações alternativas opcionais")
            alternatives.forEachIndexed{index,entry->
                OutlinedButton(modifier=Modifier.heightIn(min=targetSize).testTag("v3kAlternative-"+entry.number),
                    enabled=speech.spellAudioEnabled&&!speech.speaking,
                    onClick={speech.previewCatalogueAlternative(entry,authority.securityContext())}){
                    Text("Ouvir alternativa "+(index+1))
                }
            }
        }
        if(onOpenSpellMedia!=null)OutlinedButton(modifier=Modifier.heightIn(min=targetSize),onClick={onOpenSpellMedia(spell.id)}){Text("Ver mídias opcionais de "+spell.name)}
        }
        val page=visibleSpells.indexOf(spell)
        fun turnTo(index:Int){onProfileChange();guideSpell=null;selectedArtworkId=visibleSpells[index].id;bookScroll?.let{scroll->scope.launch{scroll.scrollTo(0)}}}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=targetSize),enabled=page>0,onClick={turnTo(page-1)}){Text("Página anterior",textAlign=TextAlign.Center)}
            OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=targetSize),enabled=page<visibleSpells.lastIndex,onClick={turnTo(page+1)}){Text("Próxima página",textAlign=TextAlign.Center)}
        }
        }
        }
        }
    }
    }
    }
    }
    }
}

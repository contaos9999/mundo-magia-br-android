package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.saveable.rememberSaveable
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CancellationException
import java.util.UUID

/** Local V1 preview; never invokes a physical effect or microphone. */
@Composable fun IndependentV1Panel(onProfileChange:()->Unit,speech:LocalSpeechLab,stopEpoch:Int,activity:androidx.activity.ComponentActivity,selectedProfileId: String?, onSelectedProfile: (String?) -> Unit, globalPreferences:LocalPreferences?=null,authority:ProtectedSessionAuthority,adventureStoryId:String? = null,onOpenAdventureScenes:((String)->Unit)? = null,onProfilePreferences:(String,ProfilePracticePreferences,SecurityContext)->Unit={_,_,_->},destination:SchoolDestination?=null,onDestinationReached:()->Unit={},motionAllowed:Boolean=false,onOpenSpellMedia:((String)->Unit)?=null,bookOnly:Boolean=false,screenDestination:SchoolDestination?=null,featureId:String?=null,onResumeJourney:(()->Unit)?=null,bookScroll:androidx.compose.foundation.ScrollState?=null,trainMovement:String?=null,onTrainMovement:(LabGesture)->Unit={}){
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    val dao=db.dao()
    val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var active by remember{mutableStateOf<ProfileRow?>(null)}
    // null: closed; "new": another wizard; otherwise the profile being changed.
    var editing by rememberSaveable{mutableStateOf<String?>(null)}
    var draftHouse by remember{mutableStateOf<String?>(null)}
    var busy by remember{mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    val statusNotice=remember{NoticeState("Carregando perfis locais") };var status by statusNotice
    var attempts by remember{mutableIntStateOf(0)}
    var successes by remember{mutableIntStateOf(0)}
    var query by rememberSaveable{mutableStateOf("")}
    var selectedArtworkId by rememberSaveable { mutableStateOf<String?>(null) }
    var catalogueReturnScroll by rememberSaveable { mutableIntStateOf(0) }
    var restoreCatalogueScroll by rememberSaveable { mutableStateOf(false) }
    var difficulty by rememberSaveable{mutableStateOf<Difficulty?>(null)}
    var favorites by remember{mutableStateOf<Set<String>>(emptySet())}
    var favoritesOnly by rememberSaveable{mutableStateOf(false)}
    val catalogueGridState=rememberLazyGridState()
    var guideSpell by remember(active?.id){mutableStateOf<String?>(null)}
    val practiceStore=remember(context,db){ProfilePracticeRepository(db,ProfilePracticeStore(context))}
    var profilePreferences by remember(active?.id){mutableStateOf<ProfilePracticePreferences?>(null)}
    val practiceStatusNotice=remember(active?.id){NoticeState("Carregando preferências do perfil.") };var practiceStatus by practiceStatusNotice
    var savingPractice by remember(active?.id){mutableStateOf(false)}
    val preferenceProfile=active?.id
    val patronusStore=remember(context){ExperienceMediaPreferences(context)}
    var patronus by remember(active?.id){mutableStateOf<OpenCasterMediaPreferences.Value?>(null)}
    var savingPatronus by remember(active?.id){mutableStateOf(false)}
    LaunchedEffect(preferenceProfile){patronus=preferenceProfile?.let{id->withContext(Dispatchers.IO){patronusStore.read(id)}}}
    fun choosePatronus(animal:PatronusAnimal){
        val profile=active?.id?:return
        if(savingPatronus||patronus==null||patronus?.animal==animal)return
        savingPatronus=true;onProfileChange();val security=authority.securityContext()
        fun allowed()=security.profileId==profile&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY
        scope.launch{
            try{
                // Read again: the video settings of the same profile may have changed on another screen.
                val next=withContext(Dispatchers.IO){patronusStore.read(profile).copy(animal=animal).takeIf{patronusStore.save(profile,it,::allowed)}}
                if(active?.id==profile)if(next!=null){patronus=next;status="Seu Patrono agora é: "+animal.title}else status="O Patrono não foi salvo. Tente de novo."
            }catch(e:CancellationException){throw e}catch(_:Exception){status="O Patrono não foi salvo. Tente de novo."}
            finally{savingPatronus=false}
        }
    }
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

    CompositionLocalProvider(LocalPatronus provides patronus?.animal) {
    MagicRoomSurface(
        arrivalRequested = ready && active == null &&
            (destination == SchoolDestination.TRAINING || destination == SchoolDestination.ADVENTURES),
        // The book has its own page; here only its notices remain, without an empty frame.
        frame = !showBook,
    ) {
    if (!showBook) {
    if ((showProfile && display("my_profile")) || (ready && active == null)) {
    // On its own page the scene above already carries this title.
    if(!showProfile)AccessibleSectionTitle("Meu perfil",large=true)
    val creating=ready&&(editing=="new"||profiles.isEmpty())
    val changing=active?.takeIf{editing==it.id}
    ProfilePortrait(if(creating)null else active?.nickname,(if(creating||changing!=null)draftHouse else null)?:active?.takeIf{!creating}?.house.orEmpty())
    if(!creating&&changing==null){
        ProfileGallery(profiles,active?.id,ready&&!busy){p->
            busy=true;onProfileChange();clearActive();onSelectedProfile(p.id);val security=authority.securityContext()
            scope.launch{try{refresh(p.id,security);status=""}catch(e:CancellationException){throw e}catch(_:Exception){active=null;status="Falha ao carregar perfil"}finally{busy=false}}
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            active?.let{current->Button(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=ready&&!busy,onClick={draftHouse=null;editing=current.id}){Text("Mudar meu perfil",textAlign=TextAlign.Center)}}
            OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=ready&&!busy,onClick={draftHouse=null;editing="new"}){Text("Novo perfil",textAlign=TextAlign.Center)}
        }
        active?.let { current -> PlayerJourneySummary(db,current.id,attempts,successes,favorites.size,onResumeJourney)
            if(showProfile)PatronusPicker(patronus?.animal,ready&&!busy&&!savingPatronus&&patronus!=null,::choosePatronus)
        }
    }
    if(creating||changing!=null)key(changing?.id?:"new"){ProfileEditor(changing,ready&&!busy,
        onHouse={chosen->draftHouse=chosen;speech.playHouseSelection(authority.securityContext())},
        onCancel=if(profiles.isEmpty())null else {{editing=null;draftHouse=null}}){name,left,house->
        busy=true;onProfileChange()
        val hand=if(left)"LEFT" else "RIGHT"
        if(changing==null){
            clearActive()
            val row=ProfileRow(UUID.randomUUID().toString(),name,hand,house)
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.createAuthorized(db,row,authority,security));check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY);onSelectedProfile(row.id);refresh(row.id);editing=null;draftHouse=null;status=if(active?.id==row.id)"Perfil criado e ativo: "+row.nickname else "Perfil criado; ativação não confirmada."}catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível criar o perfil"}finally{busy=false}}
        }else{
            val edited=changing.copy(nickname=name,handedness=hand,house=house)
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.updateAuthorized(db,edited,authority,security));refresh(edited.id,security);editing=null;draftHouse=null;status="Perfil atualizado"}catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao atualizar perfil"}finally{busy=false}}
        }
    }}
    }
    }
    active?.let{p->ProfileScopedContent(p.id){
        if (showTraining && display("performance")) {
        MagicRoomSurface { MovementStarMap(db,p,attempts,onTrainMovement) }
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
        if (display("gesture") && effectivePreferences != null) GestureTrainingPanel(p,stopEpoch,onProfileChange,minConfidence,authority,speech){
            MovementTrainingPanel(db,p,attempts,ready&&!busy,minConfidence,authority,trainMovement,onProfileChange){security->refresh(p.id,security)}
        }
        }
        }
        if (showAdventures && display("school")) {
        SchoolPanel(db,p,ready&&!busy,onProfileChange,speech)
        }
        if (showProfile && display("companion")) {
        CompanionPanel(db,p,speech,onProfileChange)
        }
        if (showProfile && display("personal_spells")) {
        key(p.id){PersonalSpellPanel(db,p,stopEpoch,onProfileChange,speech,authority)}
        }
        if (showAdventures && display("minigames")) {
        key(p.id){MiniGamesPanel(db,p,speech,stopEpoch,onProfileChange,minConfidence,effectivePreferences!=null,authority)}
        }
        if (showAdventures && display("missions")) {
        MagicRoomSurface(
            arrivalRequested = destination == SchoolDestination.ADVENTURES,
            onArrived = onDestinationReached,
        ) {
            AdditionalAdventurePanel(db,p,speech,onProfileChange,stopEpoch,minConfidence,effectivePreferences!=null,authority,adventureStoryId,onOpenAdventureScenes)
        }
        }
        if (showTraining && display("training_duel")) {
        VirtualDuelPanel(db,p,profiles,ready&&!busy,onProfileChange,stopEpoch,activity,authority,motionAllowed,minConfidence)
        }
        // PersonalThresholdPanel is not offered: it could only make recognition stricter. Stored models are kept.
    }}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status=="Carregando perfis locais"||status=="Escolha ou crie um perfil.")
    if(!ready&&!busy&&status!="Carregando perfis locais")MagicGuidance(status)
    if(showAdventures)HorizontalDivider()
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
        val viewport=(androidx.compose.ui.platform.LocalWindowInfo.current.containerDpSize.height*.58f).coerceIn(240.dp,620.dp)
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
}

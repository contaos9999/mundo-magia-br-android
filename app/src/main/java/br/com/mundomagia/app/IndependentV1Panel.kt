package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import java.util.UUID

/** Local V1 preview; never invokes a physical effect or microphone. */
@Composable fun IndependentV1Panel(onProfileChange:()->Unit,speech:LocalSpeechLab,stopEpoch:Int,activity:androidx.activity.ComponentActivity,pinVault:ParentPinVault, selectedProfileId: String?, onSelectedProfile: (String?) -> Unit, globalPreferences:LocalPreferences?=null,authority:ProtectedSessionAuthority,adventureStoryId:String? = null,onOpenAdventureScenes:((String)->Unit)? = null,onProfilePreferences:(String,ProfilePracticePreferences,SecurityContext)->Unit={_,_,_->},destination:SchoolDestination?=null,onDestinationReached:()->Unit={},motionAllowed:Boolean=false,onOpenSpellMedia:((String)->Unit)?=null){
    val context=LocalContext.current
    val db=remember(context){LocalDatabase.get(context)}
    val dao=db.dao()
    val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var active by remember{mutableStateOf<ProfileRow?>(null)}
    var nickname by remember{mutableStateOf("")}
    var left by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Carregando perfis locais")}
    var attempts by remember{mutableStateOf(0)}
    var successes by remember{mutableStateOf(0)}
    var query by remember{mutableStateOf("")}
    var selectedArtworkId by remember { mutableStateOf<String?>(null) }
    var difficulty by remember{mutableStateOf<Difficulty?>(null)}
    var favorites by remember{mutableStateOf<Set<String>>(emptySet())}
    var favoritesOnly by remember{mutableStateOf(false)}
    var guideSpell by remember(active?.id){mutableStateOf<String?>(null)}
    var target by remember(active?.id){mutableStateOf(LabGesture.UP)}
    var threshold by remember(active?.id){mutableStateOf(AdaptiveThreshold.baseline)}
    val practiceStore=remember(context,db){ProfilePracticeRepository(db,ProfilePracticeStore(context))}
    var profilePreferences by remember(active?.id){mutableStateOf<ProfilePracticePreferences?>(null)}
    var practiceStatus by remember(active?.id){mutableStateOf("Carregando preferências do perfil.")}
    var savingPractice by remember(active?.id){mutableStateOf(false)}
    val preferenceProfile=active?.id
    LaunchedEffect(preferenceProfile){
        profilePreferences=null
        if(preferenceProfile!=null)try{val security=authority.securityContext()
            val value=practiceStore.read(preferenceProfile){security.profileId==preferenceProfile&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY}
            profilePreferences=value;onProfilePreferences(preferenceProfile,value,security);practiceStatus="Preferências do perfil carregadas."}
        catch(e:CancellationException){throw e}catch(_:Exception){practiceStatus="Preferências incompatíveis; treino configurável indisponível."}
    }
    val effectivePreferences=profilePreferences.takeIf{globalPreferences!=null&&!savingPractice}
    val minConfidence=effectivePreferences?.threshold(checkNotNull(globalPreferences),threshold)?:1.0
    suspend fun refresh(profileId:String?,security:SecurityContext=authority.securityContext()){
        val next=checkNotNull(ProfileSnapshots.loadAuthorized(db,profileId,authority,security))
        check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)
        profiles=next.profiles;attempts=next.attempts;successes=next.successes;favorites=next.favorites
        active=next.active
        if(next.active?.id!=profileId)onSelectedProfile(null)
    }
    fun clearActive(){active=null;attempts=0;successes=0;favorites=emptySet();favoritesOnly=false;guideSpell=null}
    LaunchedEffect(dao) {
        try {
            onSelectedProfile(selectedProfileId)
            refresh(selectedProfileId)
            active?.let {
                nickname = it.nickname
                left = it.handedness == "LEFT"
            }
            ready = true
            status = active?.let { "Perfil ativo: " + it.nickname } ?: "Escolha ou crie um perfil."
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            status = "Banco indisponível; dados preservados."
        }
    }
    MagicRoomSurface(
        arrivalRequested = ready && active == null &&
            (destination == SchoolDestination.TRAINING || destination == SchoolDestination.ADVENTURES),
    ) {
    AccessibleSectionTitle("Prévia V1.0 — Magia Essencial",large=true)
    Text("Perfis locais e treino simulado. Nenhum comando físico.")
    OutlinedTextField(value=nickname,onValueChange={nickname=it.take(30)},label={Text("Apelido do perfil")},singleLine=true,enabled=ready&&!busy)
    AccessibleCheckbox("Canhoto",left,ready&&!busy,{left=it})
    Button(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy&&ProfileRules.normalizeNickname(nickname)!=null,onClick={
        val name=ProfileRules.normalizeNickname(nickname)?:return@Button;busy=true;onProfileChange();clearActive()
        val row=ProfileRow(UUID.randomUUID().toString(),name,if(left)"LEFT" else "RIGHT")
        val security=authority.securityContext()
        scope.launch{try{check(ProfileSnapshots.createAuthorized(db,row,authority,security));check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY);onSelectedProfile(row.id);refresh(row.id);nickname="";status="Perfil criado"}catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível criar o perfil"}finally{busy=false}}
    }){Text("Criar perfil")}
    for(p in profiles)OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy,onClick={
        busy=true;onProfileChange();clearActive();onSelectedProfile(p.id);val security=authority.securityContext();scope.launch{try{refresh(p.id,security);nickname=p.nickname;left=p.handedness=="LEFT";status="Perfil ativo: "+p.nickname}catch(e:CancellationException){throw e}catch(_:Exception){active=null;status="Falha ao carregar perfil"}finally{busy=false}}
    }){Text(if(active?.id==p.id)"Ativo: "+p.nickname else "Selecionar "+p.nickname)}
    }
    active?.let{p->ProfileScopedContent(p.id){
        Button(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy&&ProfileRules.normalizeNickname(nickname)!=null,onClick={
            val name=ProfileRules.normalizeNickname(nickname)?:return@Button;busy=true;onProfileChange()
            val edited=p.copy(nickname=name,handedness=if(left)"LEFT" else "RIGHT")
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.updateAuthorized(db,edited,authority,security));refresh(edited.id,security);status="Perfil atualizado"}catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao atualizar perfil"}finally{busy=false}}
        }){Text("Salvar alterações do perfil")}
        Text("Treino simulado: "+successes+" acertos / "+attempts+" tentativas")
        for(g in LabGesture.entries)OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=ready&&!busy,onClick={
            busy=true
            val now=SystemClock.elapsedRealtime();val cal=MotionCalibrator.calibrate(p.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
            val candidate=TrajectoryRecognizer.recognize(TrajectoryRecognizer.fixture(g,p.id,now),cal,now,0.85)
            val accepted=candidate.matches(g,0.85)
            val security=authority.securityContext()
            scope.launch{try{check(ProfileSnapshots.recordAuthorized(db,PracticeRow(UUID.randomUUID().toString(),p.id,g.id,accepted,true,System.currentTimeMillis()),authority,security));refresh(p.id,security);status=if(accepted)"Trajetória simulada reconhecida" else "Trajetória simulada rejeitada"}catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível registrar tentativa"}finally{busy=false}}
        }){Text("Amostra simulada: "+when(g){LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"})}
        MagicRoomSurface(
            arrivalRequested = destination == SchoolDestination.TRAINING,
            onArrived = onDestinationReached,
        ) {
        MagicSceneHeader("Sala de treino")
        AccessibleSectionTitle("Sala de treino")
        Text("Pratique seus movimentos e aperfeiçoe seus feitiços.")
        ProfilePracticeSettingsPanel(profilePreferences,savingPractice,{next->
            if(!savingPractice){savingPractice=true;onProfileChange();val selected=p.id;val security=authority.securityContext()
                scope.launch{try{practiceStore.save(selected,next){security.profileId==selected&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY};if(active?.id==selected){profilePreferences=next;onProfilePreferences(selected,next,security);practiceStatus="Preferências salvas."}}
                catch(e:CancellationException){throw e}catch(_:Exception){if(active?.id==selected)practiceStatus="Falha ao salvar; configuração anterior mantida."}
                finally{if(active?.id==selected)savingPractice=false}}
            }
        },practiceStatus)
        if (effectivePreferences != null) GestureTrainingPanel(p,stopEpoch,onProfileChange,minConfidence,authority,speech)
        }
        HorizontalDivider()
        SchoolPanel(db,p,ready&&!busy,onProfileChange,speech)
        HorizontalDivider()
        AdaptiveAdventurePanel(db,p,attempts,onProfileChange,speech)
        HorizontalDivider()
        CompanionPanel(db,p,speech,onProfileChange)
        HorizontalDivider()
        key(p.id){PersonalSpellPanel(db,p,pinVault,stopEpoch,onProfileChange,speech,authority)}
        HorizontalDivider()
        key(p.id){MiniGamesPanel(db,p,speech,stopEpoch,onProfileChange,minConfidence,effectivePreferences!=null,authority)}
        HorizontalDivider()
        MagicRoomSurface(
            arrivalRequested = destination == SchoolDestination.ADVENTURES,
            onArrived = onDestinationReached,
        ) {
            AdditionalAdventurePanel(db,p,speech,onProfileChange,stopEpoch,minConfidence,effectivePreferences!=null,authority,adventureStoryId,onOpenAdventureScenes)
        }
        HorizontalDivider()
        VirtualDuelPanel(db,p,profiles,ready&&!busy,onProfileChange,stopEpoch,activity,pinVault,authority,motionAllowed)
        HorizontalDivider()
        PersonalThresholdPanel(p,onProfileChange,onChange={threshold=it})
        HorizontalDivider()
        AccessibleSectionTitle("Treino por toque — trajetória sintética",large=false)
        for(g in LabGesture.entries)FilterChip(modifier=Modifier.heightIn(min=48.dp),selected=target==g,onClick={target=g},enabled=!busy,label={Text(g.ptName())})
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
                    refresh(p.id,security);status=feedback.text
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Não foi possível salvar o treino"}finally{busy=false}}
            }
        })
    }}
    Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    HorizontalDivider()
    LocalBackupPanel(db,onRestored={clearActive();onSelectedProfile(null);val security=authority.securityContext();scope.launch{try{refresh(null,security);status="Perfis importados; selecione um perfil"}catch(e:CancellationException){throw e}catch(_:Exception){status="Reabra o aplicativo para atualizar os perfis"}}},onStart=onProfileChange,authority=authority)
    HorizontalDivider()
    MagicRoomSurface(
        arrivalRequested = destination == SchoolDestination.BOOK,
        onArrived = onDestinationReached,
    ) {
    AccessibleCatalogueContent(AccessibleUI()){targetSize->
    AccessibleSectionTitle("Livro de feitiços — catálogo inicial",large=true)
    Text("${SpellBook.entries.size} verbetes com guias de treino virtual. Gravações individuais aprovadas pelo titular; reprodução Android e compatibilidade física ainda não homologadas.")
    OutlinedTextField(value=query,onValueChange={query=it.take(80)},label={Text("Pesquisar feitiço")},singleLine=true,modifier=Modifier.fillMaxWidth().testTag("catalogueSearch"))
    FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==null,onClick={difficulty=null},label={Text("Todos")})
    FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==Difficulty.BASIC,onClick={difficulty=Difficulty.BASIC},label={Text("Básico")})
    FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=difficulty==Difficulty.INTERMEDIATE,onClick={difficulty=Difficulty.INTERMEDIATE},label={Text("Intermediário")})
    FilterChip(modifier=Modifier.heightIn(min=targetSize),selected=favoritesOnly,onClick={favoritesOnly=!favoritesOnly},enabled=active!=null,label={Text("Favoritos do perfil")})
    PersonalCataloguePanel(db,active,query,difficulty==null&&!favoritesOnly)
    val visibleSpells=SpellBook.search(query,difficulty).filter{!favoritesOnly||it.id in favorites}
    if(visibleSpells.isEmpty())Text("Nenhum feitiço encontrado com estes filtros.",modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
    val selectedArtwork = visibleSpells.firstOrNull { it.id == selectedArtworkId }
    if (selectedArtwork == null) {
        visibleSpells.chunked(2).forEach { pair ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { spell ->
                    key(spell.id) {
                        RestorationSpellArtwork(spell.name, Modifier.weight(1f)) {
                            onProfileChange()
                            guideSpell = null
                            selectedArtworkId = spell.id
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    } else {
        val spell = selectedArtwork
        OutlinedButton(onClick = {
            onProfileChange()
            guideSpell = null
            selectedArtworkId = null
        }, modifier = Modifier.heightIn(min = targetSize)) { Text("Voltar ao livro de feitiços") }
        key(spell.id) {
        MagicRoomSurface {
        RestorationSpellArtwork(spell.name, Modifier.fillMaxWidth(.65f))
        AccessibleSectionTitle(spell.name,large=false)
        Text(spell.meaning)
        OutlinedButton(modifier=Modifier.heightIn(min=targetSize),enabled=speech.spellAudioEnabled,onClick={onProfileChange();speech.speakSpellReference(spell)}){Text("Ouvir pronúncia individual de "+spell.name)}
        OutlinedButton(modifier=Modifier.heightIn(min=targetSize).testTag("catalogueExplanation-"+spell.id),enabled=speech.ttsReady,onClick={onProfileChange();speech.speak(spell)}){Text("Ouvir explicação de "+spell.name)}
        if(onOpenSpellMedia!=null)OutlinedButton(modifier=Modifier.heightIn(min=targetSize),onClick={onOpenSpellMedia(spell.id)}){Text("Ver mídias opcionais de "+spell.name)}
        val profile=active
        if(profile!=null){
            OutlinedButton(modifier=Modifier.heightIn(min=targetSize),onClick={onProfileChange();guideSpell=if(guideSpell==spell.id)null else spell.id}){Text(if(guideSpell==spell.id)"Fechar guia virtual" else "Praticar "+spell.name)}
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
        }
        }
    }
    }
    }
}

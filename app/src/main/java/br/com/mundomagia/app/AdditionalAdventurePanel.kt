package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

@Composable fun AdditionalAdventurePanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab,onStart:()->Unit,stopEpoch:Int,minimum:Double,gestureEnabled:Boolean,authority:ProtectedSessionAuthority,initialStoryId:String? = null,onOpenScenes:((String)->Unit)? = null){
    val context=LocalContext.current;val scope=rememberCoroutineScope();val dao=db.dao()
    val journey=remember(profile.id){context.getSharedPreferences("journey_"+profile.id,android.content.Context.MODE_PRIVATE)}
    var story by remember(profile.id,initialStoryId) {
        val previous=runCatching{journey.getString("last_story",null)?:PortableExperienceStore(context).read("journey/"+profile.id)}.getOrNull()
        mutableStateOf(AdventureBook.stories.firstOrNull { it.id == initialStoryId }
            ?:AdventureBook.stories.firstOrNull { it.id == previous } ?: AdventureBook.stories.first())
    }
    var run by remember(profile.id){mutableStateOf<AdventureRun?>(null)}
    var persisted by remember(profile.id){mutableStateOf<AdventureSave?>(null)}
    var current by remember(profile.id){mutableStateOf<AdventureNode?>(null)}
    var paused by remember(profile.id){mutableStateOf(false)}
    var busy by remember(profile.id){mutableStateOf(true)}
    val statusNotice=remember(profile.id){NoticeState("Carregando missão.") };var status by statusNotice
    LaunchedEffect(profile.id,story.id){
        busy=true;run=null;current=null;persisted=null
        try{val security=authority.securityContext()
            check(LocalUpgrade.migrateProfileAuthorized(context,db,ProfilePracticeStore(context),profile.id,authority,security))
            val row=dao.adventure(profile.id,story.id)
            persisted=row?.let(AdventureProgress::checked);val loaded=AdventureRun(story,persisted);check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY);run=loaded;current=loaded.node;paused=loaded.paused;journey.edit().putString("last_story",story.id).apply();status="Missão carregada."
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Progresso incompatível; dados mantidos."}finally{busy=false}
    }
    fun change(security: SecurityContext = authority.securityContext(), update:(AdventureRun)->String){
        val r=run?:return;if(busy)return
        if(security.profileId!=profile.id||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){status="Contexto de missão indisponível.";return}
        val copy=AdventureRun(story,r.save());val feedback=update(copy);val s=copy.save();busy=true
        val prior=persisted
        scope.launch{try{check(AdventureProgress.persistAuthorized(db,profile.id,prior,s,authority,security))
            check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)
            persisted=s;run=copy;current=copy.node;paused=copy.paused;status=feedback}
            catch(e:CancellationException){throw e}catch(_:Exception){status="Falha ao salvar; progresso anterior mantido."}finally{busy=false}}
    }
    AccessibleSectionTitle("Aventuras narradas adicionais")
    MagicGuidance("Escolha uma história e entre na aventura.",details="Quatro histórias originais, retomada por perfil e backup cifrado; sem atuação física.")
    MMBROptionGrid((AdventureBook.stories).toList()) { s ->
        FilterChip(selected=story.id==s.id,enabled=!busy,onClick={onStart();story=s},label={Text(s.title)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    val n=current
    if(n!=null){
        MMBRSectionCard("História atual") { Text(n.text) }
        OutlinedButton(enabled=!busy&&speech.ttsReady,onClick={speech.speakText(n.text)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir narração local")}
        MMBROptionGrid((n.choices.withIndex()).toList()) { (i,c) ->
            Button(enabled=!busy&&!paused,onClick={onStart();change{it.choose(i)}}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text(c.label)}
        }
        val spells=AdventureSpellChoices.options(n)
        VirtualSpellInputPanel(profile.id,story.id+":"+n.id,spells.keys,gestureEnabled&&!busy&&!paused&&!n.complete,stopEpoch,onStart,minimum,authority,speech){id, security->spells[id]?.let{i->change(security){it.choose(i)}}}
        OutlinedButton(enabled=!busy,onClick={onStart();change{it.pause(!paused);if(it.paused)"Pausada." else "Retomada."}}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(if(paused)"Retomar" else "Pausar")}
        if (n.complete) {
            MagicGuidance("Missão cumprida! Muito bem!")
            if (onOpenScenes != null) {
                OutlinedButton(enabled = !busy, onClick = {
                    val security = authority.securityContext()
                    if (security.profileId == profile.id &&
                        authority.decisionForLocalContext(security) == PolicyDecision.LOCAL_ONLY) {
                        onOpenScenes(story.id)
                    }
                }, shape = MMBRControlShape, colors = MMBRSecondaryColors()) { Text("Consultar cena residencial opcional") }
            }
        }
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status=="Missão carregada.")
}

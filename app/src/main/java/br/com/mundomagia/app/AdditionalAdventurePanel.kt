package br.com.mundomagia.app

import androidx.core.content.edit
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

@Composable fun AdditionalAdventurePanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab,onStart:()->Unit,stopEpoch:Int,minimum:Double,gestureEnabled:Boolean,authority:ProtectedSessionAuthority,initialStoryId:String? = null,onOpenScenes:((String)->Unit)? = null){
    val context=LocalContext.current;val dao=db.dao()
    val journey=remember(profile.id){context.getSharedPreferences("journey_"+profile.id,android.content.Context.MODE_PRIVATE)}
    val last=remember(profile.id){runCatching{journey.getString("last_story",null)?:PortableExperienceStore(context).read("journey/"+profile.id)}.getOrNull()}
    var chosen by rememberSaveable(profile.id,initialStoryId){mutableStateOf(initialStoryId)}
    var saves by remember(profile.id){mutableStateOf<Map<String,AdventureSave>?>(null)}
    var problem by remember(profile.id){mutableStateOf<String?>(null)}
    val reached by remember(db,profile.id){dao.observeDeeds(profile.id)}.collectAsState(emptyList())
    LaunchedEffect(profile.id,chosen){chosen?.let{journey.edit{putString("last_story",it)}}}
    // Read once for each profile: from then on every save comes back through onSaved. Reading again at each story
    // let a quick tap end the session of a reading still in progress, and the error took the place of the story.
    // A stop in the middle of the first reading only starts it again.
    LaunchedEffect(profile.id,stopEpoch){
        if(saves!=null)return@LaunchedEffect
        problem=null
        try{val security=authority.securityContext()
            check(LocalUpgrade.migrateProfileAuthorized(context,db,ProfilePracticeStore(context),profile.id,authority,security))
            val loaded=AdventureBook.stories.mapNotNull{s->dao.adventure(profile.id,s.id)?.let(AdventureProgress::checked)?.let{s.id to it}}.toMap()
            check(authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)
            saves=loaded
        }catch(e:CancellationException){throw e}catch(_:Exception){problem="Não consegui abrir as histórias. Seu progresso está guardado."}
    }
    val trouble=problem
    if(trouble!=null){MagicGuidance(trouble);return}
    val ready=saves
    if(ready==null){MagicGuidance("Abrindo as histórias.");return}
    AccessibleSectionTitle("Escolha uma história",large=false)
    AdventureBook.stories.firstOrNull{it.id==last&&ready[it.id]?.let{s->it.node(s.node)?.complete==false}==true}?.let{s->
        Button(onClick={onStart();chosen=s.id},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Continuar: "+s.title,textAlign=TextAlign.Center)}
    }
    PictureGrid(AdventureBook.stories){s->
        val at=ready[s.id];val endings=reached.endings(s,at)
        val note=when{endings.size==2->"Os 2 finais descobertos";endings.size==1->"1 de 2 finais";at!=null&&at.node!=s.start->"No meio da história";else->"Nova"}
        PictureCard(s.title,{onStart();chosen=s.id},note=note,highlighted=endings.isNotEmpty(),action="Abrir a história"){
            StoryPoster(s.id,endings.isNotEmpty(),Modifier.fillMaxWidth().aspectRatio(.82f))
        }
    }
    val story=AdventureBook.stories.firstOrNull{it.id==chosen}?:return
    fun leave(){onStart();chosen=null}
    key(story.id){StoryTheater(::leave){
        StoryRun(db,profile,story,ready[story.id],reached.endings(story,ready[story.id]),speech,onStart,stopEpoch,minimum,gestureEnabled,authority,onOpenScenes,::leave){saves=saves.orEmpty()+(story.id to it)}
    }}
}

private const val STORY_FILM_MS=8_000L

/** The endings already seen: the ones recorded and the one where the saved progress stopped. */
private fun List<HouseDeedRow>.endings(story:AdventureStory,save:AdventureSave?):Set<String>{
    val seen=filter{it.deed.startsWith("story:"+story.id+":")}.map{it.deed.substringAfterLast(':')}.toSet()
    return if(save!=null&&story.node(save.node)?.complete==true)seen+save.node else seen
}

@Composable private fun StoryRun(db:LocalDatabase,profile:ProfileRow,story:AdventureStory,saved:AdventureSave?,endings:Set<String>,speech:LocalSpeechLab,onStart:()->Unit,stopEpoch:Int,minimum:Double,
    gestureEnabled:Boolean,authority:ProtectedSessionAuthority,onOpenScenes:((String)->Unit)?,onLeave:()->Unit,onSaved:(AdventureSave)->Unit){
    val scope=rememberCoroutineScope()
    var persisted by remember{mutableStateOf(saved)}
    var run by remember{mutableStateOf(AdventureRun(story,saved))}
    // Living a finished story again never touches the saved ending.
    var again by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var hint by remember{mutableStateOf<String?>(null)}
    var casting by remember{mutableStateOf(false)}
    var won by remember{mutableStateOf<Int?>(null)}
    val known by rememberUpdatedState(endings)
    val motion=LocalMagicMotion.current
    val stop=LocalMagicEmergency.current
    val magic=remember{Animatable(1f)}
    // The film of the spell is over the story: the magic of the scene waits for it to end.
    LaunchedEffect(casting){if(casting){magic.snapTo(0f);withTimeoutOrNull(STORY_FILM_MS){snapshotFlow{speech.optionalVisualCue}.first{it==null}};magic.animateTo(1f,tween(if(run.node.lit)2_600 else 1_500));casting=false}}
    fun change(security:SecurityContext=authority.securityContext(),spell:Boolean=false,update:(AdventureRun)->String?){
        if(busy)return
        if(security.profileId!=profile.id||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){hint="A história parou. Tente de novo.";return}
        val before=run.node
        val copy=AdventureRun(story,run.save());val feedback=update(copy);val next=copy.save()
        val fresh=copy.node.complete&&copy.node.id !in known
        var gained=0
        fun show(){run=copy;hint=feedback.takeIf{copy.node.id==before.id};if(copy.node.complete)won=gained;if(spell&&motion&&copy.node.id!=before.id)casting=true}
        busy=true;val prior=persisted
        scope.launch{try{
            val open=copy.node.complete&&!HouseJourney.look(db,profile.id).settled
            if(again){if(copy.node.complete)HouseJourney.ending(db,profile.id,story.id,copy.node.id)}
            else{check(AdventureProgress.persistAuthorized(db,profile.id,prior,next,authority,security))
                // Saved means shown: the session was already checked inside the transaction.
                persisted=next;onSaved(next)}
            // What this ending gave: the ending itself and, when it was the story of the day, the mission.
            gained=(if(fresh)HouseDeed.ENDING.points else 0)+(if(open&&HouseJourney.look(db,profile.id).settled)HouseDeed.MISSION.points else 0)
            show()}
            catch(e:CancellationException){throw e}catch(_:Exception){hint="Não consegui guardar. Tente de novo."}finally{busy=false}}
    }
    val n=run.node
    val top:@Composable ()->Unit={
        Row(Modifier.fillMaxWidth(),Arrangement.SpaceBetween,Alignment.CenterVertically){
            OutlinedButton(onClick=onLeave,modifier=Modifier.heightIn(min=48.dp)){Text("Ver todas as histórias")}
            if(stop!=null)AccessibleEmergencyStop{stop();onLeave()}
        }
        if(!casting)CastleTitle(story.title)
    }
    if(casting){
        MagicFilmHold()
        StoryStageScene(story,n,magic.value,motion,top,null)
        return
    }
    if(!run.paused)StoryVoice(n.id+again,n.text)
    StoryStageScene(story,n,null,motion,top){
        if(run.paused){
            Text("A história está esperando por você.",Modifier.fillMaxWidth(),style=MaterialTheme.typography.titleMedium,textAlign=TextAlign.Center)
            Button(enabled=!busy,onClick={onStart();change{it.pause(false);null}},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Continuar a história")}
            return@StoryStageScene
        }
        StoryText(n.text)
        GestureHint(hint)
        if(n.complete){
            StoryCelebration()
            GestureHint("Missão cumprida! Muito bem!")
            val house=houseOptions.firstOrNull{it.id==profile.house}?.label
            won?.takeIf{it>0}?.let{GestureHint("Mais $it pontos"+(if(house!=null)" para a casa $house!" else " para você!"))}
            val missing=(setOf("end","end_alt")-known-n.id).isNotEmpty()
            Text(if(missing)"Você descobriu 1 de 2 finais. O que acontece se você escolher outro caminho?" else "Você descobriu os 2 finais desta história!",
                Modifier.fillMaxWidth(),textAlign=TextAlign.Center,style=MaterialTheme.typography.bodyLarge)
            StoryWay("Viver esta história de novo",!busy){onStart();again=true;hint=null;won=null;run=AdventureRun(story)}
            if(onOpenScenes!=null&&!again)OutlinedButton(enabled=!busy,onClick={
                val security=authority.securityContext()
                if(security.profileId==profile.id&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)onOpenScenes(story.id)
            },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Consultar cena residencial opcional")}
            return@StoryStageScene
        }
        val order=story.shown(n)
        val spells=AdventureSpellChoices.options(n)
        if(spells.isEmpty()){
            order.forEach{i->StoryWay(n.choices[i].label,!busy){onStart();change{it.choose(i)}}}
            WandChoice(order.map{n.choices[it].label},!busy){at->onStart();change{it.choose(order[at])}}
        }else SpellSolver(profile.id,story.id+":"+n.id+":"+again,spells.keys.sortedBy{order.indexOf(spells.getValue(it))},gestureEnabled&&!busy,stopEpoch,onStart,minimum,authority,speech){id,security->
            spells[id]?.let{i->change(security,spell=true){it.choose(i)}}}
        if(!again)TextButton(enabled=!busy,onClick={onStart();change{it.pause(true);null}},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Pausar")}
    }
}

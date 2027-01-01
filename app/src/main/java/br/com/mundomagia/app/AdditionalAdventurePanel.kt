package br.com.mundomagia.app

import androidx.core.content.edit
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

private val storyCovers=mapOf("garden-bridge" to AdventurePicture.BRIDGE,"library" to AdventurePicture.SHELF,"observatory" to AdventurePicture.DOME,"river" to AdventurePicture.BOAT)

/** The picture of each moment and whether something in it still waits for the spell. */
internal fun storyPicture(story:String,node:String):Pair<AdventurePicture,Float> = when("$story:$node"){
    "garden-bridge:start"->AdventurePicture.SIGN to 1f
    "garden-bridge:bridge","river:bridge"->AdventurePicture.BRIDGE to 0f
    "garden-bridge:garden"->AdventurePicture.GARDEN to 0f
    "garden-bridge:finish","river:shield"->AdventurePicture.RAIN to 0f
    "library:start"->AdventurePicture.SHELF to 1f
    "library:shelf"->AdventurePicture.BOOKS to 1f
    "library:map"->AdventurePicture.GLASS to 1f
    "library:door"->AdventurePicture.DOOR to 0f
    "library:end"->AdventurePicture.DOOR to 1f
    "library:end_alt"->AdventurePicture.MAP to 1f
    "observatory:start"->AdventurePicture.DOME to 1f
    "observatory:stairs"->AdventurePicture.STAIRS to 0f
    "observatory:garden"->AdventurePicture.CLOUD to 1f
    "observatory:star"->AdventurePicture.STAR to 0f
    "observatory:end"->AdventurePicture.STAR to 1f
    "observatory:end_alt"->AdventurePicture.PAIR to 1f
    "river:start","river:boat"->AdventurePicture.BOAT to 1f
    "garden-bridge:end","river:end"->AdventurePicture.GARDEN to 1f
    else->AdventurePicture.OWL to 1f
}

private fun pathPicture(label:String)=when{
    "ponte" in label.lowercase()->AdventurePicture.BRIDGE
    "jardim" in label.lowercase()->AdventurePicture.GARDEN
    "estante" in label.lowercase()->AdventurePicture.SHELF
    "mapa" in label.lowercase()->AdventurePicture.MAP
    "escada" in label.lowercase()->AdventurePicture.STAIRS
    "balsa" in label.lowercase()->AdventurePicture.BOAT
    else->AdventurePicture.OWL
}

private val missionSteps=listOf(
    MagicStep("Escolha uma história."){phase->
        listOf(AdventurePicture.BRIDGE,AdventurePicture.DOME,AdventurePicture.BOAT).forEachIndexed{i,p->adventurePicture(p,Offset(size.width*(i+1)/4f,size.height/2f),size.height*.55f,phase)}},
    MagicStep("Veja o que aconteceu."){phase->adventurePicture(AdventurePicture.BRIDGE,center,size.height*.9f,phase,whole=0f)},
    MagicStep("Desenhe a magia e ajude a Aurora!"){phase->adventurePicture(AdventurePicture.BRIDGE,center,size.height*.9f,phase,whole=phase);floatingDust(phase,12,androidx.compose.ui.graphics.Color(0xFFFFD27E))},
)

@Composable fun AdditionalAdventurePanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab,onStart:()->Unit,stopEpoch:Int,minimum:Double,gestureEnabled:Boolean,authority:ProtectedSessionAuthority,initialStoryId:String? = null,onOpenScenes:((String)->Unit)? = null){
    val context=LocalContext.current;val dao=db.dao()
    val journey=remember(profile.id){context.getSharedPreferences("journey_"+profile.id,android.content.Context.MODE_PRIVATE)}
    val last=remember(profile.id){runCatching{journey.getString("last_story",null)?:PortableExperienceStore(context).read("journey/"+profile.id)}.getOrNull()}
    var chosen by rememberSaveable(profile.id,initialStoryId){mutableStateOf(initialStoryId)}
    var saves by remember(profile.id){mutableStateOf<Map<String,AdventureSave>?>(null)}
    var problem by remember(profile.id){mutableStateOf<String?>(null)}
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
    val story=AdventureBook.stories.firstOrNull{it.id==chosen}
    if(story==null){
        AccessibleSectionTitle("Escolha uma história",large=false)
        MagicStepGuide("missions",missionSteps)
        AdventureBook.stories.firstOrNull{it.id==last&&ready[it.id]?.let{s->it.node(s.node)?.complete==false}==true}?.let{s->
            Button(onClick={onStart();chosen=s.id},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Continuar: "+s.title,textAlign=TextAlign.Center)}
        }
        PictureGrid(AdventureBook.stories){s->
            val at=ready[s.id];val done=at?.let{s.node(it.node)?.complete}==true
            PictureCard(s.title,{onStart();chosen=s.id},note=if(done)"História completa" else if(at!=null&&at.node!=s.start)"No meio da história" else "Nova",highlighted=done,action="Abrir a história"){
                PictureTile(storyCovers.getValue(s.id),Modifier.fillMaxWidth().height(108.dp),moving=true)
            }
        }
        return
    }
    BackHandler{onStart();chosen=null}
    key(story.id){
        StoryStage(db,profile,story,ready[story.id],speech,onStart,stopEpoch,minimum,gestureEnabled,authority,onOpenScenes){saves=saves.orEmpty()+(story.id to it)}
    }
    OutlinedButton(onClick={onStart();chosen=null},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Ver todas as histórias")}
}

@Composable private fun StoryStage(db:LocalDatabase,profile:ProfileRow,story:AdventureStory,saved:AdventureSave?,speech:LocalSpeechLab,onStart:()->Unit,stopEpoch:Int,minimum:Double,
    gestureEnabled:Boolean,authority:ProtectedSessionAuthority,onOpenScenes:((String)->Unit)?,onSaved:(AdventureSave)->Unit){
    val scope=rememberCoroutineScope()
    var persisted by remember{mutableStateOf(saved)}
    var run by remember{mutableStateOf(AdventureRun(story,saved))}
    // Reading a finished story again never touches the saved ending.
    var again by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var hint by remember{mutableStateOf<String?>(null)}
    var mended by remember{mutableStateOf<AdventureNode?>(null)}
    val motion=LocalMagicMotion.current
    val magic=remember{Animatable(1f)}
    LaunchedEffect(mended){if(mended!=null){magic.snapTo(0f);magic.animateTo(1f,tween(1_500));mended=null}}
    fun change(security:SecurityContext=authority.securityContext(),spell:Boolean=false,update:(AdventureRun)->String?){
        if(busy)return
        if(security.profileId!=profile.id||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){hint="A história parou. Tente de novo.";return}
        val before=run.node
        val copy=AdventureRun(story,run.save());val feedback=update(copy);val next=copy.save()
        fun show(){run=copy;hint=feedback.takeIf{copy.node.id==before.id};if(spell&&motion&&copy.node.id!=before.id)mended=before}
        if(again){show();return}
        busy=true;val prior=persisted
        scope.launch{try{check(AdventureProgress.persistAuthorized(db,profile.id,prior,next,authority,security))
            // Saved means shown: the session was already checked inside the transaction.
            persisted=next;onSaved(next);show()}
            catch(e:CancellationException){throw e}catch(_:Exception){hint="Não consegui guardar. Tente de novo."}finally{busy=false}}
    }
    AccessibleSectionTitle(story.title,large=false)
    val old=mended
    if(old!=null){
        val (picture,whole)=storyPicture(story.id,old.id)
        StoryScene(picture,whole=whole+(1f-whole)*(magic.value*1.6f).coerceAtMost(1f),magic=magic.value)
        GestureHint("A magia funcionou!")
        return
    }
    val n=run.node
    val (picture,whole)=storyPicture(story.id,n.id)
    StoryScene(picture,whole=whole)
    StoryText(n.text)
    GestureHint(hint)
    if(n.complete){
        MagicAchievementSeal(true)
        GestureHint("Missão cumprida! Muito bem!")
        OutlinedButton(onClick={onStart();again=true;hint=null;run=AdventureRun(story)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Viver esta história de novo")}
        if(onOpenScenes!=null&&!again)OutlinedButton(enabled=!busy,onClick={
            val security=authority.securityContext()
            if(security.profileId==profile.id&&authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY)onOpenScenes(story.id)
        },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Consultar cena residencial opcional")}
        return
    }
    if(run.paused){
        Button(enabled=!busy,onClick={onStart();change{it.pause(false);null}},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Continuar a história")}
        return
    }
    val spells=AdventureSpellChoices.options(n)
    val paths=n.choices.withIndex().filter{it.index !in spells.values}
    if(spells.isEmpty()){
        PictureGrid(paths){(i,c)->PictureCard(c.label,{onStart();change{it.choose(i)}},!busy,action="Ir por aqui"){PictureTile(pathPicture(c.label),Modifier.fillMaxWidth().height(100.dp))}}
        WandChoice(paths.map{it.value.label},!busy){at->onStart();change{it.choose(paths[at].index)}}
    }
    else{
        SpellSolver(profile.id,story.id+":"+n.id+":"+again,spells.keys.toList(),gestureEnabled&&!busy,stopEpoch,onStart,minimum,authority,speech){id,security->
            spells[id]?.let{i->change(security,spell=true){it.choose(i)}}}
        paths.forEach{(i,c)->TextButton(enabled=!busy,onClick={onStart();change(spell=true){it.choose(i)}},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Outro final: "+c.label,textAlign=TextAlign.Center)}}
    }
    if(!again)TextButton(enabled=!busy,onClick={onStart();change{it.pause(true);null}},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Pausar")}
}

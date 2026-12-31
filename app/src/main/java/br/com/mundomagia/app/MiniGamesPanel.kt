package br.com.mundomagia.app

import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal val spellPictures=mapOf("lumos" to AdventurePicture.STAIRS,"nox" to AdventurePicture.LANTERN,"accio" to AdventurePicture.KEY,
    "reparo" to AdventurePicture.MAP,"protego" to AdventurePicture.RAIN,"aguamenti" to AdventurePicture.GARDEN)

private fun gameTitle(kind:MiniGameKind)=when(kind){MiniGameKind.MEMORY->"Memória";MiniGameKind.SPELL_QUIZ->"Quiz";MiniGameKind.MASTER_QUIZ->"Desafio mestre"}

private const val GAMES_CLOSED="Não consegui abrir os jogos. Seu progresso está guardado."

private val gameSteps=listOf(
    MagicStep("Olhe as pedras acenderem."){phase->adventurePicture(AdventurePicture.RUNES,center,size.height*.95f,phase)},
    MagicStep("Toque nas pedras na mesma ordem."){phase->adventurePicture(AdventurePicture.RUNES,center,size.height*.95f,phase);drawCircle(Color(0xFFFFE0C2),9.dp.toPx(),center+Offset(size.height*.1f,size.height*.3f))},
    MagicStep("No quiz, olhe o desenho e escolha a magia."){phase->adventurePicture(AdventurePicture.GARDEN,center,size.height*.9f,phase,whole=0f)},
)

@Composable fun MiniGamesPanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab,stopEpoch:Int,onStart:()->Unit,minimum:Double,gestureEnabled:Boolean,authority:ProtectedSessionAuthority){
    fun allowed(context:SecurityContext?)=context?.profileId==profile.id&&authority.decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY
    val scope=rememberCoroutineScope()
    var kind by remember{mutableStateOf<MiniGameKind?>(null)}
    var game by remember{mutableStateOf(MiniGame(MiniGameKind.MEMORY))}
    var state by remember{mutableStateOf(game.state)}
    var records by remember{mutableStateOf<Map<MiniGameKind,MiniGameProgressRow>>(emptyMap())}
    var replay by remember{mutableStateOf(false)}
    var reveal by remember{mutableStateOf(true)}
    var entered by remember{mutableIntStateOf(0)}
    var ready by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var problem by remember{mutableStateOf<String?>(null)}
    var hint by remember{mutableStateOf<String?>(null)}
    fun begin(next:MiniGame,again:Boolean){game=next;state=next.state;replay=again;reveal=true;entered=0;hint=null}
    fun select(k:MiniGameKind){kind=k;val row=records[k];begin(MiniGame(k,row?.rounds?:0,row?.paused?:false),false)}
    // A stop during the first reading only starts it again.
    LaunchedEffect(profile.id,stopEpoch){if(ready||problem!=null&&problem!=GAMES_CLOSED)return@LaunchedEffect;try{
        val rows=checkNotNull(MiniGameProgressRepository.loadAuthorized(db,profile.id,authority,authority.securityContext()))
        val loaded=rows.associateBy{MiniGameKind.valueOf(it.kind)}
        require(loaded.values.all{it.rounds in 0..3})
        require(loaded.keys.all{MiniGame.unlocked(it,loaded.mapValues{e->e.value.rounds})})
        records=loaded;problem=null;ready=true
    }catch(e:CancellationException){throw e}catch(_:Exception){ready=false;problem=GAMES_CLOSED}}
    fun persist(played:MiniGameKind,message:String?,security:SecurityContext=authority.securityContext()){
        val next=game.state;val prior=records[played]
        if(!allowed(security)){ready=false;problem="O jogo parou. Volte ao menu e entre de novo.";return}
        busy=true
        scope.launch{
            try{
                check(MiniGameProgressRepository.persistAuthorized(db,profile.id,played,prior,next,authority,security))
                check(allowed(security))
                records=records+(played to MiniGameProgressRow(profile.id,played.name,next.round,next.paused))
                state=next
                hint=message
            }catch(e:CancellationException){throw e}catch(_:Exception){
                ready=false
                problem="Não consegui guardar. Volte ao menu e entre de novo."
            }finally{busy=false}
        }
    }
    val trouble=problem
    if(trouble!=null){MagicGuidance(trouble);return}
    if(!ready&&!busy){MagicGuidance("Abrindo os jogos.");return}
    val playing=kind
    if(playing==null){
        AccessibleSectionTitle("Escolha um jogo",large=false)
        MagicStepGuide("minigames",gameSteps)
        val rounds=records.mapValues{it.value.rounds}
        PictureGrid(listOf(MiniGameKind.MEMORY,MiniGameKind.SPELL_QUIZ,MiniGameKind.MASTER_QUIZ)){k->
            val unlocked=MiniGame.unlocked(k,rounds);val won=rounds[k]?:0
            PictureCard(gameTitle(k),{onStart();select(k)},unlocked,if(!unlocked)"Ganhe os outros dois primeiro" else if(won==3)"Troféu ganho" else "$won de 3 acertos",won==3,"Jogar"){
                Box(contentAlignment=Alignment.Center){
                    PictureTile(when(k){MiniGameKind.MEMORY->AdventurePicture.RUNES;MiniGameKind.SPELL_QUIZ->AdventurePicture.OWL;MiniGameKind.MASTER_QUIZ->AdventurePicture.MEDAL},Modifier.fillMaxWidth().height(108.dp),moving=unlocked)
                    if(!unlocked)LockMark(Modifier.size(40.dp))
                }
            }
        }
        return
    }
    BackHandler{onStart();kind=null}
    AccessibleSectionTitle(gameTitle(playing),large=false)
    if(replay)MagicProgressTrack("Jogando de novo: "+state.correct+"/3",state.correct,3)
    else MagicProgressTrack("Rodadas concluídas: "+state.correct+"/3",state.correct,3)
    if(state.finished){
        StoryScene(AdventurePicture.MEDAL)
        GestureHint("Você ganhou o troféu!")
        Button(onClick={onStart();begin(MiniGame.replay(playing,kotlin.random.Random.Default),true)},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Jogar de novo")}
        MagicGuidance("Jogando de novo, as perguntas mudam.",details="O troféu e as rodadas já guardadas não mudam. As novas rodadas são só para brincar e não entram no progresso.")
    }else if(state.paused){
        MagicGuidance("O jogo está descansando.")
        Button(enabled=!busy,onClick={onStart();if(allowed(authority.securityContext())){game.pause(false);persist(playing,null)}},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Continuar o jogo")}
    }else{
        val memory=playing==MiniGameKind.MEMORY
        val options=if(memory)MiniGame.spells else game.sequence().sorted()
        fun submit(id:String,security:SecurityContext){
            if(!allowed(security)||busy||!ready||state.paused||state.finished||(memory&&reveal)||id !in options)return
            val old=state.round
            val ok=game.submitAuthorized(id,profile.id,authority,security)?:return
            if(game.state.round!=old){
                entered=0;reveal=true
                if(replay){state=game.state;hint="Muito bem!"}else persist(playing,"Muito bem!",security)
            }else if(ok){entered++;hint=null}
            else{entered=0;hint=if(memory)"Quase! Olhe as pedras de novo." else "Quase! Tente outra. Você não perde pontos.";if(memory)reveal=true}
        }
        GestureHint(hint)
        if(memory){
            RuneBoard(game.sequence(),reveal,replay to state.round,entered,!busy,{reveal=false;game.resetInput();entered=0;hint=null}){onStart();submit(it,authority.securityContext())}
            if(!reveal)OutlinedButton(enabled=!busy,onClick={onStart();game.resetInput();entered=0;hint=null;reveal=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Ver as luzes de novo")}
        }else{
            StoryScene(spellPictures.getValue(game.sequence().first()),whole=if(game.sequence().first()=="nox")1f else 0f)
            StoryText(game.question())
            PictureGrid(options){id->SpellCard(id,!busy){onStart();submit(id,authority.securityContext())}}
        }
        // In the memory game the drawing area only appears when it is the child's turn.
        if(!memory||!reveal)VirtualSpellInputPanel(profile.id,playing.name+":"+state.round+":"+replay,options.toSet(),gestureEnabled&&!busy,stopEpoch,onStart,minimum,authority,speech,::submit)
        if(!replay)TextButton(enabled=!busy,onClick={onStart();if(allowed(authority.securityContext())){game.pause(true);persist(playing,null)}},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Pausar")}
    }
    OutlinedButton(onClick={onStart();kind=null},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Ver todos os jogos")}
}

/** Six stones. They light in order, then wait for the same order. */
@Composable private fun RuneBoard(sequence:List<String>,showing:Boolean,round:Any,entered:Int,enabled:Boolean,onMyTurn:()->Unit,onTouch:(String)->Unit){
    val context=LocalContext.current
    val finish by rememberUpdatedState(onMyTurn)
    var lit by remember{mutableStateOf<String?>(null)}
    var over by remember(round,showing){mutableStateOf(false)}
    var touched by remember{mutableStateOf<Pair<String,Int>?>(null)}
    LaunchedEffect(round,showing){
        lit=null
        if(!showing)return@LaunchedEffect
        delay(700)
        // The time counts from the frame that shows the light, so a slow phone never skips a stone.
        suspend fun shown(){repeat(2){withFrameNanos{}}}
        sequence.forEach{lit=it;shown();delay(950);lit=null;shown();delay(280)}
        over=true
        // Whoever explores by touch reads the order at their own pace and says when to start.
        val reader=context.getSystemService(AccessibilityManager::class.java)?.isTouchExplorationEnabled==true
        if(!reader)finish()
    }
    LaunchedEffect(touched){if(touched!=null){delay(420);touched=null}}
    val names=sequence.mapNotNull{SpellBook.byId(it)?.name}.joinToString(" · ")
    if(showing)StoryText("Memorize: $names") else StoryText("Sua vez! Toque na mesma ordem.")
    Column(verticalArrangement=Arrangement.spacedBy(10.dp)){
        MiniGame.spells.chunked(3).forEach{row->Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
            row.forEach{id->Box(Modifier.weight(1f)){RuneStone(id,lit==id||touched?.first==id,enabled&&!showing){touched=id to entered;onTouch(id)}}}
        }}
    }
    Row(Modifier.fillMaxWidth().height(28.dp).clearAndSetSemantics{},horizontalArrangement=Arrangement.Center,verticalAlignment=Alignment.CenterVertically){
        repeat(sequence.size){i->Canvas(Modifier.padding(horizontal=6.dp).size(20.dp)){if(i<entered)star(center,size.minDimension*.5f) else drawCircle(Color(0xFF4A5A75),size.minDimension*.25f)}}
    }
    if(showing&&over)Button(onClick=onMyTurn,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Agora é a minha vez")}
}

@Composable private fun RuneStone(id:String,lit:Boolean,enabled:Boolean,onClick:()->Unit){
    val shape=RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(shape).clickable(enabled=enabled,role=Role.Button,onClick=onClick).padding(4.dp),horizontalAlignment=Alignment.CenterHorizontally){
        Box(Modifier.fillMaxWidth().height(92.dp),contentAlignment=Alignment.Center){
            Canvas(Modifier.matchParentSize()){
                if(lit)drawOval(Color(0x66FFD27E))
                drawOval(Brush.verticalGradient(if(lit)listOf(Color(0xFFFFE9B0),Color(0xFFD79A2E)) else listOf(Color(0xFF6C7899),Color(0xFF343F5F))),Offset(size.width*.06f,size.height*.06f),Size(size.width*.88f,size.height*.88f))
            }
            CatalogueGuides.entries[id]?.let{steps->Canvas(Modifier.fillMaxSize(.62f).clearAndSetSemantics{}){
                val cells=spellSymbolCells(steps.size,size)
                steps.forEachIndexed{i,g->gestureDrawing(g,cells[i].center,cells[i].span,if(lit)Color(0xFF3A2505) else Color(0xFFE8ECFA),3.5.dp.toPx())}
            }}
        }
        Text(SpellBook.byId(id)?.name?:id,style=MaterialTheme.typography.bodyMedium,color=if(lit)Color(0xFFFFD27E) else Color.White,textAlign=TextAlign.Center)
    }
}

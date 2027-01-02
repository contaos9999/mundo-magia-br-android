package br.com.mundomagia.app
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

@Composable fun VirtualDuelPanel(db:LocalDatabase,profile:ProfileRow,profiles:List<ProfileRow>,enabled:Boolean,onStart:()->Unit,stopEpoch:Int,activity:androidx.activity.ComponentActivity,authority:ProtectedSessionAuthority,motionAllowed:Boolean=false,minConfidence:Double=.85,arena:Boolean=false,onLeaveArena:()->Unit={}){
    var opponent by remember(profile.id){mutableStateOf("virtual-bot")}
    var rival by remember(profile.id){mutableStateOf(DuelRival.castle.first())}
    var handoff by remember(profile.id){mutableStateOf<LocalDuelHandoff?>(null)}
    var acceptedTurn by remember(profile.id){mutableStateOf<Int?>(null)}
    var starting by remember(profile.id){mutableStateOf(false)}
    var game by remember(profile.id){mutableStateOf<VirtualDuel?>(null)}
    var state by remember(profile.id){mutableStateOf<DuelState?>(null)}
    var cues by remember(profile.id){mutableStateOf<List<DuelCue>>(emptyList())}
    val buttons=remember(profile.id){mutableStateOf(false)}
    var screens by remember(profile.id){mutableStateOf(false)}
    var mediaCursor by remember(profile.id){mutableStateOf<OpenCasterDuelMediaCursor?>(null)}
    var mediaCue by remember(profile.id){mutableStateOf<OpenCasterEventMedia.Cue?>(null)}
    val messageNotice=remember(profile.id){NoticeState("") };var message by messageNotice
    val scope=rememberCoroutineScope()
    val epoch by rememberUpdatedState(stopEpoch)
    var session by remember(profile.id){mutableStateOf<Int?>(null)}
    var gameContext by remember(profile.id){mutableStateOf<SecurityContext?>(null)}
    var saving by remember(profile.id){mutableStateOf(false)}
    var rankings by remember(profile.id){mutableStateOf(DuelRankings(emptyList(),emptyList()))}
    suspend fun reloadRanking(){rankings=DuelResultStore.rankings(db)}
    LaunchedEffect(profile.id){try{reloadRanking()}catch(e:CancellationException){throw e}catch(_:Exception){message="Ranking indisponível"}}
    DisposableEffect(profile.id){onDispose{game?.stop();handoff?.stop()}}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){game?.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null;}}
    LaunchedEffect(game,gameContext){
        val current=game?:return@LaunchedEffect
        while(game===current){
            if(!current.isAuthorized(authority,gameContext)){
                current.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null
                message="O duelo parou. O que já foi guardado continua aqui.";break
            }
            if(current.state.outcome==null&&current.idle(SystemClock.elapsedRealtime())){
                current.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null
                message="Ninguém jogou por dez minutos e o duelo descansou. Vamos começar outro?";break
            }
            kotlinx.coroutines.delay(100)
        }
    }
    fun name(id:String)=if(id=="virtual-bot")rival.title else profiles.firstOrNull{it.id==id}?.nickname?:"Perfil local"
    fun house(id:String)=profiles.firstOrNull{it.id==id}?.house.orEmpty()
    if(arena&&game==null)StepTrack(2,2)
    AccessibleSectionTitle(if(game==null)"Com quem você quer duelar?" else "Arena de duelos",large=false)
    if(game==null)MagicGuidance("Um joga de cada vez.",details="Duelo por turnos no mesmo celular. Sem rede, varinha ou automação.")
    // Before the first turn the training duel already shows who will meet. In the arena the choice comes first.
    if(state==null&&!arena)DuelArenaScene(DuelState(DuelFighter(profile.id),DuelFighter(opponent)),profile.nickname,name(opponent),emptyList(),null,"Toque em Iniciar duelo.",motionAllowed,rival.takeIf{opponent=="virtual-bot"})
    if(game==null){
    val choosing=!starting&&!saving
    PictureGrid(DuelRival.castle){one->
        val picked=opponent=="virtual-bot"&&rival==one
        PictureCard(one.title,{opponent="virtual-bot";rival=one},choosing,one.line,highlighted=picked,chosen=picked){RivalPortrait(one,Modifier.fillMaxWidth().aspectRatio(.8f))}
    }
    val friends=profiles.filter{it.id!=profile.id}
    if(friends.isNotEmpty()){
        AccessibleSectionTitle("Ou com alguém da família",large=false)
        PictureGrid(friends){one->PictureCard(one.nickname,{opponent=one.id},choosing,highlighted=opponent==one.id,chosen=opponent==one.id){ProfileCrest(one.house,Modifier.size(84.dp))}}
    }
    Button(enabled=enabled&&!saving&&!starting&&game==null,onClick={
        val selected=opponent;starting=true
        onStart();val security=authority.securityContext();val expected=security.generation;session=expected
        scope.launch{
            try{
                // Wait for Compose to observe the central stop generation before starting either mode.
                if(epoch!=expected)kotlinx.coroutines.withTimeoutOrNull(1000){snapshotFlow{epoch}.first{it==expected}}
                if(session!=expected||epoch!=expected){session=null;message="Duelo não autorizado.";return@launch}
                val g=VirtualDuel.authorized(UUID.randomUUID().toString(),profile.id,selected,SystemClock.elapsedRealtime(),authority,security)
                    ?:run{session=null;message="Não deu para começar. Tente de novo.";return@launch}
                gameContext=security
                game=g;state=g.state;handoff=if(selected=="virtual-bot")null else LocalDuelHandoff(g.matchId);acceptedTurn=null;cues=emptyList()
                mediaCursor=OpenCasterDuelMediaCursor().also{mediaCue=it.start()}
                message=""
            }catch(e:CancellationException){throw e}catch(_:Exception){session=null;message="Não deu para começar. Tente de novo."}
            finally{starting=false}
        }
    }, modifier=Modifier.fillMaxWidth().heightIn(min=56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Iniciar duelo")}
    if(arena)OutlinedButton(enabled=choosing,onClick=onLeaveArena,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Voltar um passo")}
    }
    state?.let{s->
        val turnName=name(if(s.turn%2==0)s.first.id else s.second.id)
        DuelArenaScene(s,name(s.first.id),name(s.second.id),cues,
            magicDuelOutcome(s.outcome,name(s.first.id),name(s.second.id)),"Agora é a vez de "+turnName,motionAllowed,rival.takeIf{s.second.id=="virtual-bot"})
        if(s.outcome==null){
            if(handoff!=null&&acceptedTurn!=s.turn)PassThePhone(turnName,house(if(s.turn%2==0)s.first.id else s.second.id),enabled&&!saving&&session==epoch){
                val g=game
                if(g!=null&&g.isAuthorized(authority,gameContext)&&handoff?.confirm(g,g.actor(),s.turn)==true)acceptedTurn=s.turn
            }
            val canPlay=enabled&&!saving&&session==epoch&&(handoff==null||acceptedTurn==s.turn)
            fun play(move:DuelMove){
                val g=game?:return
                if(!canPlay||session!=epoch||!g.isAuthorized(authority,gameContext))return
                if(handoff!=null&&handoff?.consume(g,g.actor(),s.turn)!=true)return
                val played=mutableListOf<DuelCue>()
                acceptedTurn=null
                fun send(m:DuelMove):Boolean{
                    val now=SystemClock.elapsedRealtime()
                    val accepted=g.playAuthorized(DuelEvent(UUID.randomUUID().toString(),g.matchId,g.actor(),g.state.turn,m,Source.SIMULATED,Context.GAME,now),now,authority,gameContext)
                    if(accepted)played+=DuelCue(g.state.turn,g.state.turn%2==1,m)
                    if(accepted)mediaCue=mediaCursor?.round(g.state.turn,duelMediaEvent(m),g.state.outcome!=null)
                    return accepted
                }
                if(!send(move)){
                    // The phone is still in the same hands: a refused move does not ask to pass it again.
                    if(handoff?.confirm(g,g.actor(),s.turn)==true)acceptedTurn=s.turn
                    message="Essa jogada não valeu. Tente de novo."
                }else{
                    if(g.state.outcome==null&&g.actor()=="virtual-bot")send(g.botMove(rival))
                    state=g.state;cues=played.toList()
                    message="" // The arena itself tells who won.
                    g.state.outcome?.let{outcome->
                        mediaCue=mediaCursor?.finish(outcome==DuelOutcome.FIRST_WINS)
                        saving=true
                        scope.launch{try{val saved=DuelResultStore.record(db,g,profile.id,System.currentTimeMillis()){session==epoch&&game===g&&g.isAuthorized(authority,gameContext)};reloadRanking();if(!saved)message="Resultado não registrado ou já existente"}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Resultado não registrado ou já existente"}finally{saving=false}}
                    }
                }
            }
            if(canPlay)DuelMovePad(s.turn,game?.actor()?:profile.id,motionAllowed,buttons,minConfidence,::play)
            TurnClock(s.turn,VirtualDuel.IDLE_MS)
        }
    }
    fun leave(){game?.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null;cues=emptyList()}
    if(game!=null&&state?.outcome==null)KeepScreenOn()
    var leaving by remember(game){mutableStateOf(false)}
    val playing=game!=null&&state?.outcome==null
    BackHandler(playing){leaving=true}
    StepBack(!playing&&(game!=null||arena)){if(game==null)onLeaveArena() else if(!saving)leave()}
    if(leaving&&state?.outcome==null)LeaveDuelQuestion({leaving=false}){leave();message="Duelo encerrado"}
    if(state?.outcome!=null&&!saving)Button(onClick={leave();message=""},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Duelar de novo")}
    else if(game!=null)OutlinedButton(enabled=!saving,onClick={leave();message="Duelo encerrado"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Encerrar duelo")}
    NoticeText(message,revision=messageNotice.revision)
    OpenCasterDuelFeedback(mediaCue,gameContext,authority,motionAllowed,stillAllowed={
        session==epoch&&game?.isAuthorized(authority,gameContext)==true
    }){cue->if(mediaCue==cue)mediaCue=null}
    if(rankings.confirmed.isNotEmpty())AccessibleSectionTitle("Pontos da família",large=false)
    MMBROptionGrid(rankings.confirmed.toList()) { (id,score) -> Text(name(id)+": "+score+" pontos") }
    if (rankings.archived.isNotEmpty()) {
        AccessibleSectionTitle("Pontos antigos", large = false)
        MMBROptionGrid(rankings.archived.toList()) { (id,score) -> Text(name(id)+": "+score+" pontos") }
    }
    TextButton(onClick={screens=!screens},modifier=Modifier.heightIn(min=48.dp)){Text(if(screens)"Fechar opções de televisão" else "Mostrar o duelo na televisão")}
    if(screens){
        DuelExternalDisplay(state,stopEpoch,activity,authority)
        TvLanPanel(state,stopEpoch,activity,authority)
        OptionalCastPanel(state,stopEpoch,activity,authority)
    }
}

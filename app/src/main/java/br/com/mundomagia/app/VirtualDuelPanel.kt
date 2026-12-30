package br.com.mundomagia.app
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.input.PasswordVisualTransformation

@Composable fun VirtualDuelPanel(db:LocalDatabase,profile:ProfileRow,profiles:List<ProfileRow>,enabled:Boolean,onStart:()->Unit,stopEpoch:Int,activity:androidx.activity.ComponentActivity,pinVault:ParentPinVault,authority:ProtectedSessionAuthority,motionAllowed:Boolean=false,minConfidence:Double=.85,arena:Boolean=false,onLeaveArena:()->Unit={}){
    var opponent by remember(profile.id){mutableStateOf("virtual-bot")}
    // The arena asks one thing per page: who is second, then the adult's PIN when two people play.
    var askingPin by remember(profile.id){mutableStateOf(false)}
    var pin by remember(profile.id){mutableStateOf("")}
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
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){game?.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null;pin=""}}
    LaunchedEffect(game,gameContext){
        val current=game?:return@LaunchedEffect
        while(game===current){
            if(!current.isAuthorized(authority,gameContext)){
                current.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null
                message="Sessão encerrada pela autoridade central. Resultados já registrados permanecem locais.";break
            }
            kotlinx.coroutines.delay(100)
        }
    }
    fun name(id:String)=if(id=="virtual-bot")"Guardião virtual" else profiles.firstOrNull{it.id==id}?.nickname?:"Perfil local"
    fun house(id:String)=profiles.firstOrNull{it.id==id}?.house.orEmpty()
    if(arena&&game==null)StepTrack(if(askingPin)3 else 2,3)
    AccessibleSectionTitle(if(askingPin&&game==null)"Chame um adulto" else if(game==null)"Com quem você quer duelar?" else "Arena de duelos",large=false)
    if(askingPin&&game==null)MagicGuidance("O adulto digita o PIN para começar.")
    else if(game==null)MagicGuidance("Um joga de cada vez.",details="Duelo por turnos no mesmo celular. Sem rede, varinha ou automação.")
    // Before the first turn the training duel already shows who will meet. In the arena the choice comes first.
    if(state==null&&!arena)DuelArenaScene(DuelState(DuelFighter(profile.id),DuelFighter(opponent)),profile.nickname,name(opponent),emptyList(),null,"Toque em Iniciar duelo.",motionAllowed)
    if(game==null){
    val choosing=!starting&&!saving
    if(!askingPin)PictureGrid(listOf("virtual-bot")+profiles.filter{it.id!=profile.id}.map{it.id}){id->
        PictureCard(name(id),{opponent=id;pin=""},choosing,if(id=="virtual-bot")"Treina com você" else null,highlighted=opponent==id,chosen=opponent==id){
            if(id=="virtual-bot")PictureTile(AdventurePicture.WANDS,Modifier.size(84.dp)) else ProfileCrest(house(id),Modifier.size(84.dp))
        }
    }
    val two=opponent!="virtual-bot"
    if(two&&(askingPin||!arena))OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),
        keyboardOptions=androidx.compose.foundation.text.KeyboardOptions(keyboardType=androidx.compose.ui.text.input.KeyboardType.NumberPassword),enabled=!starting,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
    if(arena&&two&&!askingPin)Button(enabled=choosing,onClick={askingPin=true},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Continuar")}
    else Button(enabled=enabled&&!saving&&!starting&&game==null&&(opponent=="virtual-bot"||pin.length==6),onClick={
        val selected=opponent;val pass=pin.toCharArray();pin="";starting=true
        onStart();val security=authority.securityContext();val expected=security.generation;session=expected
        scope.launch{
            try{
                val authorized=selected=="virtual-bot"||withContext(Dispatchers.IO){pinVault.verify(pass)}
                // Wait for Compose to observe the central stop generation before starting either mode.
                if(authorized&&epoch!=expected)kotlinx.coroutines.withTimeoutOrNull(1000){snapshotFlow{epoch}.first{it==expected}}
                if(!authorized||session!=expected||epoch!=expected){session=null;message="Duelo não autorizado.";return@launch}
                val g=VirtualDuel.authorized(UUID.randomUUID().toString(),profile.id,selected,SystemClock.elapsedRealtime(),authority,security)
                    ?:run{session=null;message="Contexto de segurança recusado.";return@launch}
                gameContext=security
                game=g;state=g.state;handoff=if(selected=="virtual-bot")null else LocalDuelHandoff(g.matchId);acceptedTurn=null;cues=emptyList();askingPin=false
                mediaCursor=OpenCasterDuelMediaCursor().also{mediaCue=it.start()}
                message=""
            }catch(e:CancellationException){throw e}catch(_:Exception){session=null;message="Autorização indisponível."}
            finally{pass.fill('\u0000');starting=false}
        }
    }, modifier=Modifier.fillMaxWidth().heightIn(min=56.dp), shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Iniciar duelo")}
    if(arena)OutlinedButton(enabled=choosing,onClick={pin="";if(askingPin)askingPin=false else onLeaveArena()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Voltar um passo")}
    }
    state?.let{s->
        val turnName=name(if(s.turn%2==0)s.first.id else s.second.id)
        DuelArenaScene(s,name(s.first.id),name(s.second.id),cues,
            magicDuelOutcome(s.outcome,name(s.first.id),name(s.second.id)),"Agora é a vez de "+turnName,motionAllowed)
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
                if(!send(move)){message="Turno recusado ou sessão expirada"}else{
                    if(g.state.outcome==null&&g.actor()=="virtual-bot")send(g.botMove())
                    state=g.state;cues=played.toList()
                    message=when(g.state.outcome){DuelOutcome.FIRST_WINS->name(g.state.first.id)+" venceu";DuelOutcome.SECOND_WINS->name(g.state.second.id)+" venceu";DuelOutcome.DRAW->"Empate";null->""}
                    g.state.outcome?.let{outcome->
                        mediaCue=mediaCursor?.finish(outcome==DuelOutcome.FIRST_WINS)
                        saving=true
                        scope.launch{try{val saved=DuelResultStore.record(db,g,profile.id,System.currentTimeMillis()){session==epoch&&game===g&&g.isAuthorized(authority,gameContext)};reloadRanking();if(!saved)message="Resultado não registrado ou já existente"}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Resultado não registrado ou já existente"}finally{saving=false}}
                    }
                }
            }
            if(canPlay)DuelMovePad(s.turn,game?.actor()?:profile.id,motionAllowed,buttons,minConfidence,::play)
        }
    }
    fun leave(){game?.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null;pin="";cues=emptyList();askingPin=false}
    if(state?.outcome!=null&&!saving)Button(onClick={leave();message=""},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=MMBRPrimaryColors()){Text("Duelar de novo")}
    else if(game!=null)OutlinedButton(enabled=!saving,onClick={leave();message="Duelo encerrado"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=MMBRSecondaryColors()){Text("Encerrar duelo")}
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
        DuelExternalDisplay(state,stopEpoch,activity,authority,pinVault)
        TvLanPanel(state,stopEpoch,activity,authority,pinVault)
        OptionalCastPanel(state,stopEpoch,activity,authority,pinVault)
    }
}

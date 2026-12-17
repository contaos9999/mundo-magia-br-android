package br.com.mundomagia.app
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import androidx.compose.ui.text.input.PasswordVisualTransformation

@Composable fun VirtualDuelPanel(db:LocalDatabase,profile:ProfileRow,profiles:List<ProfileRow>,enabled:Boolean,onStart:()->Unit,stopEpoch:Int,activity:androidx.activity.ComponentActivity,pinVault:ParentPinVault,authority:ProtectedSessionAuthority,motionAllowed:Boolean=false){
    var opponent by remember(profile.id){mutableStateOf("virtual-bot")}
    var pin by remember(profile.id){mutableStateOf("")}
    var handoff by remember(profile.id){mutableStateOf<LocalDuelHandoff?>(null)}
    var acceptedTurn by remember(profile.id){mutableStateOf<Int?>(null)}
    var starting by remember(profile.id){mutableStateOf(false)}
    var game by remember(profile.id){mutableStateOf<VirtualDuel?>(null)}
    var state by remember(profile.id){mutableStateOf<DuelState?>(null)}
    var mediaCursor by remember(profile.id){mutableStateOf<OpenCasterDuelMediaCursor?>(null)}
    var mediaCue by remember(profile.id){mutableStateOf<OpenCasterEventMedia.Cue?>(null)}
    val messageNotice=remember(profile.id){NoticeState("Escolha o adversário virtual ou outro perfil neste aparelho.") };var message by messageNotice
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
    AccessibleSectionTitle("V4.0 — Arena virtual",large=true)
    Text("Duelo por turnos no mesmo celular. Sem rede, varinha ou automação.")
    FilterChip(selected=opponent=="virtual-bot",enabled=game==null&&!starting&&!saving,onClick={opponent="virtual-bot";pin=""},label={Text("Guardião virtual")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    MMBROptionGrid((profiles.filter{it.id!=profile.id}).toList()) { p ->
        FilterChip(selected=opponent==p.id,enabled=game==null&&!starting&&!saving,onClick={opponent=p.id;pin=""},label={Text(p.nickname)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    if(opponent!="virtual-bot"&&game==null)OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável para duelo de dois perfis")},visualTransformation=PasswordVisualTransformation(),enabled=!starting, shape = MMBRControlShape)
    Button(enabled=enabled&&!saving&&!starting&&game==null&&(opponent=="virtual-bot"||pin.length==6),onClick={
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
                game=g;state=g.state;handoff=if(selected=="virtual-bot")null else LocalDuelHandoff(g.matchId);acceptedTurn=null
                mediaCursor=OpenCasterDuelMediaCursor().also{mediaCue=it.start()}
                message="Duelo iniciado."
            }catch(e:CancellationException){throw e}catch(_:Exception){session=null;message="Autorização indisponível."}
            finally{pass.fill('\u0000');starting=false}
        }
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Iniciar duelo")}
    state?.let{s->
        MMBRSectionCard("Jogador 1") {
        Text(name(s.first.id)+": "+s.first.life+" de vida"+if(s.first.shield)" (escudo)" else "")
        LinearProgressIndicator(progress={s.first.life/100f})
        }
        MMBRSectionCard("Jogador 2") {
        Text(name(s.second.id)+": "+s.second.life+" de vida"+if(s.second.shield)" (escudo)" else "")
        LinearProgressIndicator(progress={s.second.life/100f})
        }
        if(s.outcome==null){
            Text("Turno de "+name(game?.actor().orEmpty()))
            if(handoff!=null&&acceptedTurn!=s.turn)Button(enabled=enabled&&!saving&&session==epoch,onClick={
                val g=game?:return@Button
                if(g.isAuthorized(authority,gameContext)&&handoff?.confirm(g,g.actor(),s.turn)==true)acceptedTurn=s.turn
            }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Estou pronto: "+name(game?.actor().orEmpty()))}
            MMBROptionGrid(DuelMove.entries.toList()) { move -> OutlinedButton(enabled=enabled&&!saving&&session==epoch&&(handoff==null||acceptedTurn==s.turn),onClick={
                val g=game?:return@OutlinedButton
                if(session!=epoch||!g.isAuthorized(authority,gameContext))return@OutlinedButton
                if(handoff!=null&&handoff?.consume(g,g.actor(),s.turn)!=true)return@OutlinedButton
                acceptedTurn=null
                fun send(m:DuelMove):Boolean{
                    val now=SystemClock.elapsedRealtime()
                    val accepted=g.playAuthorized(DuelEvent(UUID.randomUUID().toString(),g.matchId,g.actor(),g.state.turn,m,Source.SIMULATED,Context.GAME,now),now,authority,gameContext)
                    if(accepted)mediaCue=mediaCursor?.round(g.state.turn,duelMediaEvent(m),g.state.outcome!=null)
                    return accepted
                }
                if(!send(move)){message="Turno recusado ou sessão expirada"}else{
                    if(g.state.outcome==null&&g.actor()=="virtual-bot")send(g.botMove())
                    state=g.state
                    message=when(g.state.outcome){DuelOutcome.FIRST_WINS->name(g.state.first.id)+" venceu";DuelOutcome.SECOND_WINS->name(g.state.second.id)+" venceu";DuelOutcome.DRAW->"Empate";null->"Turno concluído"}
                    g.state.outcome?.let{outcome->
                        mediaCue=mediaCursor?.finish(outcome==DuelOutcome.FIRST_WINS)
                        saving=true
                        scope.launch{try{val saved=DuelResultStore.record(db,g,profile.id,System.currentTimeMillis()){session==epoch&&game===g&&g.isAuthorized(authority,gameContext)};reloadRanking();if(!saved)message="Resultado não registrado ou já existente"}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Resultado não registrado ou já existente"}finally{saving=false}}
                    }
                }
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(when(move){DuelMove.ATTACK->"Ataque mágico virtual";DuelMove.DEFEND->"Escudo virtual";DuelMove.REST->"Recuperar energia"})}
            }
        }
    }
    OutlinedButton(onClick={game?.stop();handoff?.stop();mediaCursor?.cancel();mediaCursor=null;mediaCue=null;game=null;state=null;session=null;gameContext=null;handoff=null;acceptedTurn=null;pin="";message="Duelo encerrado"}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Encerrar duelo")}
    NoticeText(message,revision=messageNotice.revision,persistent=state?.outcome!=null||message=="Escolha o adversário virtual ou outro perfil neste aparelho.")
    OpenCasterDuelFeedback(mediaCue,gameContext,authority,motionAllowed,stillAllowed={
        session==epoch&&game?.isAuthorized(authority,gameContext)==true
    }){cue->if(mediaCue==cue)mediaCue=null}
    DuelExternalDisplay(state,stopEpoch,activity,authority,pinVault)
    TvLanPanel(state,stopEpoch,activity,authority,pinVault)
    OptionalCastPanel(state,stopEpoch,activity,authority,pinVault)
    AccessibleSectionTitle("Ranking familiar confirmado neste aparelho",large=false)
    MMBROptionGrid(rankings.confirmed.toList()) { (id,score) -> Text(name(id)+": "+score+" pontos") }
    if (rankings.archived.isNotEmpty()) {
        AccessibleSectionTitle("Histórico de pontuação de duelos", large = false)
        MMBROptionGrid(rankings.archived.toList()) { (id,score) -> Text(name(id)+": "+score+" pontos no histórico") }
    }
}

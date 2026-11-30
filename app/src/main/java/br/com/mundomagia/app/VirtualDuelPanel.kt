package br.com.mundomagia.app
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

@Composable fun VirtualDuelPanel(db:LocalDatabase,profile:ProfileRow,profiles:List<ProfileRow>,enabled:Boolean,onStart:()->Unit,stopEpoch:Int,activity:androidx.activity.ComponentActivity){
    var opponent by remember(profile.id){mutableStateOf("virtual-bot")}
    var game by remember(profile.id){mutableStateOf<VirtualDuel?>(null)}
    var state by remember(profile.id){mutableStateOf<DuelState?>(null)}
    var message by remember(profile.id){mutableStateOf("Escolha o adversário virtual ou outro perfil neste aparelho.")}
    val dao=db.dao();val scope=rememberCoroutineScope()
    var saving by remember(profile.id){mutableStateOf(false)}
    var scores by remember(profile.id){mutableStateOf<List<Pair<String,Int>>>(emptyList())}
    suspend fun reloadRanking(){scores=FamilyRanking.scores(dao.allDuels().map{CompletedDuel(it.matchId,it.firstId,it.secondId,DuelOutcome.valueOf(it.outcome))})}
    LaunchedEffect(profile.id){try{reloadRanking()}catch(e:CancellationException){throw e}catch(_:Exception){message="Ranking indisponível"}}
    DisposableEffect(profile.id){onDispose{game?.stop()}}
    fun name(id:String)=if(id=="virtual-bot")"Guardião virtual" else profiles.firstOrNull{it.id==id}?.nickname?:"Perfil local"
    Text("V4.0 — Arena virtual",style=MaterialTheme.typography.titleLarge)
    Text("Duelo por turnos no mesmo celular. Sem rede, varinha ou automação.")
    FilterChip(selected=opponent=="virtual-bot",onClick={opponent="virtual-bot"},label={Text("Guardião virtual")})
    for(p in profiles.filter{it.id!=profile.id})FilterChip(selected=opponent==p.id,onClick={opponent=p.id},label={Text(p.nickname)})
    Button(enabled=enabled&&!saving,onClick={onStart();game?.stop();val g=VirtualDuel(UUID.randomUUID().toString(),profile.id,opponent,SystemClock.elapsedRealtime());game=g;state=g.state;message="Duelo iniciado"}){Text("Iniciar duelo")}
    state?.let{s->
        Text(name(s.first.id)+": "+s.first.life+" de vida"+if(s.first.shield)" (escudo)" else "")
        LinearProgressIndicator(progress={s.first.life/100f})
        Text(name(s.second.id)+": "+s.second.life+" de vida"+if(s.second.shield)" (escudo)" else "")
        LinearProgressIndicator(progress={s.second.life/100f})
        if(s.outcome==null){
            Text("Turno de "+name(game?.actor().orEmpty()))
            for(move in DuelMove.entries)OutlinedButton(enabled=enabled&&!saving,onClick={
                val g=game?:return@OutlinedButton
                fun send(m:DuelMove):Boolean{val now=SystemClock.elapsedRealtime();return g.play(DuelEvent(UUID.randomUUID().toString(),g.matchId,g.actor(),g.state.turn,m,Source.SIMULATED,Context.GAME,now),now)}
                if(!send(move)){message="Turno recusado ou sessão expirada"}else{
                    if(g.state.outcome==null&&g.actor()=="virtual-bot")send(g.botMove())
                    state=g.state
                    message=when(g.state.outcome){DuelOutcome.FIRST_WINS->name(g.state.first.id)+" venceu";DuelOutcome.SECOND_WINS->name(g.state.second.id)+" venceu";DuelOutcome.DRAW->"Empate";null->"Turno concluído"}
                    g.state.outcome?.let{outcome->
                        saving=true
                        scope.launch{try{dao.recordDuel(DuelResultRow(g.matchId,g.state.first.id,g.state.second.id,outcome.name,System.currentTimeMillis()));reloadRanking()}
                        catch(e:CancellationException){throw e}catch(_:Exception){message="Resultado não registrado ou já existente"}finally{saving=false}}
                    }
                }
            }){Text(when(move){DuelMove.ATTACK->"Ataque mágico virtual";DuelMove.DEFEND->"Escudo virtual";DuelMove.REST->"Recuperar energia"})}
        }
    }
    OutlinedButton(onClick={game?.stop();game=null;state=null;message="Duelo encerrado"}){Text("Encerrar duelo")}
    Text(message)
    DuelExternalDisplay(state,stopEpoch,activity)
    TvLanPanel(state,stopEpoch,activity)
    OptionalCastPanel(state,stopEpoch,activity)
    Text("Ranking familiar local persistente",style=MaterialTheme.typography.titleMedium)
    for((id,score) in scores)Text(name(id)+": "+score+" pontos")
}

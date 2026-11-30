package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable fun MiniGamesPanel(db:LocalDatabase,profile:ProfileRow){
    val dao=db.dao()
    val scope=rememberCoroutineScope()
    var kind by remember{mutableStateOf(MiniGameKind.MEMORY)}
    var game by remember{mutableStateOf(MiniGame(kind))}
    var state by remember{mutableStateOf(game.state)}
    var records by remember{mutableStateOf<Map<MiniGameKind,MiniGameProgressRow>>(emptyMap())}
    var reveal by remember{mutableStateOf(true)}
    var ready by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var feedback by remember{mutableStateOf("Carregando desafios.")}
    fun select(k:MiniGameKind){
        kind=k
        val row=records[k]
        game=MiniGame(k,row?.rounds?:0,row?.paused?:false)
        state=game.state
        reveal=true
    }
    suspend fun load(){
        val rows=dao.miniGames(profile.id)
        records=rows.associateBy{MiniGameKind.valueOf(it.kind)}
        require(records.values.all{it.rounds in 0..3})
        require(records.keys.all{MiniGame.unlocked(it,records.mapValues{e->e.value.rounds})})
        select(kind)
        ready=true
    }
    LaunchedEffect(profile.id){try{load();feedback="Progresso local carregado."}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;feedback="Não foi possível carregar o progresso; dados preservados."}}
    fun persist(message:String){
        val row=MiniGameProgressRow(profile.id,kind.name,game.state.round,game.state.paused)
        val prior=records[kind];val next=game.state;val selected=kind
        busy=true
        scope.launch{
            try{
                check(MiniGameProgressRepository.persist(db,profile.id,selected,prior,next))
                records=records+(kind to row)
                state=game.state
                feedback=message
            }catch(e:CancellationException){throw e}catch(_:Exception){
                ready=false
                feedback="Falha ao salvar; reabra o perfil para recuperar o último progresso confirmado."
            }finally{busy=false}
        }
    }
    Text("Jogos de magia",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleMedium)
    Text("Progresso por perfil. O desafio mestre desbloqueia ao concluir memória e quiz.")
    for(k in MiniGameKind.entries){
        val unlocked=MiniGame.unlocked(k,records.mapValues{it.value.rounds})
        val label=when(k){MiniGameKind.MEMORY->"Memória";MiniGameKind.SPELL_QUIZ->"Quiz";MiniGameKind.MASTER_QUIZ->"Desafio mestre"}
        FilterChip(selected=k==kind,onClick={select(k);feedback="Desafio selecionado."},enabled=ready&&!busy&&unlocked,label={Text(label+if(unlocked)"" else " (bloqueado)")})
    }
    Text("Rodadas concluídas: "+state.correct+"/3")
    if(!state.finished){
        if(kind==MiniGameKind.MEMORY){
            if(reveal)Text("Memorize: "+game.sequence().mapNotNull{SpellBook.byId(it)?.name}.joinToString(" · "))
            OutlinedButton(enabled=ready&&!busy&&!state.paused,onClick={reveal=!reveal;game.resetInput()}){Text(if(reveal)"Ocultar sequência e jogar" else "Rever sequência")}
        }else Text(game.question())
        val options=if(kind==MiniGameKind.MEMORY)listOf("lumos","nox","accio","reparo","protego","orchideous") else game.sequence().sorted()
        for(id in options)OutlinedButton(enabled=ready&&!busy&&!state.paused&&(kind!=MiniGameKind.MEMORY||!reveal),onClick={
            if(busy||!ready)return@OutlinedButton
            val old=state.round
            val ok=game.submit(id)
            val message=if(ok)"Resposta aceita." else "Tente novamente; nenhum ponto retirado."
            if(game.state.round!=old){reveal=true;persist(message)}else feedback=message
        }){Text(SpellBook.byId(id)?.name?:id)}
        OutlinedButton(enabled=ready&&!busy,onClick={game.pause(!state.paused);persist(if(game.state.paused)"Pausa salva." else "Desafio retomado.")}){Text(if(state.paused)"Retomar" else "Pausar")}
    }else Text("Desafio completo! Progresso salvo.")
    Text(feedback,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
}

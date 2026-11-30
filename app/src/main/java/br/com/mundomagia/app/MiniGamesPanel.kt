package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

@Composable fun MiniGamesPanel(){
    var kind by remember{mutableStateOf(MiniGameKind.MEMORY)}
    var game by remember{mutableStateOf(MiniGame(kind))}
    var state by remember{mutableStateOf(game.state)}
    var reveal by remember{mutableStateOf(true)}
    var feedback by remember{mutableStateOf("Escolha um desafio.")}
    Text("Jogos de magia",style=MaterialTheme.typography.titleMedium)
    for(k in MiniGameKind.entries)FilterChip(selected=k==kind,onClick={kind=k;game=MiniGame(k);state=game.state;reveal=true;feedback="Novo jogo."},label={Text(if(k==MiniGameKind.MEMORY)"Memória" else "Quiz")})
    Text("Rodadas concluídas: "+state.correct+"/3")
    if(!state.finished){
        if(kind==MiniGameKind.MEMORY){
            if(reveal)Text("Memorize: "+game.sequence().mapNotNull{SpellBook.byId(it)?.name}.joinToString(" · "))
            OutlinedButton(enabled=!state.paused,onClick={reveal=!reveal;game.resetInput()}){Text(if(reveal)"Ocultar sequência e jogar" else "Rever sequência")}
        }else Text(listOf("Qual feitiço produz luz?","Qual feitiço restaura objetos?","Qual feitiço convoca objetos?")[state.round])
        val options=if(kind==MiniGameKind.MEMORY)listOf("lumos","nox","accio","reparo","protego","orchideous") else game.sequence().sorted()
        for(id in options)OutlinedButton(enabled=!state.paused&&(kind!=MiniGameKind.MEMORY||!reveal),onClick={
            val old=state.round;val ok=game.submit(id);state=game.state
            feedback=if(ok)"Resposta aceita." else "Tente novamente; nenhum ponto retirado."
            if(state.round!=old)reveal=true
        }){Text(SpellBook.byId(id)?.name?:id)}
    }else Text("Desafio completo!")
    OutlinedButton(onClick={game.pause(!state.paused);state=game.state}){Text(if(state.paused)"Retomar" else "Pausar")}
    Text(feedback)
}

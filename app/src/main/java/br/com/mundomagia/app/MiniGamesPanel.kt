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

@Composable fun MiniGamesPanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab,stopEpoch:Int,onStart:()->Unit,minimum:Double,gestureEnabled:Boolean,authority:ProtectedSessionAuthority){
    fun allowed(context:SecurityContext?)=context?.profileId==profile.id&&authority.decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY
    val scope=rememberCoroutineScope()
    var kind by remember{mutableStateOf(MiniGameKind.MEMORY)}
    var game by remember{mutableStateOf(MiniGame(kind))}
    var state by remember{mutableStateOf(game.state)}
    var records by remember{mutableStateOf<Map<MiniGameKind,MiniGameProgressRow>>(emptyMap())}
    var reveal by remember{mutableStateOf(true)}
    var ready by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    val feedbackNotice=remember{NoticeState("Carregando desafios.") };var feedback by feedbackNotice
    fun select(k:MiniGameKind){
        kind=k
        val row=records[k]
        game=MiniGame(k,row?.rounds?:0,row?.paused?:false)
        state=game.state
        reveal=true
    }
    suspend fun load(){
        val rows=checkNotNull(MiniGameProgressRepository.loadAuthorized(db,profile.id,authority,authority.securityContext()))
        records=rows.associateBy{MiniGameKind.valueOf(it.kind)}
        require(records.values.all{it.rounds in 0..3})
        require(records.keys.all{MiniGame.unlocked(it,records.mapValues{e->e.value.rounds})})
        select(kind)
        ready=true
    }
    LaunchedEffect(profile.id){try{load();feedback="Progresso local carregado."}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;feedback="Não foi possível carregar o progresso; dados preservados."}}
    fun persist(message:String, security:SecurityContext = authority.securityContext()){
        val row=MiniGameProgressRow(profile.id,kind.name,game.state.round,game.state.paused)
        val prior=records[kind];val next=game.state;val selected=kind
        if(!allowed(security)){ready=false;feedback="Contexto de jogo recusado; progresso salvo preservado.";return}
        busy=true
        scope.launch{
            try{
                check(MiniGameProgressRepository.persistAuthorized(db,profile.id,selected,prior,next,authority,security))
                check(allowed(security))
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
    MagicGuidance("Progresso por perfil. O desafio mestre desbloqueia ao concluir memória e quiz.")
    MMBROptionGrid(MiniGameKind.entries.toList()) { k ->
        val unlocked=MiniGame.unlocked(k,records.mapValues{it.value.rounds})
        val label=when(k){MiniGameKind.MEMORY->"Memória";MiniGameKind.SPELL_QUIZ->"Quiz";MiniGameKind.MASTER_QUIZ->"Desafio mestre"}
        FilterChip(selected=k==kind,onClick={onStart();select(k);feedback="Desafio selecionado."},enabled=ready&&!busy&&unlocked,label={Text(label+if(unlocked)"" else " (bloqueado)")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    MMBRSectionCard("Progresso do desafio") { MagicProgressTrack("Rodadas concluídas: "+state.correct+"/3",state.correct,3) }
    if(!state.finished){
        if(kind==MiniGameKind.MEMORY){
            if(reveal){
                val prompt="Memorize: "+game.sequence().mapNotNull{SpellBook.byId(it)?.name}.joinToString(" · ")
                Text(prompt)
                OutlinedButton(enabled=ready&&!busy&&speech.ttsReady,onClick={speech.speakText(prompt)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir sequência")}
            }
            OutlinedButton(enabled=ready&&!busy&&!state.paused,onClick={onStart();reveal=!reveal;game.resetInput()}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(if(reveal)"Ocultar sequência e jogar" else "Rever sequência")}
        }else{Text(game.question());OutlinedButton(enabled=ready&&!busy&&speech.ttsReady,onClick={speech.speakText(game.question())}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir pergunta")}}
        val options=if(kind==MiniGameKind.MEMORY)listOf("lumos","nox","accio","reparo","protego","aguamenti") else game.sequence().sorted()
        fun submit(id:String,security:SecurityContext){
            if(!allowed(security)||busy||!ready||state.paused||state.finished||(kind==MiniGameKind.MEMORY&&reveal)||id !in options)return
            val old=state.round
            val ok=game.submitAuthorized(id,profile.id,authority,security) ?: return
            val message=if(ok&&game.state.finished)"Desafio completo! Progresso salvo." else if(ok)"Resposta aceita." else "Tente novamente; nenhum ponto retirado."
            if(game.state.round!=old){reveal=true;persist(message,security)}else feedback=message
        }
        MMBROptionGrid((options).toList()) { id ->
            OutlinedButton(enabled=ready&&!busy&&!state.paused&&(kind!=MiniGameKind.MEMORY||!reveal),onClick={onStart();submit(id,authority.securityContext())}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(SpellBook.byId(id)?.name?:id)}
        }
        VirtualSpellInputPanel(profile.id,kind.name+":"+state.round,options.toSet(),gestureEnabled&&ready&&!busy&&!state.paused&&(kind!=MiniGameKind.MEMORY||!reveal),stopEpoch,onStart,minimum,authority,speech,::submit)
        OutlinedButton(enabled=ready&&!busy,onClick={onStart();if(!allowed(authority.securityContext()))return@OutlinedButton;game.pause(!state.paused);persist(if(game.state.paused)"Pausa salva." else "Desafio retomado.")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(if(state.paused)"Retomar" else "Pausar")}
    }else MMBRSectionCard("Desafio completo! Progresso salvo."){MagicAchievementSeal(true)}
    NoticeText(feedback,revision=feedbackNotice.revision,persistent=busy||feedback=="Carregando desafios.")
    if(!ready&&!busy&&feedback!="Carregando desafios.")MagicGuidance(feedback)
}

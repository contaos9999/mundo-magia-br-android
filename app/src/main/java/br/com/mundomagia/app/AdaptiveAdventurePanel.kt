package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable fun AdaptiveAdventurePanel(db:LocalDatabase,profile:ProfileRow,attempts:Int,onStart:()->Unit){
    var recommendation by remember(profile.id){mutableStateOf<PracticePlan?>(null)}
    LaunchedEffect(profile.id,attempts){
        recommendation=null
        try{recommendation=AdaptiveCoach.recommend(db.dao().recentPractice(profile.id).mapNotNull{r->LabGesture.entries.firstOrNull{it.id==r.gestureId}?.let{PracticeObservation(it,r.accepted)}})}
        catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    Text("Professor adaptativo",style=MaterialTheme.typography.titleMedium)
    Text(recommendation?.let{"Próximo treino sugerido: "+it.gesture.ptName()+". Acertos recentes: "+it.successes+"/"+it.sampleCount+"."} ?: "Histórico ainda indisponível.")
    Text("Recomendação baseada no histórico local; não modifica o classificador físico.")
    val quest=remember(profile.id){BranchingQuest()}
    var stage by remember(profile.id){mutableStateOf(quest.stage)}
    var paused by remember(profile.id){mutableStateOf(false)}
    var feedback by remember(profile.id){mutableStateOf("Aventura original: escolha seu caminho.")}
    fun choose(choice:String){onStart();feedback=if(quest.advance(choice))"Caminho atualizado." else "Resposta não aceita; tente novamente, sem perder progresso.";stage=quest.stage}
    Text("Aventura: o jardim e a ponte",style=MaterialTheme.typography.titleMedium)
    when(stage){
        QuestStage.ENTRY->Button(enabled=!paused,onClick={choose("start")}){Text("Iniciar aventura")}
        QuestStage.CHOICE->{Text("Escolha seu caminho.");Button(enabled=!paused,onClick={choose("bridge")}){Text("Ponte de papel")};Button(enabled=!paused,onClick={choose("garden")}){Text("Jardim imaginário")}}
        QuestStage.BRIDGE->{Text("A ponte de papel está rasgada. Escolha um feitiço de reparação.");Button(enabled=!paused,onClick={choose("reparo")}){Text("Reparo")};OutlinedButton(enabled=!paused,onClick={choose("nox")}){Text("Nox")}}
        QuestStage.GARDEN->{Text("O jardim precisa de flores. Escolha um feitiço fictício.");Button(enabled=!paused,onClick={choose("orchideous")}){Text("Orchideous")};OutlinedButton(enabled=!paused,onClick={choose("accio")}){Text("Accio")}}
        QuestStage.COMPLETE->Text("Aventura concluída nesta sessão.")
    }
    OutlinedButton(onClick={if(paused)quest.resume() else quest.pause();paused=quest.paused}){Text(if(paused)"Retomar aventura" else "Pausar aventura")}
    Text(feedback)
}

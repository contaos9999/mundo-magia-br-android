package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable fun AdaptiveAdventurePanel(db:LocalDatabase,profile:ProfileRow,attempts:Int,onStart:()->Unit,speech:LocalSpeechLab?=null){
    var recommendation by remember(profile.id){mutableStateOf<PracticePlan?>(null)}
    LaunchedEffect(profile.id,attempts){
        recommendation=null
        try{recommendation=AdaptiveCoach.recommend(db.dao().recentPractice(profile.id).mapNotNull{r->LabGesture.entries.firstOrNull{it.id==r.gestureId}?.let{PracticeObservation(it,r.accepted)}})}
        catch(e:CancellationException){throw e}catch(_:Exception){}
    }
    AccessibleSectionTitle("Professor adaptativo")
    MMBRSectionCard("Treino recomendado") { Text(recommendation?.let{"Próximo treino sugerido: "+it.gesture.ptName()+". Acertos recentes: "+it.successes+"/"+it.sampleCount+"."} ?: "Histórico ainda indisponível.") }
    recommendation?.let{
        val guidance=LocalTutor.guidance(it.gesture)
        MagicGuidance(guidance)
        if(speech!=null)OutlinedButton(enabled=speech.ttsReady,onClick={onStart();speech.speakText(guidance.take(500))}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ouvir orientação do professor")}
    }
    MagicGuidance("O professor escolheu este treino para você.",details="Recomendação baseada no histórico local; não modifica o classificador físico.")
}

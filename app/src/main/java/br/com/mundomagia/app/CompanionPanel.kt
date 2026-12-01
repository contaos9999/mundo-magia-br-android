package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable fun CompanionPanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab?=null,onStart:()->Unit={}){
    var progress by remember(profile.id){mutableStateOf<CompanionProgress?>(null)}
    var status by remember(profile.id){mutableStateOf("Carregando conquistas locais.")}
    var show by remember(profile.id){mutableStateOf(false)}
    LaunchedEffect(db,profile.id){
        try{
            db.dao().companionFacts(profile.id).collect{facts->
                progress=facts?.let(CompanionRewards::evaluate)
                status=if(progress==null)"Perfil indisponível." else "Progresso local atualizado."
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){progress=null;status="Conquistas indisponíveis; dados preservados."}
    }
    AccessibleSectionTitle("Aurora — companheira e conquistas")
    Text("Personagem original. Evolução baseada no progresso deste perfil, sem conta externa, compras ou transmissão de dados.")
    progress?.let{p->
        Text("Nível "+p.level+" · "+p.stage,style=MaterialTheme.typography.titleMedium)
        Text(p.message,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        if(speech!=null)OutlinedButton(enabled=speech.ttsReady,onClick={onStart();speech.speakText(("Nível "+p.level+". "+p.stage+". "+p.message).take(500))}){Text("Ouvir Aurora")}
        Text("Medalhas únicas: "+p.medals.size+"/"+CompanionRewards.catalog.size)
        LinearProgressIndicator(progress={p.medals.size.toFloat()/CompanionRewards.catalog.size})
        OutlinedButton(onClick={show=!show}){Text(if(show)"Ocultar medalhas" else "Ver medalhas")}
        if(show)for(m in CompanionRewards.catalog){
            Text((if(p.medals.any{it.id==m.id})"Conquistada: " else "Ainda não conquistada: ")+m.title)
            Text(m.description)
        }
    }
    Text(status)
}

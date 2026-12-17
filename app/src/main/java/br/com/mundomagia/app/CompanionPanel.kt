package br.com.mundomagia.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException

@Composable fun CompanionPanel(db:LocalDatabase,profile:ProfileRow,speech:LocalSpeechLab?=null,onStart:()->Unit={}){
    var progress by remember(profile.id){mutableStateOf<CompanionProgress?>(null)}
    val statusNotice=remember(profile.id){NoticeState("Carregando conquistas locais.") };var status by statusNotice
    var page by rememberSaveable(profile.id){mutableStateOf<String?>(null)}
    var medalFilter by rememberSaveable(profile.id){mutableStateOf("all")}
    LaunchedEffect(db,profile.id){
        try{
            db.dao().companionFacts(profile.id).collect{facts->
                progress=facts?.let(CompanionRewards::evaluate)
                status=if(progress==null)"Perfil indisponível." else "Progresso local atualizado."
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){progress=null;status="Conquistas indisponíveis; dados preservados."}
    }
    fun back(){onStart();page=null}
    BackHandler(enabled=page!=null){back()}
    val p=progress
    if(page==null){
        Text(if(p==null) "Aurora — sua companheira mágica" else "Aurora · Nível ${p.level} · ${p.stage}",style=MaterialTheme.typography.titleLarge)
        RestorationFeatureGrid(listOf(
            RestorationFeature("aurora","Minha companheira","companion"),
            RestorationFeature("progress","Evolução e nível","performance"),
            RestorationFeature("medals","Minhas conquistas","backup"),
            RestorationFeature("voice","Ouvir Aurora","personal_spells")
        )){next->onStart();page=next}
        if(progress==null)MagicGuidance(status)
    }else{
        OutlinedButton(onClick={back()},modifier=Modifier.fillMaxWidth()){Text("Voltar ao companheiro mágico")}
        if(p==null){MagicGuidance(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})}
        else when(page){
            "aurora"->{
                RestorationFeatureGrid(listOf(RestorationFeature("progress","Aurora · Nível ${p.level}","companion"))){next->onStart();page=next}
                AccessibleSectionTitle("Minha companheira")
                Text(p.stage,style=MaterialTheme.typography.titleMedium)
                MagicGuidance(p.message)
                MagicGuidance("Aurora evolui com as atividades deste perfil, sem compras ou conta externa.")
            }
            "progress"->{
                AccessibleSectionTitle("Evolução e nível")
                MMBRSectionCard("Nível atual") { Text("Nível ${p.level} · ${p.stage}",style=MaterialTheme.typography.titleLarge) }
                Text(p.message,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                Text("Medalhas da jornada: ${(p.medals+p.archivedMedals).distinctBy{it.id}.size}/${CompanionRewards.catalog.size}")
                LinearProgressIndicator(progress={(p.medals+p.archivedMedals).distinctBy{it.id}.size.toFloat()/CompanionRewards.catalog.size.coerceAtLeast(1)},modifier=Modifier.fillMaxWidth())
                MagicGuidance("O progresso é atualizado pelas atividades registradas neste perfil.")
                OutlinedButton(onClick={page="medals"}){Text("Ver conquistas")}
            }
            "medals"->{
                AccessibleSectionTitle("Minhas conquistas")
                Text("${(p.medals+p.archivedMedals).distinctBy{it.id}.size}/${CompanionRewards.catalog.size} medalhas da jornada")
                val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
                BoxWithConstraints(Modifier.fillMaxWidth()){
                    val columns=if(maxWidth<300.dp||scale>=1.35f)1 else 2
                    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(8.dp)){
                        listOf("all" to "Todas", "earned" to "Conquistadas", "pending" to "Pendentes", "history" to "Histórico").chunked(columns).forEach{pair->
                            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                                pair.forEach{(id,label)->FilterChip(selected=medalFilter==id,onClick={medalFilter=id},label={Text(label)},modifier=Modifier.weight(1f))}
                            }
                        }
                    }
                }
                val visible=CompanionRewards.catalog.filter{m->when(medalFilter){
                    "earned"->m in p.medals || m in p.archivedMedals
                    "pending"->m !in p.medals && m !in p.archivedMedals
                    "history"->m in p.archivedMedals && m !in p.medals
                    else->true
                }}
                if(visible.isEmpty())MagicGuidance("Nenhuma medalha nesta categoria. Explore as atividades para descobrir novas conquistas.")
                visible.forEach{m->
                    val label=when(m){in p.medals->"Conquistada";in p.archivedMedals->"Conquistada · duelo no histórico";else->"Ainda não conquistada"}
                    Card(Modifier.fillMaxWidth()){
                        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)){
                            Text(m.title,style=MaterialTheme.typography.titleMedium)
                            Text(label,style=MaterialTheme.typography.labelLarge)
                            Text(m.description)
                        }
                    }
                }
            }
            "voice"->{
                AccessibleSectionTitle("Ouvir Aurora")
                MagicGuidance(p.message)
                if(speech==null || !speech.ttsReady)MagicGuidance("Áudio indisponível. Confira as preferências e os recursos de voz do perfil.")
                Button(enabled=speech?.ttsReady==true,onClick={onStart();speech?.speakText(("Nível "+p.level+". "+p.stage+". "+p.message).take(500))}){Text("Ouvir mensagem")}
                OutlinedButton(onClick={onStart()}){Text("Parar reprodução")}
            }
        }
    }
}

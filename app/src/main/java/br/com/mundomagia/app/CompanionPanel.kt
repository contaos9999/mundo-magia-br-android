package br.com.mundomagia.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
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

/** Decorative original medal. The adjacent text reports the real earned/locked state. Static for reduced motion. */
@Composable internal fun MagicAchievementSeal(earned:Boolean){
    val gold=if(earned)Color(0xFFE9C579) else Color(0xFF95A3B8)
    val ink=Color(0xFF14243B)
    Canvas(Modifier.size(88.dp)){
        val r=size.minDimension*.28f
        val c=Offset(size.width*.5f,size.height*.39f)
        val ribbon=Path().apply{
            moveTo(c.x-r*.67f,c.y+r*.45f);lineTo(c.x-r*.87f,size.height*.95f)
            lineTo(c.x,size.height*.80f);lineTo(c.x+r*.87f,size.height*.95f)
            lineTo(c.x+r*.67f,c.y+r*.45f);close()
        }
        drawPath(ribbon,gold.copy(alpha=.48f))
        drawCircle(gold.copy(alpha=.16f),r*1.16f,c)
        drawCircle(ink,r,c)
        drawCircle(gold,r,c,style=Stroke(width=r*.12f))
        val star=Path().apply{
            for(i in 0 until 10){
                val angle=-Math.PI/2+i*Math.PI/5
                val radius=r*(if(i%2==0).76f else .34f)
                val x=c.x+(kotlin.math.cos(angle)*radius).toFloat()
                val y=c.y+(kotlin.math.sin(angle)*radius).toFloat()
                if(i==0)moveTo(x,y) else lineTo(x,y)
            }
            close()
        }
        if(earned)drawPath(star,gold) else drawPath(star,gold,style=Stroke(width=r*.09f))
    }
}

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
    if(p==null&&status!="Carregando conquistas locais.")NoticeText(status,revision=statusNotice.revision)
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
                MagicGuidance("Brinque e veja a Aurora crescer!",details="Aurora evolui com as atividades deste perfil, sem compras ou conta externa.")
            }
            "progress"->{
                AccessibleSectionTitle("Evolução e nível")
                MMBRSectionCard("Nível atual") { Text("Nível ${p.level} · ${p.stage}",style=MaterialTheme.typography.titleLarge) }
                MagicGuidance(p.message,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                Text("Medalhas da jornada: ${(p.medals+p.archivedMedals).distinctBy{it.id}.size}/${CompanionRewards.catalog.size}")
                LinearProgressIndicator(progress={(p.medals+p.archivedMedals).distinctBy{it.id}.size.toFloat()/CompanionRewards.catalog.size.coerceAtLeast(1)},modifier=Modifier.fillMaxWidth())
                MagicGuidance("Cada brincadeira conta para a Aurora.")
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
                if(visible.isEmpty())MagicGuidance("Ainda não há medalhas aqui. Vamos brincar para ganhar?")
                visible.forEach{m->
                    val label=when(m){in p.medals->"Conquistada";in p.archivedMedals->"Conquistada · duelo no histórico";else->"Ainda não conquistada"}
                    MMBRSectionCard(m.title){
                        Column(Modifier.fillMaxWidth(),horizontalAlignment=Alignment.CenterHorizontally,
                            verticalArrangement=Arrangement.spacedBy(8.dp)){
                            MagicAchievementSeal(m in p.medals || m in p.archivedMedals)
                            Text(label,style=MaterialTheme.typography.labelLarge)
                            Text(m.description)
                        }
                    }
                }
            }
            "voice"->{
                AccessibleSectionTitle("Ouvir Aurora")
                MagicGuidance(p.message)
                if(speech==null || !speech.ttsReady)MagicGuidance("A voz está desligada.",details="Áudio indisponível. Confira as preferências e os recursos de voz do perfil.")
                Button(enabled=speech?.ttsReady==true,onClick={onStart();speech?.speakText(("Nível "+p.level+". "+p.stage+". "+p.message).take(500))}){Text("Ouvir mensagem")}
                OutlinedButton(onClick={onStart()}){Text("Parar reprodução")}
            }
        }
    }
}

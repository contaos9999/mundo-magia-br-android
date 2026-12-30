package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.style.TextAlign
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
    var searching by rememberSaveable(profile.id){mutableStateOf(false)}
    var medalFilter by rememberSaveable(profile.id){mutableStateOf("all")}
    LaunchedEffect(db,profile.id){
        try{
            db.dao().companionFacts(profile.id).collect{facts->
                progress=facts?.let(CompanionRewards::evaluate)
                status=if(progress==null)"Perfil indisponível." else "Progresso local atualizado."
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){progress=null;status="Conquistas indisponíveis; dados preservados."}
    }
    val p=progress
    if(p==null){
        if(status!="Carregando conquistas locais.")NoticeText(status,revision=statusNotice.revision)
        MagicGuidance(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
        return
    }
    AccessibleSectionTitle("Aurora")
    AuroraScene(p)
    val won=(p.medals+p.archivedMedals).distinctBy{it.id}.size
    MagicProgressTrack("Nível ${p.level} · ${p.stage}",won,CompanionRewards.catalog.size)
    MagicGuidance("Brinque e a Aurora cresce!",details="Aurora evolui com as atividades deste perfil, sem compras ou conta externa. Cada duas medalhas valem um nível.")
    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        Button(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=speech?.ttsReady==true,onClick={onStart();speech?.speakText(("Nível "+p.level+". "+p.stage+". "+p.message).take(500))}){Text("Ouvir a Aurora")}
        if(speech?.speaking==true)OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),onClick={onStart()}){Text("Parar")}
    }
    if(speech==null||!speech.ttsReady)MagicGuidance("A voz está desligada.",details="Áudio indisponível. Confira as preferências e os recursos de voz do perfil.")
    AccessibleSectionTitle("Estante de medalhas")
    Text("$won de ${CompanionRewards.catalog.size} medalhas",Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
    MagicGuidance("Toque em uma medalha para ver como ganhar.")
    val visible=CompanionRewards.catalog.filter{m->when(if(searching)medalFilter else "all"){
        "earned"->m in p.medals || m in p.archivedMedals
        "pending"->m !in p.medals && m !in p.archivedMedals
        "history"->m in p.archivedMedals && m !in p.medals
        else->true
    }}
    MedalShelf(p,visible)
    if(visible.isEmpty())MagicGuidance("Ainda não há medalhas aqui. Vamos brincar para ganhar?")
    TextButton(onClick={searching=!searching;medalFilter="all"},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(searching)"Mostrar a estante toda" else "Separar as medalhas")}
    if(searching)MMBROptionGrid(listOf("all" to "Todas","earned" to "Já ganhei","pending" to "Faltam","history" to "Duelos antigos")){(id,label)->
        FilterChip(selected=medalFilter==id,onClick={medalFilter=id},label={Text(label)})
    }
}

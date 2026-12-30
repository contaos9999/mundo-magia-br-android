package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.DuelOutcome

/** Presentation only. Never predicts victory, authorizes a command or assigns points. */
internal fun magicDuelOutcome(outcome:DuelOutcome?,first:String="Jogador 1",second:String="Jogador 2"):String? =
    when(outcome){ DuelOutcome.FIRST_WINS->"$first venceu";DuelOutcome.SECOND_WINS->"$second venceu";DuelOutcome.DRAW->"Empate";null->null }

internal fun magicRemoteOutcome(outcome:String?,first:String="Jogador 1",second:String="Jogador 2"):String? = when(outcome){
    "FIRST_WINS"->magicDuelOutcome(DuelOutcome.FIRST_WINS,first,second)
    "SECOND_WINS"->magicDuelOutcome(DuelOutcome.SECOND_WINS,first,second)
    "DRAW"->magicDuelOutcome(DuelOutcome.DRAW,first,second)
    null->null
    else->"Resultado indisponível"
}
internal fun magicTvOutcome(result:Int):String? = when(result){
    1->magicDuelOutcome(DuelOutcome.FIRST_WINS)
    2->magicDuelOutcome(DuelOutcome.SECOND_WINS)
    3->magicDuelOutcome(DuelOutcome.DRAW)
    0->null
    else->"Resultado indisponível"
}

@Composable internal fun MagicProgressTrack(label:String,value:Int,total:Int,color:Color=Color(0xFFE2C17F)){
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(5.dp)){
        Text(label,style=MaterialTheme.typography.bodyMedium)
        if(total>0&&value in 0..total)LinearProgressIndicator(
            progress={value.toFloat()/total.toFloat()},modifier=Modifier.fillMaxWidth().height(8.dp),
            color=color,trackColor=Color(0xFF283C55))
    }
}
@Composable private fun MagicFighterSigil(shield:Boolean?,color:Color){
    Canvas(Modifier.size(50.dp)){
        val r=size.minDimension*.38f
        drawCircle(color.copy(alpha=.14f),r*1.22f)
        drawCircle(color,r,style=Stroke(width=r*.09f))
        val path=Path().apply{
            if(shield==true){
                moveTo(center.x-r*.56f,center.y-r*.52f);lineTo(center.x+r*.56f,center.y-r*.52f)
                lineTo(center.x+r*.38f,center.y+r*.25f);lineTo(center.x,center.y+r*.66f)
                lineTo(center.x-r*.38f,center.y+r*.25f);close()
            }else{
                moveTo(center.x,center.y-r*.65f);lineTo(center.x+r*.52f,center.y)
                lineTo(center.x,center.y+r*.65f);lineTo(center.x-r*.52f,center.y);close()
            }
        }
        drawPath(path,color,style=Stroke(width=r*.12f))
    }
}
@Composable private fun MagicFighter(label:String,life:Int,shield:Boolean?,accent:Color){
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=Color(0xFF14243B),
        border=BorderStroke(1.dp,accent.copy(alpha=.6f))){
        Row(Modifier.padding(12.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            MagicFighterSigil(shield,accent)
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)){
                MagicProgressTrack("$label: $life de vida"+if(shield==true)" (escudo)" else "",life,100,accent)
                if(shield!=null)Text(if(shield)"Escudo ativo" else "Escudo inativo",style=MaterialTheme.typography.labelMedium)
            }
        }
    }
}
@Composable internal fun MagicArenaBoard(first:String,life1:Int,shield1:Boolean?,second:String,life2:Int,shield2:Boolean?,turn:Int,outcome:String?,turnLabel:String){
    MMBRSectionCard("Placar da arena"){
        MagicFighter(first,life1,shield1,Color(0xFFE2C17F))
        MagicFighter(second,life2,shield2,Color(0xFFA9D6FA))
        if(outcome==null)Text("Turno $turn · $turnLabel",style=MaterialTheme.typography.titleMedium)
        else Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=Color(0xFF26354B),
            border=BorderStroke(1.dp,Color(0xFFE2C17F))){
            Column(Modifier.fillMaxWidth().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally){
                // A result emblem is neutral: it does not imply both players won, nor a saved ranking.
                MagicFighterSigil(null,Color(0xFFE2C17F))
                Text(outcome,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
            }
        }
    }
}
@Composable internal fun MagicVirtualDeviceBoard(light:Boolean,brightness:Int?,tv:Boolean){
    MMBRSectionCard("Estado virtual dos dispositivos"){
        MMBROptionGrid(listOf(true,false)){isLight->
            val on=if(isLight)light else tv
            val c=if(on)Color(0xFFE2C17F) else Color(0xFF9CA9BA)
            Canvas(Modifier.fillMaxWidth().height(78.dp)){
                val w=size.width;val h=size.height
                if(isLight){
                    if(on)drawCircle(c.copy(alpha=.18f),h*.47f,center)
                    drawCircle(c,h*.25f,Offset(center.x,h*.35f),style=Stroke(3.dp.toPx()))
                    drawLine(c,Offset(center.x-h*.15f,h*.64f),Offset(center.x+h*.15f,h*.64f),strokeWidth=3.dp.toPx())
                    drawLine(c,Offset(center.x-h*.09f,h*.74f),Offset(center.x+h*.09f,h*.74f),strokeWidth=3.dp.toPx())
                }else{
                    val left=Offset(w*.15f,h*.14f);val sz=Size(w*.7f,h*.62f)
                    if(on)drawRect(c.copy(alpha=.2f),left,sz)
                    drawRect(c,left,sz,style=Stroke(3.dp.toPx()))
                    drawLine(c,Offset(w*.4f,h*.86f),Offset(w*.6f,h*.86f),strokeWidth=3.dp.toPx())
                }
            }
            Text((if(isLight)"Lâmpada virtual " else "TV virtual ")+(if(on)"ligada" else "desligada"))
            if(isLight&&brightness!=null)MagicProgressTrack("Brilho: $brightness%",brightness,100)
        }
    }
}

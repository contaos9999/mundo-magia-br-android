package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.PersonalEffect
import kotlin.math.*

/** The same drawing in the result, in the workshop and on the cards. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.personalEffectDrawing(effect:PersonalEffect,center:Offset,r:Float){
    val gold=Color(0xFFE2C17F)
    when(effect){
        PersonalEffect.STAR->{val path=Path();for(i in 0..9){val a=i*PI/5-PI/2;val rr=if(i%2==0)r else r*.42f;val x=center.x+(cos(a)*rr).toFloat();val y=center.y+(sin(a)*rr).toFloat();if(i==0)path.moveTo(x,y)else path.lineTo(x,y)};path.close();drawPath(path,gold);drawPath(path,Color.White.copy(alpha=.5f),style=Stroke(1.dp.toPx()))}
        PersonalEffect.SHIELD->{val shield=Path().apply{moveTo(center.x-r*.75f,center.y-r*.8f);lineTo(center.x+r*.75f,center.y-r*.8f);lineTo(center.x+r*.62f,center.y+r*.25f);lineTo(center.x,center.y+r);lineTo(center.x-r*.62f,center.y+r*.25f);close()};drawPath(shield,Color(0xFF9CD5FF).copy(alpha=.25f));drawPath(shield,Color(0xFF9CD5FF),style=Stroke(3.dp.toPx()))}
        PersonalEffect.FLOWER->{for(i in 0..5){val a=i*PI/3;drawCircle(Color(0xFFF3A9CA).copy(alpha=.85f),r*.45f,Offset(center.x+(cos(a)*r*.65f).toFloat(),center.y+(sin(a)*r*.65f).toFloat()))};drawCircle(gold,r*.28f,center)}
    }
}

/** Purely local visual demonstration; never dispatches effects or asserts physical recognition. */
@Composable internal fun MagicPersonalEffectPreview(effect:PersonalEffect){
    val desc=when(effect){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"}
    MMBRSectionCard("Efeito do encantamento"){
        Canvas(Modifier.fillMaxWidth().height(152.dp).background(Brush.radialGradient(listOf(Color(0xFF263C5B),Color(0xFF091426))),RoundedCornerShape(12.dp)).semantics{contentDescription=desc}){
            val r=size.minDimension*.29f
            val gold=Color(0xFFE2C17F)
            drawCircle(gold.copy(alpha=.32f),r*1.38f,center,style=Stroke(1.dp.toPx()))
            drawCircle(gold.copy(alpha=.22f),r*1.18f,center,style=Stroke(1.dp.toPx()))
            for(i in 0..11){val a=i*PI/6;drawCircle(gold.copy(alpha=.75f),1.8.dp.toPx(),Offset(center.x+(cos(a)*r*1.38f).toFloat(),center.y+(sin(a)*r*1.38f).toFloat()))}
            personalEffectDrawing(effect,center,r)
        }
        Text(desc,style=MaterialTheme.typography.titleMedium,color=Color(0xFFF5D99B))
        Text("Demonstração virtual deste feitiço. Nenhum dispositivo foi acionado.",style=MaterialTheme.typography.bodyMedium)
    }
}

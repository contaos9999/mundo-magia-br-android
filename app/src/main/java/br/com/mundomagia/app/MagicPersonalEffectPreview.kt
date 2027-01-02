package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.PersonalEffect
import kotlin.math.*

/** The same drawing in the result, in the workshop and on the cards. */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.personalEffectDrawing(effect:PersonalEffect,center:Offset,r:Float){
    objectArt(when(effect){PersonalEffect.STAR->R.drawable.obj_star_gold;PersonalEffect.SHIELD->R.drawable.obj_e_shield;PersonalEffect.FLOWER->R.drawable.obj_e_flowers},center,r*2f)
}

/** Purely local visual demonstration; never dispatches effects or asserts physical recognition. */
@Composable internal fun MagicPersonalEffectPreview(effect:PersonalEffect){
    val desc=when(effect){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"}
    MMBRSectionCard("Efeito do encantamento"){
        Canvas(Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp)).background(Brush.radialGradient(listOf(Color(0xFF263C5B),Color(0xFF091426))),RoundedCornerShape(12.dp)).semantics{contentDescription=desc}){
            val r=size.minDimension*.29f
            backdrop(R.drawable.workshop_table)
            objectGlow(center,r*2.1f,.75f)
            floatingDust(.4f,18,Color(0xFFFFD27E))
            personalEffectDrawing(effect,center,r)
        }
        Text(desc,style=MaterialTheme.typography.titleMedium,color=Color(0xFFF5D99B))
        Text("Demonstração virtual deste feitiço. Nenhum dispositivo foi acionado.",style=MaterialTheme.typography.bodyMedium)
    }
}

package br.com.mundomagia.app
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlin.math.*

@Composable fun LocalVisualPanel(onStart:()->Unit){
    var effect by remember{mutableStateOf<LocalVisualEffect?>(null)}
    val mode=VisualFallback.choose(VisualMode.AUGMENTED,arReady=false,cameraAuthorized=false)
    val colors=MaterialTheme.colorScheme
    Text("V5.0 — experiências visuais 2D",style=MaterialTheme.typography.titleLarge)
    Text("Modo "+if(mode==VisualMode.TWO_DIMENSIONAL)"2D local, sem câmera ou realidade aumentada." else "AR")
    for(e in LocalVisualEffect.entries)OutlinedButton(onClick={onStart();effect=e}){
        Text(when(e){LocalVisualEffect.LIGHT->"Luz imaginária";LocalVisualEffect.SHIELD->"Escudo imaginário";LocalVisualEffect.FLOWERS->"Flores imaginárias"})
    }
    val description=when(effect){LocalVisualEffect.LIGHT->"Círculos de luz";LocalVisualEffect.SHIELD->"Escudo circular";LocalVisualEffect.FLOWERS->"Flores geométricas";null->"Nenhum efeito"}
    Canvas(Modifier.fillMaxWidth().height(180.dp).background(colors.surfaceVariant).semantics{contentDescription=description}){
        val r=size.minDimension*0.3f
        when(effect){
            LocalVisualEffect.LIGHT->{for(i in 1..5)drawCircle(colors.primary.copy(alpha=0.15f+i*0.14f),r*(6-i)/5,center)}
            LocalVisualEffect.SHIELD->{drawCircle(colors.tertiary.copy(alpha=0.25f),r,center);drawCircle(colors.tertiary,r,center,style=Stroke(5.dp.toPx()));drawCircle(colors.primary,r*0.65f,center,style=Stroke(2.dp.toPx()))}
            LocalVisualEffect.FLOWERS->{for(i in 0..7){val a=i*PI/4;drawCircle(colors.secondary,r*0.36f,Offset(center.x+(cos(a)*r*0.65).toFloat(),center.y+(sin(a)*r*0.65).toFloat()))};drawCircle(colors.primary,r*0.28f,center)}
            null->Unit
        }
    }
    Text(description)
    OutlinedButton(onClick={effect=null}){Text("Limpar efeito visual")}
    Text("Arte geométrica original, estática e com alternativa textual. Não representa realidade aumentada nem efeito físico.")
}

package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*

/** Static, reduced-motion compatible local sigil, not an authorization or an effect on a device.
 * The unique ordered sequence plus canonical label differentiates variants without color alone. */
@Composable internal fun CanonicalSpellVisualFeedback(id:String){
    val record=CanonicalSpell62.find(id)?:return
    val policy=CanonicalSpellPolicy.find(id)?:return
    val color=MaterialTheme.colorScheme.primary
    val secondary=MaterialTheme.colorScheme.secondary
    val seq=record.steps
    Column(Modifier.fillMaxWidth().testTag("canonical-feedback-"+id)){
        MMBRSectionCard("Resultado do reconhecimento") { Text("Identificação virtual: "+record.spell.name,style=MaterialTheme.typography.titleMedium) }
        MagicGuidance(policy.visualFeedback)
        if(policy.restrictedFiction){
            MagicGuidance("Este feitiço é só da história.",details="Somente identificação e estudo fictício. Nenhum efeito perigoso ou residencial.")
            return@Column
        }
        Canvas(Modifier.fillMaxWidth().height(116.dp).semantics{
            contentDescription="Selo virtual de "+record.spell.name+": "+seq.joinToString(" → "){it.ptName()}
        }){
            val radius=size.minDimension*.24f
            val center=Offset(size.width/2,size.height*.3f)
            val sw=3.dp.toPx()
            fun line(a:Offset,b:Offset)=drawLine(color,a,b,strokeWidth=sw)
            fun shape(vararg coords:Float){
                require(coords.size>=6&&coords.size%2==0)
                val path=Path().apply{
                    moveTo(center.x+coords[0]*radius,center.y+coords[1]*radius)
                    for(i in 2 until coords.size step 2)lineTo(center.x+coords[i]*radius,center.y+coords[i+1]*radius)
                    close()
                }
                drawPath(path,color,style=Stroke(sw))
            }
            when(policy.category){
                CanonicalSpellCategory.LIGHT->{drawCircle(color,radius*.55f,center,style=Stroke(sw));for(i in 0..7){
                    val angle=i*Math.PI/4;val v=Offset(kotlin.math.cos(angle).toFloat(),kotlin.math.sin(angle).toFloat())
                    line(center+v*radius*.75f,center+v*radius*1.15f)}}
                CanonicalSpellCategory.SUMMONING->{drawCircle(color,radius,center,style=Stroke(sw));drawCircle(color,radius*.4f,center)}
                CanonicalSpellCategory.MOVEMENT->shape(-1f,.4f,-.3f,.4f,-.3f,-.5f,.6f,-.5f,.6f,-1f,1.1f,0f,.6f,1f,.6f,.5f,-1f,.5f)
                CanonicalSpellCategory.PROTECTION->shape(-1f,-.8f,1f,-.8f,.8f,.4f,0f,1f,-.8f,.4f)
                CanonicalSpellCategory.RESTORATION->{line(center-Offset(radius,0f),center+Offset(radius,0f));line(center-Offset(0f,radius),center+Offset(0f,radius));drawCircle(color,radius,center,style=Stroke(sw))}
                CanonicalSpellCategory.ELEMENTAL->shape(0f,-1.2f,.85f,.2f,.65f,.9f,-.65f,.9f,-.85f,.2f)
                CanonicalSpellCategory.TRANSFORMATION->{drawCircle(color,radius,center,style=Stroke(sw));shape(0f,-.65f,.65f,0f,0f,.65f,-.65f,0f)}
                CanonicalSpellCategory.ACCESS->shape(-1f,1f,-1f,-1f,.7f,-1f,.7f,1f,-.1f,.5f,-.1f,-.5f,-1f,-1f)
                CanonicalSpellCategory.REVELATION->{shape(-1.2f,0f,0f,-.8f,1.2f,0f,0f,.8f);drawCircle(color,radius*.3f,center)}
                CanonicalSpellCategory.SIGNAL->{for(i in 1..3)drawCircle(color,radius*i/3,center,style=Stroke(sw))}
                CanonicalSpellCategory.DISRUPTION->shape(-1f,-.6f,-.2f,-.6f,0f,-1f,.2f,-.6f,1f,-.6f,.4f,0f,1f,.6f,.2f,.6f,0f,1f,-.2f,.6f,-1f,.6f,-.4f,0f)
            }
            val cellWidth=size.width/(seq.size+1)
            seq.forEachIndexed{i,gesture->
                val c=Offset(cellWidth*(i+1),size.height*.77f)
                val rr=size.minDimension*.15f
                drawCircle(secondary.copy(alpha=.13f),rr*1.25f,c)
                val trace=TrajectoryRecognizer.fixture(gesture,"visual",1000).points
                val minX=trace.minOf{it.x};val maxX=trace.maxOf{it.x}
                val minY=trace.minOf{it.y};val maxY=trace.maxOf{it.y}
                val scale=(rr*1.6f/maxOf(maxX-minX,maxY-minY,.01).toFloat())
                fun at(p:Point)=Offset(c.x+(p.x-(minX+maxX)/2).toFloat()*scale,c.y-(p.y-(minY+maxY)/2).toFloat()*scale)
                val path=Path().apply{val p=at(trace.first());moveTo(p.x,p.y);trace.drop(1).forEach{val v=at(it);lineTo(v.x,v.y)}}
                drawPath(path,secondary,style=Stroke(sw));drawCircle(secondary,sw,at(trace.first()))
            }
        }
    }
}

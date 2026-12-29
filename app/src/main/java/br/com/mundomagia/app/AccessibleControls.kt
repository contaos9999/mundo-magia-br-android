package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp

@Composable fun AccessibleSectionTitle(label:String,large:Boolean=true){
    Row(Modifier.fillMaxWidth(),horizontalArrangement=androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp,Alignment.CenterHorizontally),verticalAlignment=Alignment.CenterVertically){
        Canvas(Modifier.size(18.dp)){
            val c=Color(0xFFE7C77F);val w=size.width;val h=size.height
            drawLine(c,Offset(w*.5f,h*.08f),Offset(w*.5f,h*.92f),strokeWidth=w*.12f)
            drawLine(c,Offset(w*.08f,h*.5f),Offset(w*.92f,h*.5f),strokeWidth=w*.12f)
        }
        Text(label,textAlign=androidx.compose.ui.text.style.TextAlign.Center,modifier=Modifier.weight(1f,fill=false).semantics{heading()},color=Color(0xFFF5D99B),style=if(large)MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium)
    }
}
/** Compact, always reachable stop. No confirmation, PIN or delayed action. */
@Composable fun AccessibleEmergencyStop(onStop:()->Unit){
    IconButton(
        onClick=onStop,
        modifier=Modifier.size(48.dp).semantics{contentDescription="Parada de emergência"}
    ){
        Canvas(Modifier.size(28.dp)){
            val diameter=size.minDimension
            drawCircle(Color(0xFFD43D48),radius=diameter/2f)
            val side=diameter*.38f
            drawRect(
                color=Color.White,
                topLeft=Offset(center.x-side/2f,center.y-side/2f),
                size=Size(side,side)
            )
        }
    }
}

// One labeled target instead of an unlabeled control and a separate text node.
@Composable fun AccessibleCheckbox(label:String,checked:Boolean,enabled:Boolean,onChange:(Boolean)->Unit,
    modifier:Modifier=Modifier){
    Row(modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(
        value=checked,enabled=enabled,role=Role.Checkbox,onValueChange=onChange),
        verticalAlignment=Alignment.CenterVertically){
        Checkbox(checked=checked,onCheckedChange=null,enabled=enabled)
        Text(label)
    }
}
@Composable fun AccessibleRadio(label:String,selected:Boolean,enabled:Boolean,onSelect:()->Unit,
    modifier:Modifier=Modifier){
    Row(modifier.fillMaxWidth().heightIn(min=48.dp).selectable(
        selected=selected,enabled=enabled,role=Role.RadioButton,onClick=onSelect),
        verticalAlignment=Alignment.CenterVertically){
        RadioButton(selected=selected,onClick=null,enabled=enabled)
        Text(label)
    }
}

/** M38 -> M06: explicit, versioned accessible presentation requirements. */
internal data class AccessibleUI(val schemaVersion:Int=1,val minimumTargetDp:Int=48,val headings:Boolean=true){
    fun compatible()=schemaVersion==1&&minimumTargetDp==48&&headings
}
@Composable internal fun AccessibleCatalogueContent(delivery:AccessibleUI?,content:@Composable (Dp)->Unit){
    if(delivery?.compatible()!=true){
        MagicGuidance("Catálogo acessível indisponível ou incompatível.")
    }else content(delivery.minimumTargetDp.dp)
}

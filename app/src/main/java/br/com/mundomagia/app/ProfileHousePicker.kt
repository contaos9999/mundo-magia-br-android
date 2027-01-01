package br.com.mundomagia.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign

internal data class HouseOption(val id:String,val label:String,val crest:String)
internal val houseOptions=listOf(
    HouseOption("gryffindor","Grifinória","mmbr_house_gryffindor"),
    HouseOption("hufflepuff","Lufa-Lufa","mmbr_house_hufflepuff"),
    HouseOption("ravenclaw","Corvinal","mmbr_house_ravenclaw"),
    HouseOption("slytherin","Sonserina","mmbr_house_slytherin"),
)
internal fun validProfileHouse(id:String)=id.isEmpty()||houseOptions.any{it.id==id}

@Composable internal fun ProfileHousePicker(selected:String,enabled:Boolean,onSelect:(String)->Unit){
    val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()){
    val columns=if(maxWidth<300.dp||scale>=1.35f)1 else 2
    Column(Modifier.fillMaxWidth().selectableGroup(),verticalArrangement=Arrangement.spacedBy(10.dp)){
        houseOptions.chunked(columns).forEach{pair->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)){
                pair.forEach{house->
                    val checked=selected==house.id
                    Surface(modifier=Modifier.weight(1f).selectable(selected=checked,enabled=enabled,role=Role.RadioButton,onClick={onSelect(house.id)}),
                        shape=RoundedCornerShape(12.dp),color=if(checked)Color(0xFF30304A)else Color(0xFF111B30),
                        border=BorderStroke(if(checked)2.dp else 1.dp,if(checked)Color(0xFFFFD78A)else Color(0xFF675637))){
                        Column(Modifier.fillMaxWidth().padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally){
                            Image(restorationHousePainter(house.crest),contentDescription=null,modifier=Modifier.size(76.dp))
                            Text(house.label,color=Color.White,textAlign=TextAlign.Center)
                            if(checked) Text("Selecionada",color=Color(0xFFFFD78A),style=MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
    }
}


/** The original crests exist only in the complete private package, so this build cannot name them at compile time.
 * They are flat drawings: the phone sculpts them. Without them, the shields made for this application are used. */
@android.annotation.SuppressLint("DiscouragedApi")
@androidx.compose.runtime.Composable
internal fun restorationHousePainter(
    name: String
): androidx.compose.ui.graphics.painter.Painter {
    val context =
        androidx.compose.ui.platform.LocalContext.current

    val resources = androidx.compose.ui.platform.LocalResources.current
    val resourceId =
        androidx.compose.runtime.remember(resources, name) {
            resources.getIdentifier(
                name,
                "drawable",
                context.packageName
            )
        }

    if (resourceId != 0) {
        return sculptedCrest(resourceId)
    }

    return androidx.compose.ui.res.painterResource(
        when (name) {
            "mmbr_house_gryffindor" -> R.drawable.crest_gryffindor
            "mmbr_house_hufflepuff" -> R.drawable.crest_hufflepuff
            "mmbr_house_ravenclaw" -> R.drawable.crest_ravenclaw
            "mmbr_house_slytherin" -> R.drawable.crest_slytherin
            else -> R.drawable.obj_shield
        }
    )
}

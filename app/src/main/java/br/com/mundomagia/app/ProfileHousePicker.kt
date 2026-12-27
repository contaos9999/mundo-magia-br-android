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

private data class HouseOption(val id:String,val label:String,val crest:String)
private val houseOptions=listOf(
    HouseOption("gryffindor","Grifinória","mmbr_house_gryffindor"),
    HouseOption("hufflepuff","Lufa-Lufa","mmbr_house_hufflepuff"),
    HouseOption("ravenclaw","Corvinal","mmbr_house_ravenclaw"),
    HouseOption("slytherin","Sonserina","mmbr_house_slytherin"),
)
internal fun validProfileHouse(id:String)=id.isEmpty()||houseOptions.any{it.id==id}

@Composable internal fun ProfileHouseIdentity(nickname:String?,house:String){
    val option=houseOptions.firstOrNull{it.id==house}
    Column(Modifier.fillMaxWidth().padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){
        if(option!=null) Image(restorationHousePainter(option.crest),contentDescription=option.label,modifier=Modifier.size(100.dp))
        else Text("Sua jornada começa aqui",style=MaterialTheme.typography.titleMedium)
        if(nickname!=null) Text(nickname,style=MaterialTheme.typography.headlineSmall)
        if(option!=null) Text(option.label,color=Color(0xFFFFD78A))
    }
}
@Composable internal fun ProfileHousePicker(selected:String,enabled:Boolean,onSelect:(String)->Unit){
    Text("Escolha sua casa",style=MaterialTheme.typography.titleLarge)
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


@androidx.compose.runtime.Composable
private fun restorationHousePainter(
    name: String
): androidx.compose.ui.graphics.painter.Painter {
    val context =
        androidx.compose.ui.platform.LocalContext.current

    val resourceId =
        androidx.compose.runtime.remember(context, name) {
            context.resources.getIdentifier(
                name,
                "drawable",
                context.packageName
            )
        }

    if (resourceId != 0) {
        return androidx.compose.ui.res.painterResource(
            resourceId
        )
    }

    val color = when (name) {
        "mmbr_house_gryffindor" -> 0xFF921F32
        "mmbr_house_hufflepuff" -> 0xFFC89B32
        "mmbr_house_ravenclaw" -> 0xFF244A83
        "mmbr_house_slytherin" -> 0xFF24634A
        else -> 0xFF273448
    }

    return androidx.compose.runtime.remember(color) {
        object : androidx.compose.ui.graphics.painter.Painter() {
            override val intrinsicSize =
                androidx.compose.ui.geometry.Size(120f, 140f)

            override fun androidx.compose.ui.graphics.drawscope.DrawScope.onDraw() {
                val w = size.width
                val h = size.height
                val shield = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * .12f, h * .08f)
                    lineTo(w * .88f, h * .08f)
                    lineTo(w * .84f, h * .60f)
                    quadraticBezierTo(
                        w * .80f, h * .80f,
                        w * .50f, h * .94f
                    )
                    quadraticBezierTo(
                        w * .20f, h * .80f,
                        w * .16f, h * .60f
                    )
                    close()
                }

                drawPath(
                    shield,
                    androidx.compose.ui.graphics.Color(color)
                )

                drawPath(
                    shield,
                    androidx.compose.ui.graphics.Color(0xFFD4AF65),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(
                        width = w * .025f
                    )
                )
            }
        }
    }
}

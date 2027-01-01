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


/** The original crests exist only in the complete private package, so this build cannot name them at compile time. */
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

    return androidx.compose.runtime.remember(name) {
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
                    quadraticTo(
                        w * .80f, h * .80f,
                        w * .50f, h * .94f
                    )
                    quadraticTo(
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
                houseEmblem(name.removePrefix("mmbr_house_"), androidx.compose.ui.geometry.Offset(w * .5f, h * .45f), w * .24f)
            }
        }
    }
}

/** The same original emblem that hangs on the banners of the castle: flame, sun, star and leaf. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.houseEmblem(house: String, at: androidx.compose.ui.geometry.Offset, reach: Float) {
    val gold = Color(0xFFF2D89D)
    fun shape(vararg points: Float) = drawPath(androidx.compose.ui.graphics.Path().apply {
        points.toList().chunked(2).forEachIndexed { i, (x, y) -> if (i == 0) moveTo(at.x + x * reach, at.y + y * reach) else lineTo(at.x + x * reach, at.y + y * reach) }
        close()
    }, gold)
    when (house) {
        "gryffindor" -> shape(.1f, -1f, .3f, -.45f, .55f, -.65f, .75f, .1f, .5f, .7f, 0f, .95f, -.5f, .7f, -.75f, .1f, -.6f, -.4f, -.35f, -.2f)
        "ravenclaw" -> star(at, reach, gold)
        "slytherin" -> { shape(0f, -1f, .4f, -.65f, .68f, -.1f, .5f, .4f, 0f, .68f, -.5f, .4f, -.68f, -.1f, -.4f, -.65f)
            drawLine(gold, at.copy(y = at.y + reach * .6f), at.copy(y = at.y + reach), reach * .12f)
            drawLine(Color(0xFF24634A), at.copy(y = at.y - reach * .6f), at.copy(y = at.y + reach * .68f), reach * .07f) }
        "hufflepuff" -> { drawCircle(gold, reach * .52f, at)
            repeat(12) { i ->
                val turn = i * Math.PI.toFloat() / 6f
                fun ray(far: Float, a: Float) = androidx.compose.ui.geometry.Offset(at.x + kotlin.math.cos(a) * far * reach, at.y + kotlin.math.sin(a) * far * reach)
                val tip = ray(1f, turn); val left = ray(.62f, turn - .17f); val right = ray(.62f, turn + .17f)
                drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(tip.x, tip.y); lineTo(left.x, left.y); lineTo(right.x, right.y); close() }, gold)
            } }
    }
}

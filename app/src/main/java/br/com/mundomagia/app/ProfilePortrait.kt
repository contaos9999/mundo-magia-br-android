package br.com.mundomagia.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

private val Gold = Color(0xFFFFD27E)

internal fun houseColor(house: String) = when (house) {
    "gryffindor" -> Color(0xFF921F32)
    "hufflepuff" -> Color(0xFFB98A24)
    "ravenclaw" -> Color(0xFF244A83)
    "slytherin" -> Color(0xFF24634A)
    else -> Color(0xFF33446B)
}

private fun portraitHall(house: String) = when (house) {
    "gryffindor" -> R.drawable.portrait_gryffindor
    "hufflepuff" -> R.drawable.portrait_hufflepuff
    "ravenclaw" -> R.drawable.portrait_ravenclaw
    "slytherin" -> R.drawable.portrait_slytherin
    else -> R.drawable.portrait_castle
}
/** In the picture: the gold medallion and the flames of the candles. */
private const val MEDALLION = .480f
private val flames = listOf(Offset(.229f, .78f), Offset(.268f, .834f), Offset(.732f, .776f), Offset(.770f, .805f))

/** The wizard's picture: a niche in the wall with the banners of the house, candles that flicker and the crest that breathes. */
@Composable
internal fun ProfilePortrait(nickname: String?, house: String) {
    val option = houseOptions.firstOrNull { it.id == house }
    val motion = LocalMagicMotion.current
    val turn = scenePhase(motion, 24_000, still = .1f)
    val breath by scenePhase(motion, 3_200, RepeatMode.Reverse)
    val hall = castlePicture(portraitHall(house))
    val shape = RoundedCornerShape(20.dp)
    val tall = 290.dp
    Box(Modifier.fillMaxWidth().height(tall).clip(shape).background(Brush.verticalGradient(listOf(Color(0xFF0B1636), houseColor(house), Color(0xFF0A1226)))).border(2.dp, Color(0xFFB89A58), shape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            if (hall != null) {
                coverArt(hall)
                val frame = pictureFrame(size, Size(hall.width.toFloat(), hall.height.toFloat()))
                flames.forEachIndexed { i, flame ->
                    val flicker = .5f + .3f * sin((turn.value * (53 + i * 9) + i * .37f) * 2f * PI.toFloat()) + .2f * sin((turn.value * (89 + i * 7)) * 2f * PI.toFloat())
                    objectGlow(Offset(frame.left + frame.width * flame.x, frame.top + frame.height * flame.y), frame.height * (.10f + .03f * flicker), .25f + .35f * flicker, Color(0xFFFF9A3D))
                }
            }
            val heart = Offset(size.width / 2f, size.height * MEDALLION)
            objectGlow(heart, size.height * .30f, .14f + .22f * breath, Gold)
            floatingDust((turn.value * 3f) % 1f, 16)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6070D1C)), size.height * .70f, size.height))
        }
        val crest = 142.dp
        val lift = Modifier.align(Alignment.TopCenter).padding(top = tall * MEDALLION - crest / 2).size(crest).graphicsLayer {
            scaleX = .97f + .05f * breath; scaleY = scaleX; rotationZ = (breath - .5f) * 3f; rotationY = (breath - .5f) * 22f; cameraDistance = 9f * density
        }
        if (option != null) Image(restorationHousePainter(option.crest), contentDescription = option.label, modifier = lift)
        else PictureTile(AdventurePicture.OWL, lift, moving = true)
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(nickname ?: "Sua jornada começa aqui", style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center)
            if (option != null) Text(option.label, style = MaterialTheme.typography.titleMedium, color = Gold)
        }
    }
}

/** A small crest for whoever is choosing who will play. */
@Composable
internal fun ProfileCrest(house: String, modifier: Modifier) {
    val option = houseOptions.firstOrNull { it.id == house }
    if (option == null) PictureTile(AdventurePicture.OWL, modifier)
    else Image(restorationHousePainter(option.crest), contentDescription = null, modifier = modifier)
}

/** As in a mirror: the wand is on the side of the hand that holds it. */
@Composable
internal fun WandHandPicture(left: Boolean, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current, 2_600, RepeatMode.Reverse, still = .5f)
    Canvas(modifier.clearAndSetSemantics { }) {
        // The picture is cut at the waist: its lower edge stays on the edge of the card.
        val side = size.height * 1.02f
        val at = Offset(center.x, size.height - side / 2f)
        objectArt(R.drawable.obj_wand_hand, at, side / OBJECT_FRAME, mirrored = !left)
        objectGlow(at + Offset((if (left) -1f else 1f) * side * .135f, -side * .425f), side * .16f, .3f + .5f * phase.value)
    }
}

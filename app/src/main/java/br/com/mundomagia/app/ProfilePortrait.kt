package br.com.mundomagia.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val Gold = Color(0xFFFFD27E)

internal fun houseColor(house: String) = when (house) {
    "gryffindor" -> Color(0xFF921F32)
    "hufflepuff" -> Color(0xFFB98A24)
    "ravenclaw" -> Color(0xFF244A83)
    "slytherin" -> Color(0xFF24634A)
    else -> Color(0xFF33446B)
}

/** The wizard's picture: banners of the house move, light turns behind the crest and the crest breathes. */
@Composable
internal fun ProfilePortrait(nickname: String?, house: String) {
    val option = houseOptions.firstOrNull { it.id == house }
    val motion = LocalMagicMotion.current
    val turn = scenePhase(motion, 24_000, still = .1f)
    val breath by scenePhase(motion, 3_200, RepeatMode.Reverse)
    val color = houseColor(house)
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().height(290.dp).clip(shape).border(2.dp, Color(0xFFB89A58), shape), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), color.copy(alpha = .55f), Color(0xFF0A1226))))
            val heart = Offset(size.width / 2f, size.height * .42f)
            repeat(12) { i ->
                val a = (i / 12f + turn.value) * 2f * PI.toFloat()
                val reach = size.width * .7f
                drawPath(Path().apply {
                    moveTo(heart.x, heart.y)
                    lineTo(heart.x + cos(a - .09f) * reach, heart.y + sin(a - .09f) * reach)
                    lineTo(heart.x + cos(a + .09f) * reach, heart.y + sin(a + .09f) * reach)
                    close()
                }, Gold.copy(alpha = .07f))
            }
            drawCircle(Brush.radialGradient(listOf(Gold.copy(alpha = .22f + .2f * breath), Color.Transparent), heart, size.height * .5f), size.height * .5f, heart)
            banner(size.width * .12f, color, breath); banner(size.width * .88f, color, 1f - breath)
            floatingDust((turn.value * 3f) % 1f, 16)
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6070D1C)), size.height * .68f, size.height))
        }
        val lift = Modifier.align(Alignment.TopCenter).padding(top = 30.dp).size(170.dp).graphicsLayer {
            scaleX = .97f + .05f * breath; scaleY = scaleX; rotationZ = (breath - .5f) * 3f
        }
        if (option != null) Image(restorationHousePainter(option.crest), contentDescription = option.label, modifier = lift)
        else PictureTile(AdventurePicture.OWL, lift, moving = true)
        Column(Modifier.align(Alignment.BottomCenter).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(nickname ?: "Sua jornada começa aqui", style = MaterialTheme.typography.headlineSmall, color = Color.White, textAlign = TextAlign.Center)
            if (option != null) Text(option.label, style = MaterialTheme.typography.titleMedium, color = Gold)
        }
    }
}

private fun DrawScope.banner(x: Float, color: Color, wave: Float) {
    val w = size.width * .13f
    val h = size.height * .56f
    val sway = (wave - .5f) * w * .35f
    val cloth = Path().apply {
        moveTo(x - w / 2, 0f); lineTo(x + w / 2, 0f)
        quadraticTo(x + w / 2 - sway, h * .5f, x + w / 2 + sway, h)
        lineTo(x + sway, h * .84f); lineTo(x - w / 2 + sway, h)
        quadraticTo(x - w / 2 - sway, h * .5f, x - w / 2, 0f)
        close()
    }
    drawPath(cloth, color)
    drawPath(cloth, Brush.horizontalGradient(listOf(Color(0x55000000), Color(0x22FFFFFF), Color(0x44000000)), x - w / 2, x + w / 2))
    star(Offset(x + sway * .5f, h * .42f), w * .24f, Gold)
    drawLine(Color(0xFFB89A58), Offset(x - w * .7f, 2.dp.toPx()), Offset(x + w * .7f, 2.dp.toPx()), 4.dp.toPx(), StrokeCap.Round)
}

/** A small crest for whoever is choosing who will play. */
@Composable
internal fun ProfileCrest(house: String, modifier: Modifier) {
    val option = houseOptions.firstOrNull { it.id == house }
    if (option == null) PictureTile(AdventurePicture.OWL, modifier)
    else Image(restorationHousePainter(option.crest), contentDescription = null, modifier = modifier)
}

/** The wand leans to the side of the hand that holds it. */
@Composable
internal fun WandHandPicture(left: Boolean, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current, 2_600, RepeatMode.Reverse, still = .5f)
    Canvas(modifier.clearAndSetSemantics { }) {
        val side = if (left) -1f else 1f
        val hand = Offset(size.width / 2f + side * size.height * .26f, size.height * .74f)
        val tip = Offset(size.width / 2f - side * size.height * (.18f + .06f * phase.value), size.height * .24f)
        drawLine(Color(0xFFA9713F), hand, tip, 6.dp.toPx(), StrokeCap.Round)
        drawLine(Color(0xFF6E4526), hand, hand + (tip - hand) * .3f, 9.dp.toPx(), StrokeCap.Round)
        val skin = Color(0xFFE8B991)
        val grip = hand + (tip - hand) * .12f
        drawOval(skin, Offset(grip.x - 15.dp.toPx(), grip.y - 11.dp.toPx()), Size(30.dp.toPx(), 22.dp.toPx()))
        repeat(3) { i -> drawLine(Color(0xFFC08F68), Offset(grip.x - 8.dp.toPx(), grip.y + (i - 1) * 5.dp.toPx()), Offset(grip.x + 8.dp.toPx(), grip.y + (i - 1) * 5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round) }
        drawCircle(Gold.copy(alpha = .2f + .25f * phase.value), 18.dp.toPx(), tip)
        star(tip, 8.dp.toPx(), Gold)
    }
}

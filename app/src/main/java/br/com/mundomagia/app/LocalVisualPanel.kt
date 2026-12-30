package br.com.mundomagia.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.LocalVisualEffect
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val HuntGold = Color(0xFFFFD27E)

internal fun effectName(effect: LocalVisualEffect) = when (effect) {
    LocalVisualEffect.LIGHT -> "Luz"
    LocalVisualEffect.SHIELD -> "Escudo"
    LocalVisualEffect.FLOWERS -> "Flores"
}

/** The same drawing in the hunt and over the camera. */
internal fun DrawScope.effectDrawing(effect: LocalVisualEffect, c: Offset, r: Float, phase: Float) {
    val pulse = .5f + .5f * sin(phase * 2 * PI.toFloat())
    when (effect) {
        LocalVisualEffect.LIGHT -> {
            repeat(4) { i -> drawCircle(HuntGold.copy(alpha = .1f + .06f * i + .06f * pulse), r * (1f - i * .2f), c) }
            repeat(8) { i ->
                val a = i * PI.toFloat() / 4 + phase * PI.toFloat() / 4
                val way = Offset(cos(a), sin(a))
                drawLine(HuntGold, c + way * (r * .55f), c + way * (r * (.78f + .16f * pulse)), r * .07f)
            }
            star(c, r * .42f, Color(0xFFFFF4C9))
        }
        LocalVisualEffect.SHIELD -> {
            val blue = Color(0xFF7DB8FF)
            drawCircle(blue.copy(alpha = .2f + .12f * pulse), r, c)
            drawCircle(blue, r, c, style = Stroke(r * .08f))
            drawCircle(HuntGold, r * (.62f + .06f * pulse), c, style = Stroke(r * .05f))
            star(c, r * .34f, HuntGold)
        }
        LocalVisualEffect.FLOWERS -> listOf(Triple(0f, -.4f, Color(0xFFFF9EBB)), Triple(-.5f, .32f, HuntGold), Triple(.5f, .32f, Color(0xFFB79BFF))).forEachIndexed { k, (x, y, color) ->
            val at = c + Offset(x * r, y * r)
            repeat(6) { i ->
                val a = i * PI.toFloat() / 3 + phase * PI.toFloat() / 3 * (if (k % 2 == 0) 1 else -1)
                drawCircle(color, r * (.17f + .02f * pulse), at + Offset(cos(a), sin(a)) * (r * .24f))
            }
            drawCircle(Color(0xFFFFF4C9), r * .15f, at)
        }
    }
}

@Composable
internal fun EffectPicture(effect: LocalVisualEffect, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current, 3_600)
    Canvas(modifier.clearAndSetSemantics { }) { effectDrawing(effect, center, size.minDimension * .44f, phase.value) }
}

/** Places where a symbol may hide, as fractions of the scene. */
internal enum class HidingPlace(val label: String, val x: Float, val y: Float) {
    CLOUD("a nuvem", .22f, .17f), TREE("a árvore", .8f, .36f), BUSH("o arbusto", .18f, .57f),
    CHEST("o baú", .5f, .5f), ROCK("a pedra", .78f, .8f), MUSHROOM("o cogumelo", .36f, .84f)
}

/** Every round uses other places; the same round always hides them alike. */
internal fun hiddenSymbols(round: Int): Map<HidingPlace, LocalVisualEffect> {
    val places = HidingPlace.entries
    val steps = listOf(0, 2, 3)
    return LocalVisualEffect.entries.associateBy { places[Math.floorMod(round + steps[(it.ordinal + round) % 3], places.size)] }
}

/** A hunt in the enchanted wood. No camera, wand, network or equipment. */
@Composable
internal fun LocalVisualPanel(onStart: () -> Unit) {
    val motion = LocalMagicMotion.current
    var round by rememberSaveable { mutableIntStateOf(0) }
    var opened by rememberSaveable { mutableIntStateOf(0) }
    var said by rememberSaveable { mutableStateOf("") }
    val prize = remember { NoticeState("") }
    var prizeText by prize
    val hidden = remember(round) { hiddenSymbols(round) }
    val found = hidden.filterKeys { opened and (1 shl it.ordinal) != 0 }.values.toSet()
    val done = found.size == hidden.size
    val phase = scenePhase(motion, 4_000)
    val shape = RoundedCornerShape(18.dp)
    MagicGuidance("Ache três símbolos escondidos.", details = "Brincadeira na própria tela, sem câmera e sem equipamento. Os símbolos ficam nos lugares que brilham.")
    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape)) {
        val wide = maxWidth
        val tall = maxHeight
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) { wood(phase.value) }
        HidingPlace.entries.forEach { place ->
            val open = opened and (1 shl place.ordinal) != 0
            val symbol = hidden[place]
            val side = 92.dp
            val what = when {
                !open -> "Olhar " + place.label
                symbol != null -> effectName(symbol) + " em " + place.label
                else -> "Nada em " + place.label
            }
            Canvas(Modifier.offset(wide * place.x - side / 2, tall * place.y - side / 2).size(side)
                .clickable(enabled = !open && !done, role = Role.Button) {
                    onStart()
                    opened = opened or (1 shl place.ordinal)
                    said = if (symbol == null) "Aqui não tem nada. Procure o brilho!" else "Você achou: " + effectName(symbol) + "!"
                    if (symbol != null && found.size + 1 == hidden.size) prizeText = "Nova conquista: você achou os três símbolos!"
                }.semantics { contentDescription = what }) {
                if (open && symbol != null) effectDrawing(symbol, center, size.minDimension * .46f, phase.value)
                else {
                    if (symbol != null) {
                        val glow = .5f + .5f * sin((phase.value * 2 + place.ordinal * .3f) * 2 * PI.toFloat())
                        drawCircle(HuntGold.copy(alpha = .12f + .22f * glow), size.minDimension * .5f, center)
                        star(center + Offset(size.width * .34f, -size.height * .34f), size.minDimension * (.07f + .05f * glow), HuntGold)
                    }
                    hidingPlace(place, open)
                }
            }
        }
    }
    GestureHint(said.ifEmpty { null })
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        LocalVisualEffect.entries.forEach { effect ->
            Column(Modifier.weight(1f).alpha(if (effect in found) 1f else .35f), horizontalAlignment = Alignment.CenterHorizontally) {
                EffectPicture(effect, Modifier.size(64.dp))
                Text(effectName(effect), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            }
        }
    }
    Text("${found.size} de ${hidden.size} símbolos", Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    if (done) {
        MagicAchievementSeal(true)
        Button(onClick = { onStart(); round++; opened = 0; said = ""; prizeText = "" }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            shape = MMBRControlShape, colors = MMBRPrimaryColors()) { Text("Procurar de novo") }
    }
    NoticeText(prizeText, revision = prize.revision)
}

private fun DrawScope.wood(phase: Float) {
    drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), Color(0xFF263A72), Color(0xFF1C3B3A))))
    drawCircle(Color(0xFFFFF4C9).copy(alpha = .12f), size.width * .12f, Offset(size.width * .58f, size.height * .15f))
    drawCircle(Color(0xFFFFF4C9), size.width * .065f, Offset(size.width * .58f, size.height * .15f))
    repeat(7) { i ->
        val x = size.width * (i * .17f)
        val h = size.height * (.24f + (i * 37 % 11) / 90f)
        val foot = size.height * .56f
        drawPath(androidx.compose.ui.graphics.Path().apply { moveTo(x, foot - h); lineTo(x + size.width * .11f, foot); lineTo(x - size.width * .11f, foot); close() }, Color(0xFF16304A))
    }
    drawOval(Color(0xFF1F4A3C), Offset(-size.width * .2f, size.height * .46f), Size(size.width * 1.4f, size.height * .9f))
    drawOval(Color(0xFF2A5C45), Offset(-size.width * .1f, size.height * .66f), Size(size.width * 1.2f, size.height * .7f))
    floatingDust(phase, 16, HuntGold)
}

private fun DrawScope.hidingPlace(place: HidingPlace, open: Boolean) {
    val p = Pen(this, center, size.minDimension / 100f)
    val wood = Color(0xFFA9713F)
    val dark = Color(0xFF6E4526)
    when (place) {
        HidingPlace.CLOUD -> {
            val c = Color(0xFFD9E4F7).copy(alpha = if (open) .45f else 1f)
            p.dot(c, -20f, 4f, 17f); p.dot(c, 2f, -6f, 22f); p.dot(c, 24f, 5f, 15f); p.box(c, -22f, 4f, 48f, 16f)
        }
        HidingPlace.TREE -> {
            p.box(dark, -8f, 0f, 16f, 46f)
            listOf(-18f to -12f, 18f to -12f, 0f to -28f, 0f to -6f).forEach { (x, y) -> p.dot(Color(0xFF3F8C5A), x, y, 21f) }
            p.oval(if (open) Color(0xFF1B120B) else Color(0xFF3B2414), 0f, 18f, 11f, 16f)
        }
        HidingPlace.BUSH -> {
            val c = Color(0xFF58A86B)
            val gap = if (open) 9f else 0f
            p.dot(c, -20f - gap, 12f, 20f); p.dot(c, 20f + gap, 12f, 20f); if (!open) p.dot(c, 0f, 0f, 22f); p.dot(Color(0xFFD9606A), -18f - gap, 6f, 4f); p.dot(Color(0xFFD9606A), 22f + gap, 10f, 4f)
        }
        HidingPlace.CHEST -> {
            p.box(wood, -32f, 0f, 64f, 32f); p.box(HuntGold, -32f, 0f, 64f, 5f)
            if (open) { p.box(Color(0xFF1B120B), -30f, -6f, 60f, 6f); p.shape(dark, -32f, -8f, 32f, -8f, 26f, -34f, -26f, -34f) }
            else { p.shape(dark, -32f, 0f, 32f, 0f, 26f, -20f, -26f, -20f); p.box(HuntGold, -6f, -4f, 12f, 14f) }
        }
        HidingPlace.ROCK -> {
            val lift = if (open) -12f else 0f
            if (open) p.oval(Color(0xFF14243B), 0f, 32f, 60f, 12f)
            p.shape(Color(0xFF8C97B8), -36f, 30f + lift, -26f, -4f + lift, -2f, -18f + lift, 26f, -6f + lift, 37f, 30f + lift)
            p.shape(Color(0xFFB3BDD8), -26f, -4f + lift, -2f, -18f + lift, 8f, -4f + lift, -10f, 6f + lift)
        }
        HidingPlace.MUSHROOM -> {
            val tilt = if (open) 10f else 0f
            p.box(Color(0xFFF3E3BC), -9f, 2f, 18f, 32f)
            p.shape(Color(0xFFD9606A), -36f, 4f + tilt, -24f, -20f + tilt / 2, 0f, -30f, 24f, -20f - tilt / 2, 36f, 4f - tilt)
            p.dot(Color.White, -14f, -10f + tilt / 3, 5f); p.dot(Color.White, 6f, -19f, 5f); p.dot(Color.White, 20f, -6f - tilt / 3, 4f)
        }
    }
}

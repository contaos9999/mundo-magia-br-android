package br.com.mundomagia.app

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.LocalVisualEffect
import kotlin.math.PI
import kotlin.math.sin

private val HuntGold = Color(0xFFFFD27E)

internal fun effectName(effect: LocalVisualEffect) = when (effect) {
    LocalVisualEffect.LIGHT -> "Luz"
    LocalVisualEffect.SHIELD -> "Escudo"
    LocalVisualEffect.FLOWERS -> "Flores"
}

/** The same drawing in the hunt and over the camera. */
internal fun DrawScope.effectDrawing(effect: LocalVisualEffect, c: Offset, r: Float, phase: Float) {
    val wave = sin(phase * 2 * PI.toFloat())
    objectGlow(c, r * (1.15f + .1f * wave), .32f + .14f * wave, when (effect) {
        LocalVisualEffect.LIGHT -> Color(0xFFFFC766)
        LocalVisualEffect.SHIELD -> Color(0xFF7DB8FF)
        LocalVisualEffect.FLOWERS -> Color(0xFFFF9EBB)
    })
    objectArt(when (effect) {
        LocalVisualEffect.LIGHT -> R.drawable.obj_lantern
        LocalVisualEffect.SHIELD -> R.drawable.obj_e_shield
        LocalVisualEffect.FLOWERS -> R.drawable.obj_e_flowers
    }, c, r * (1.96f + .06f * wave), turn = if (effect == LocalVisualEffect.LIGHT) phase * 30f else wave * 3f)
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
    val clearing = castlePicture(R.drawable.hunt_clearing)
    val shape = RoundedCornerShape(18.dp)
    MagicGuidance("Ache três símbolos escondidos.", details = "Brincadeira na própria tela, sem câmera e sem equipamento. Os símbolos ficam nos lugares que brilham.")
    BoxWithConstraints(Modifier.fillMaxWidth().height(360.dp).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape)) {
        val wide = maxWidth
        val tall = maxHeight
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            if (clearing != null) coverArt(clearing) else drawRect(Color(0xFF12283A))
            floatingDust(phase.value, 16, HuntGold)
        }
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
                        objectGlow(center, size.minDimension * .62f, .30f + .40f * glow)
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
            shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Procurar de novo") }
    }
    NoticeText(prizeText, revision = prize.revision, persistent = true)
}

/** Closed, the place keeps its secret; open, it is clearly empty. */
private fun DrawScope.hidingPlace(place: HidingPlace, open: Boolean) {
    val (closed, opened, ground) = when (place) {
        HidingPlace.CLOUD -> Triple(R.drawable.obj_hide_cloud, R.drawable.obj_hide_cloud_open, 0f)
        HidingPlace.TREE -> Triple(R.drawable.obj_hide_tree, R.drawable.obj_hide_tree, .48f)
        HidingPlace.BUSH -> Triple(R.drawable.obj_hide_bush, R.drawable.obj_hide_bush_open, .27f)
        HidingPlace.CHEST -> Triple(R.drawable.obj_hide_chest, R.drawable.obj_hide_chest_open, .32f)
        HidingPlace.ROCK -> Triple(R.drawable.obj_hide_rock, R.drawable.obj_hide_rock_open, .35f)
        HidingPlace.MUSHROOM -> Triple(R.drawable.obj_hide_mushroom, R.drawable.obj_hide_mushroom_open, .46f)
    }
    val span = size.minDimension
    if (ground > 0f) objectShadow(center + Offset(0f, span * ground), span * .85f)
    objectArt(if (open) opened else closed, center, span)
}

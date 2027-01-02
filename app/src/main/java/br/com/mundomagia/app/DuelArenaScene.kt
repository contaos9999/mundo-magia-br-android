package br.com.mundomagia.app

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.DuelMove
import br.com.mundomagia.domain.DuelRival
import br.com.mundomagia.domain.DuelState
import br.com.mundomagia.domain.LabGesture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** The drawing that plays each move. Three movements that do not resemble one another. */
internal val duelGestures = linkedMapOf(
    DuelMove.ATTACK to LabGesture.RIGHT, DuelMove.DEFEND to LabGesture.CIRCLE, DuelMove.REST to LabGesture.UP)

internal fun duelMoveName(move: DuelMove) = when (move) {
    DuelMove.ATTACK -> "Ataque"; DuelMove.DEFEND -> "Escudo"; DuelMove.REST -> "Cura" }

internal fun duelMoveStory(name: String, move: DuelMove) = when (move) {
    DuelMove.ATTACK -> "$name atacou."; DuelMove.DEFEND -> "$name fez um escudo."; DuelMove.REST -> "$name recuperou vida." }

/** A move already accepted by the rules, only to be shown. */
internal data class DuelCue(val turn: Int, val first: Boolean, val move: DuelMove)

private val FirstColor = Color(0xFFE2C17F)
private val SecondColor = Color(0xFFA9D6FA)
private val HealColor = Color(0xFF8FE3A8)

/** Presentation only: life, shield and result always come from [state]. */
@Composable
internal fun DuelArenaScene(state: DuelState, first: String, second: String, cues: List<DuelCue>, outcome: String?, turnLabel: String, motion: Boolean, rival: DuelRival? = null) {
    MagicSceneHold()
    val progress = remember { Animatable(0f) }
    LaunchedEffect(cues, motion) {
        if (cues.isEmpty() || !motion) progress.snapTo(cues.size.toFloat())
        else { progress.snapTo(0f); progress.animateTo(cues.size.toFloat(), tween(950 * cues.size, easing = LinearEasing)) }
    }
    val shape = RoundedCornerShape(18.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        listOf(Triple(first, state.first, FirstColor), Triple(second, state.second, SecondColor)).forEach { (name, fighter, color) ->
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = color)
                MagicProgressTrack("${fighter.life} de vida" + if (fighter.shield) ", com escudo" else "", fighter.life, 100, color)
            }
        }
    }
    val context = LocalContext.current
    val art by produceState<DuelArt?>(duelArt) { if (value == null) value = withContext(Dispatchers.IO) { readDuelArt(context.applicationContext) }.also { duelArt = it } }
    val face = rival?.let { castlePicture(rivalPicture(it)) }
    val life = scenePhase(motion, 24_000, still = .2f)
    val fallen = listOf(state.first, state.second).map { fighter ->
        animateFloatAsState(if (fighter.life == 0) 1f else 0f, if (motion) tween(900, delayMillis = if (fighter.life == 0) 950 * (cues.size - 1).coerceAtLeast(0) + 600 else 0) else snap(), label = "fall")
    }
    Canvas(Modifier.widthIn(max = 460.dp).fillMaxWidth().aspectRatio(ArenaShape).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape).testTag("duel-arena").clearAndSetSemantics { }) {
        val at = progress.value
        val index = at.toInt()
        val playing = if (motion && at < cues.size) cues.getOrNull(index) else null
        val part = at - index
        drawRect(Color(0xFF0B1636))
        art?.let { drawImage(it.hall, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()), filterQuality = FilterQuality.Medium) }
        arenaLights(life.value, if (playing?.move == DuelMove.ATTACK && part > .7f) 1f - (part - .7f) / .3f else 0f)
        // A shield raised now only appears when its move is played.
        val pending = if (motion) cues.drop(index) else emptyList()
        fun shielded(isFirst: Boolean, final: Boolean) =
            if (pending.any { it.first == isFirst && it.move == DuelMove.DEFEND }) false else final
        fun pose(isFirst: Boolean) = when {
            playing?.move != DuelMove.ATTACK -> 0f
            playing.first == isFirst -> if (part < .35f) sin(part / .35f * PI.toFloat()) else 0f
            part > .7f -> -sin((part - .7f) / .3f * PI.toFloat())
            else -> 0f
        }
        // Who is farther from us is drawn first.
        fighter(if (face != null) DuelSprite(face, RivalFrom, RivalShape) else art?.rival.takeIf { rival == null }, Rival, pose(false), fallen[1].value, life.value + .37f)
        if (shielded(false, state.second.shield)) bubble(Rival, SecondColor, 1f, life.value)
        fighter(art?.hero, Hero, pose(true), fallen[0].value, life.value)
        if (shielded(true, state.first.shield)) bubble(Hero, FirstColor, 1f, life.value)
        playing?.let { cue ->
            val from = if (cue.first) Hero else Rival
            val to = if (cue.first) Rival else Hero
            val color = if (cue.first) FirstColor else SecondColor
            when (cue.move) {
                DuelMove.ATTACK -> bolt(spot(from.wand), spot(to.heart), color, part)
                DuelMove.DEFEND -> bubble(from, color, part, life.value)
                DuelMove.REST -> repeat(18) { i ->
                    val rise = (part + i / 18f) % 1f
                    val a = i * 2.4f + part * 5f
                    drawCircle(HealColor.copy(alpha = 1f - rise), (2 + i % 3).dp.toPx(), spot(Offset(from.feet.x + cos(a) * from.reach * .7f, from.feet.y - rise * from.tall)))
                }
            }
        }
        if (outcome != null && motion) floatingDust(life.value * 4f % 1f, 30)
    }
    val story = cues.joinToString(" ") { duelMoveStory(if (it.first) first else second, it.move) }
    // Always one line here: the drawing area below must not move after the first turn.
    Text(story.ifEmpty { "A arena está pronta." }, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center)
    if (outcome == null) Text(turnLabel, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    else Text(outcome, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = FirstColor, textAlign = TextAlign.Center)
}

/** Where each wizard stands, in parts of the picture. The first is seen from behind, near us; the second faces us. */
private class Stand(val feet: Offset, val heart: Offset, val wand: Offset, val tall: Float, val reach: Float, val side: Float)
private const val ArenaShape = 1.25f
private val Hero = Stand(Offset(0.290f, 0.894f), Offset(0.290f, 0.624f), Offset(.3706f, .5280f), 0.543f, 0.128f, 1f)
private val Rival = Stand(Offset(0.573f, 0.718f), Offset(0.573f, 0.588f), Offset(.5400f, .4910f), 0.274f, 0.085f, -1f)

/** A wizard cut from the scene and the place it came from. */
private class DuelSprite(val image: ImageBitmap, val from: Offset, val shape: Size)
private val RivalFrom = Offset(0.5225f, 0.4807f)
private val RivalShape = Size(0.1175f, 0.2568f)

internal fun rivalPicture(rival: DuelRival) = when (rival) {
    DuelRival.BALANCED -> R.drawable.duel_rival
    DuelRival.FIRE -> R.drawable.duel_rival_fire
    DuelRival.STONE -> R.drawable.duel_rival_stone
    DuelRival.MOON -> R.drawable.duel_rival_moon
    DuelRival.STORM -> R.drawable.duel_rival_storm
}

/** The face of the rival, as in a film poster. */
@Composable
internal fun RivalPortrait(rival: DuelRival, modifier: Modifier) {
    val picture = when (rival) {
        DuelRival.FIRE -> castlePicture(R.drawable.rival_fire)
        DuelRival.STONE -> castlePicture(R.drawable.rival_stone)
        DuelRival.MOON -> castlePicture(R.drawable.rival_moon)
        DuelRival.STORM -> castlePicture(R.drawable.rival_storm)
        DuelRival.BALANCED -> castlePicture(R.drawable.rival_balanced)
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF0B0E26)).clearAndSetSemantics { }) {
        if (picture != null) Image(picture, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
    }
}

private class DuelArt(val hall: ImageBitmap, val hero: DuelSprite, val rival: DuelSprite)
private var duelArt: DuelArt? = null
private fun readDuelArt(context: Context): DuelArt {
    fun read(id: Int) = BitmapFactory.decodeResource(context.resources, id, BitmapFactory.Options().apply { inScaled = false }).asImageBitmap()
    return DuelArt(read(R.drawable.duel_arena), DuelSprite(read(R.drawable.duel_hero), Offset(0.2108f, 0.5151f), Size(0.1625f, 0.3932f)), DuelSprite(read(R.drawable.duel_rival), RivalFrom, RivalShape))
}

private fun DrawScope.spot(at: Offset) = Offset(size.width * at.x, size.height * at.y)

/** [move] above zero leans towards the other wizard, below zero is the blow received. */
private fun DrawScope.fighter(sprite: DuelSprite?, stand: Stand, move: Float, fall: Float, phase: Float) {
    val feet = spot(stand.feet)
    val wide = size.width * stand.reach
    drawOval(Color.Black.copy(alpha = .45f), Offset(feet.x - wide * .7f, feet.y - wide * .16f), Size(wide * 1.4f, wide * .32f))
    if (sprite == null) return
    val breath = sin(phase * 12f * PI.toFloat()) * .006f * (1f - fall)
    withTransform({
        translate(wide * .22f * move * stand.side, size.height * .05f * fall)
        rotate(4f * move * stand.side - 16f * fall * stand.side, feet)
        scale(1f, 1f + breath - .30f * fall, feet)
    }) {
        drawImage(sprite.image, dstOffset = IntOffset((sprite.from.x * size.width).roundToInt(), (sprite.from.y * size.height).roundToInt()),
            dstSize = IntSize((sprite.shape.width * size.width).roundToInt(), (sprite.shape.height * size.height).roundToInt()),
            alpha = 1f - .35f * fall, filterQuality = FilterQuality.Medium)
    }
}

/** Candles never rest; a spell that lands lights the whole hall for an instant. */
private fun DrawScope.arenaLights(phase: Float, flash: Float) {
    val beat = .5f + .5f * sin(phase * 34f * PI.toFloat())
    listOf(Offset(.08f, .30f), Offset(.5f, .22f), Offset(.92f, .30f)).forEachIndexed { i, place ->
        val reach = size.width * .28f
        drawCircle(Brush.radialGradient(listOf(Color(0xFFFFB45A).copy(alpha = .10f + .05f * if (i % 2 == 0) beat else 1f - beat), Color.Transparent), spot(place), reach), reach, spot(place), blendMode = BlendMode.Plus)
    }
    if (flash > 0f) drawRect(Color.White.copy(alpha = .16f * flash), blendMode = BlendMode.Plus)
}

private fun DrawScope.bubble(stand: Stand, color: Color, grown: Float, phase: Float) {
    val middle = spot(stand.heart)
    val tall = size.height * stand.tall * .62f * grown.coerceIn(0f, 1f)
    if (tall <= 0f) return
    val corner = Offset(middle.x - tall * .68f, middle.y - tall)
    val shape = Size(tall * 1.36f, tall * 2f)
    drawOval(Brush.radialGradient(listOf(Color.Transparent, color.copy(alpha = .10f), color.copy(alpha = .42f)), middle, tall), corner, shape)
    drawOval(color.copy(alpha = .9f), corner, shape, style = Stroke(2.dp.toPx()))
    val turn = phase * 6f * PI.toFloat()
    repeat(5) { i ->
        val a = turn + i * 1.2566f
        drawCircle(Color.White.copy(alpha = .8f), 1.8f.dp.toPx(), Offset(middle.x + cos(a) * shape.width / 2, middle.y + sin(a) * shape.height / 2))
    }
}

private fun DrawScope.bolt(from: Offset, to: Offset, color: Color, part: Float) {
    val fly = (part / .7f).coerceAtMost(1f)
    fun along(t: Float): Offset { val p = from + (to - from) * t; return Offset(p.x, p.y - sin(t * PI.toFloat()) * size.height * .05f) }
    if (part < .7f) {
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .9f * (1f - fly)), color.copy(alpha = .5f * (1f - fly)), Color.Transparent), from, 26.dp.toPx()), 26.dp.toPx(), from, blendMode = BlendMode.Plus)
        repeat(18) { i ->
            val t = (fly - i * .028f).coerceAtLeast(0f)
            val sway = sin(t * 40f + i) * 2.dp.toPx()
            val p = along(t) + Offset(0f, sway)
            drawCircle(color.copy(alpha = .35f * (1f - i / 18f)), (15 - i * .6f).dp.toPx(), p, blendMode = BlendMode.Plus)
            drawCircle(Color.White.copy(alpha = .9f * (1f - i / 18f)), (4.5f - i * .2f).dp.toPx(), p)
        }
    } else {
        val burst = (part - .7f) / .3f
        drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 1f - burst), color.copy(alpha = .6f * (1f - burst)), Color.Transparent), to, 60.dp.toPx()), 60.dp.toPx(), to, blendMode = BlendMode.Plus)
        repeat(18) { i ->
            val a = i * PI.toFloat() / 9f
            drawCircle(color.copy(alpha = 1f - burst), (2 + i % 3).dp.toPx(), to + Offset(cos(a), sin(a) + burst * .5f) * ((40 + i % 4 * 12).dp.toPx() * burst))
        }
    }
}

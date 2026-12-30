package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.DuelMove
import br.com.mundomagia.domain.DuelState
import br.com.mundomagia.domain.LabGesture
import kotlin.math.PI
import kotlin.math.cos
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
internal fun DuelArenaScene(state: DuelState, first: String, second: String, cues: List<DuelCue>, outcome: String?, turnLabel: String, motion: Boolean) {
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
    Canvas(Modifier.fillMaxWidth().height(200.dp).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape).clearAndSetSemantics { }) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), Color(0xFF2B2A5C), Color(0xFF15183A))))
        repeat(24) { i -> drawCircle(Color.White.copy(alpha = .35f), (1 + i % 2).dp.toPx() * .6f, Offset(size.width * ((i * 37 % 100) / 100f), size.height * .55f * ((i * 53 % 100) / 100f))) }
        drawOval(Color(0xFF3A3F75), Offset(size.width * .04f, size.height * .74f), Size(size.width * .92f, size.height * .24f))
        drawOval(FirstColor.copy(alpha = .5f), Offset(size.width * .04f, size.height * .74f), Size(size.width * .92f, size.height * .24f), style = Stroke(1.5.dp.toPx()))
        val left = Offset(size.width * .2f, size.height * .6f)
        val right = Offset(size.width * .8f, size.height * .6f)
        val at = progress.value
        val index = at.toInt()
        val playing = if (motion && at < cues.size) cues.getOrNull(index) else null
        mage(left, FirstColor, 1f, state.first.life == 0)
        mage(right, SecondColor, -1f, state.second.life == 0)
        // A shield raised now only appears when its move is played.
        val pending = if (motion) cues.drop(index) else emptyList()
        fun shielded(isFirst: Boolean, final: Boolean) =
            if (pending.any { it.first == isFirst && it.move == DuelMove.DEFEND }) false else final
        if (shielded(true, state.first.shield)) bubble(left, FirstColor, 1f)
        if (shielded(false, state.second.shield)) bubble(right, SecondColor, 1f)
        playing?.let { cue ->
            val part = at - index
            val from = if (cue.first) left else right
            val to = if (cue.first) right else left
            val color = if (cue.first) FirstColor else SecondColor
            when (cue.move) {
                DuelMove.ATTACK -> bolt(from, to, color, part)
                DuelMove.DEFEND -> bubble(from, color, part)
                DuelMove.REST -> repeat(9) { i ->
                    val rise = (part + i / 9f) % 1f
                    drawCircle(HealColor.copy(alpha = 1f - rise), 4.dp.toPx(), Offset(from.x + (i % 3 - 1) * 16.dp.toPx(), from.y + 30.dp.toPx() - rise * 90.dp.toPx()))
                }
            }
        }
    }
    val story = cues.joinToString(" ") { duelMoveStory(if (it.first) first else second, it.move) }
    // Always one line here: the drawing area below must not move after the first turn.
    Text(story.ifEmpty { "A arena está pronta." }, Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center)
    if (outcome == null) Text(turnLabel, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    else Text(outcome, Modifier.fillMaxWidth().semantics { heading() }, style = MaterialTheme.typography.headlineSmall, color = FirstColor, textAlign = TextAlign.Center)
}

private fun DrawScope.mage(at: Offset, color: Color, facing: Float, down: Boolean) {
    val u = 1.dp.toPx()
    val tone = if (down) color.copy(alpha = .35f) else color
    drawPath(Path().apply { moveTo(at.x, at.y - 18 * u); lineTo(at.x + 24 * u, at.y + 40 * u); lineTo(at.x - 24 * u, at.y + 40 * u); close() }, Brush.verticalGradient(listOf(tone, Color(0xFF27305C)), at.y - 18 * u, at.y + 44 * u))
    drawCircle(Color(0xFFF1D3B3).copy(alpha = tone.alpha), 11 * u, Offset(at.x, at.y - 24 * u))
    drawPath(Path().apply { moveTo(at.x - 17 * u, at.y - 30 * u); lineTo(at.x + 17 * u, at.y - 30 * u); lineTo(at.x - 5 * u * facing, at.y - 66 * u); close() }, tone)
    val hand = Offset(at.x + 18 * u * facing, at.y + 4 * u)
    drawLine(Color(0xFFD9B27C), hand, Offset(hand.x + 16 * u * facing, hand.y - 12 * u), 3 * u)
    if (!down) star(Offset(hand.x + 17 * u * facing, hand.y - 13 * u), 5 * u)
}

private fun DrawScope.bubble(at: Offset, color: Color, grown: Float) {
    val radius = 58.dp.toPx() * grown.coerceIn(0f, 1f)
    val middle = Offset(at.x, at.y - 8.dp.toPx())
    drawCircle(color.copy(alpha = .16f), radius, middle)
    drawCircle(color.copy(alpha = .9f), radius, middle, style = Stroke(2.5.dp.toPx()))
}

private fun DrawScope.bolt(from: Offset, to: Offset, color: Color, part: Float) {
    val fly = (part / .7f).coerceAtMost(1f)
    if (part < .7f) repeat(7) { i ->
        val t = (fly - i * .035f).coerceAtLeast(0f)
        val p = from + (to - from) * t
        drawCircle(color.copy(alpha = 1f - i * .13f), (9 - i).dp.toPx(), Offset(p.x, p.y - sin(t * PI.toFloat()) * 26.dp.toPx()))
    } else {
        val burst = (part - .7f) / .3f
        repeat(10) { i ->
            val a = i * PI.toFloat() / 5f
            drawCircle(color.copy(alpha = 1f - burst), 4.dp.toPx(), to + Offset(cos(a), sin(a)) * (46.dp.toPx() * burst))
        }
    }
}

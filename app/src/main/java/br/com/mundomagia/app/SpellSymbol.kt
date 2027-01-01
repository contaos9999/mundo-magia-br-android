package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.LabGesture
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

private val SymbolGold = Color(0xFFFFD27E)

internal class SymbolCell(val center: Offset, val span: Float)

/** Where each movement of a spell sits: one alone in the middle, or in reading order from left to right. */
internal fun spellSymbolCells(count: Int, size: Size): List<SymbolCell> {
    val width = size.width / count
    val span = min(width * .6f, size.height * .58f)
    return (0 until count).map { SymbolCell(Offset(width * (it + .5f), size.height * .46f), span) }
}

/**
 * The only symbol of a spell: the movements the recognizer accepts, in order. The blue stone is the
 * start, the arrow points are the way and the pearls below count the order. It leans towards the
 * finger, and the light runs to where it touches. [done] marks practice progress.
 */
@Composable
internal fun SpellGestureSymbol(
    steps: List<LabGesture>,
    modifier: Modifier = Modifier,
    done: Int? = null,
    motion: Boolean = LocalMagicMotion.current,
    framed: Boolean = true,
) {
    val phase = scenePhase(motion, 1_900 * steps.size, still = 0f)
    val spoken = "Movimento: " + steps.joinToString(", depois ") { it.ptName() }
    val touch = rememberReliefTouch()
    Canvas(modifier.semantics { contentDescription = spoken }.leaningRelief(touch, motion)) {
        val cells = spellSymbolCells(steps.size, size)
        val at = phase.value * steps.size
        val playing = done ?: at.toInt().coerceIn(steps.indices)
        val stroke = (cells[0].span / 15f).coerceIn(2.dp.toPx(), 7.dp.toPx())
        if (framed) drawRoundRect(Color(0x99061229), cornerRadius = CornerRadius(16.dp.toPx()))
        steps.forEachIndexed { i, gesture ->
            val cell = cells[i]
            val finished = done != null && i < done
            if (done != null && i == done) drawCircle(SymbolGold.copy(alpha = .18f), cell.span * .74f, cell.center)
            val color = if (finished) SymbolGold.copy(alpha = .45f) else SymbolGold
            val line = gestureDrawing(gesture, cell.center, cell.span, color, stroke)
            val finger = touch.finger?.takeIf { abs(it.x - cell.center.x) <= size.width / steps.size / 2f }
            if (finger != null) runningLight(line, nearestFraction(line, finger), stroke * .9f)
            else if (motion && i == playing && touch.finger == null) runningLight(line, at - at.toInt(), stroke * .72f)
            val below = cell.center.y + cell.span * .5f + (size.height - cell.center.y - cell.span * .5f) * .6f
            if (finished) star(Offset(cell.center.x, below), stroke * 2.4f)
            else if (steps.size > 1) repeat(i + 1) { dot ->
                polishedStone(Offset(cell.center.x + (dot - i / 2f) * stroke * 2.8f, below), stroke * .95f, Color(0xFFF1E7D2))
            }
        }
    }
}

/** Point at [fraction] of a drawn line. */
internal fun pointAlong(line: List<Offset>, fraction: Float): Offset {
    val at = fraction.coerceIn(0f, 1f) * (line.size - 1)
    val i = at.toInt().coerceIn(0, line.size - 2)
    return line[i] + (line[i + 1] - line[i]) * (at - i)
}

/**
 * Draws a cover (or a page) turning over the content, hinged on the left. Decoration only: the
 * content is already there for touch and screen readers, and nothing plays with reduced motion.
 */
@Composable
internal fun Modifier.turningPage(page: Any, cover: Boolean, motion: Boolean = LocalMagicMotion.current): Modifier {
    var seen by rememberSaveable(page.toString()) { mutableStateOf(false) }
    val turn = remember(page) { Animatable(if (seen || !motion) 1f else 0f) }
    LaunchedEffect(page) {
        seen = true
        if (turn.value < 1f) turn.animateTo(1f, tween(if (cover) 1_100 else 520, easing = FastOutSlowInEasing))
    }
    return drawWithContent {
        drawContent()
        val progress = turn.value
        if (progress >= 1f) return@drawWithContent
        val angle = progress * PI.toFloat() / 2f
        val width = size.width * cos(angle)
        val height = min(size.height, size.width * 1.4f)
        val lift = height * .1f * sin(angle)
        val sheet = Path().apply {
            moveTo(0f, 0f); lineTo(width, -lift); lineTo(width, height + lift); lineTo(0f, height); close()
        }
        val colors = if (cover) listOf(Color(0xFF3A1420), Color(0xFF6B2433), Color(0xFF2A0D17))
        else listOf(Color(0xFFB99F6E), Color(0xFFF3E3BC), Color(0xFFCDB37E))
        drawPath(sheet, Brush.horizontalGradient(colors, 0f, width.coerceAtLeast(1f)))
        // The sheet bends, so the light slides over it as it turns.
        drawPath(sheet, Brush.horizontalGradient(0f to Color.Black.copy(alpha = .45f), .12f to Color.Transparent, .55f to Color.White.copy(alpha = .22f * sin(angle * 2f)), 1f to Color.Black.copy(alpha = .30f), startX = 0f, endX = width.coerceAtLeast(1f)))
        val edge = if (cover) SymbolGold else Color(0xFFCBB07A)
        metalRod(listOf(Offset(0f, 0f), Offset(width, -lift), Offset(width, height + lift), Offset(0f, height)), 2.dp.toPx(), edge)
        if (cover && width > size.width * .25f) {
            val seal = Offset(width / 2f, height / 2f)
            metalRod((0..36).map { val a = it * PI.toFloat() / 18f; seal + Offset(cos(a), sin(a)) * (width * .26f) }, 2.5.dp.toPx(), SymbolGold)
            star(seal, width * .17f)
        }
    }
}

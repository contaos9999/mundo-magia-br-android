package br.com.mundomagia.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CatalogueGuides
import br.com.mundomagia.domain.SpellBook
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Drawings of the adventures, made for this app. They illustrate the text and never replace it. */
internal enum class AdventurePicture {
    LANTERN, LIGHTHOUSE, HOUSE, PAIR, BOOKS, SHELF, OPENBOOK, FEATHER, MAP, LETTER, GLASS, SIGN, SHIELD, RAIN, WANDS, HOURGLASS,
    GARDEN, ICE, CLOUD, BOAT, KEY, BOX, DOOR, BRIDGE, MOON, OWL, LINK, MEDAL, STAIRS, STAR, DOME, RUNES
}

private val Gold = Color(0xFFFFD27E)
private val Paper = Color(0xFFF3E3BC)
private val Wood = Color(0xFFA9713F)
private val DarkWood = Color(0xFF6E4526)
private val Stone = Color(0xFF8C97B8)
private val DarkStone = Color(0xFF4C587F)
private val Blue = Color(0xFF7DB8FF)
private val Green = Color(0xFF7FCB86)
private val Red = Color(0xFFD9606A)
private val Ink = Color(0xFF14243B)

/** Coordinates go from -50 to 50 around the centre of the picture. */
internal class Pen(val scope: DrawScope, val center: Offset, val unit: Float) {
    fun at(x: Float, y: Float) = Offset(center.x + x * unit, center.y + y * unit)
    fun line(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 3f) =
        scope.drawLine(color, at(x1, y1), at(x2, y2), width * unit, StrokeCap.Round)
    fun dot(color: Color, x: Float, y: Float, radius: Float) = scope.drawCircle(color, radius * unit, at(x, y))
    fun ring(color: Color, x: Float, y: Float, radius: Float, width: Float = 3f) =
        scope.drawCircle(color, radius * unit, at(x, y), style = Stroke(width * unit))
    fun oval(color: Color, x: Float, y: Float, w: Float, h: Float) =
        scope.drawOval(color, at(x - w / 2, y - h / 2), Size(w * unit, h * unit))
    fun box(color: Color, x: Float, y: Float, w: Float, h: Float) = scope.drawRect(color, at(x, y), Size(w * unit, h * unit))
    fun arc(color: Color, x: Float, y: Float, radius: Float, from: Float, sweep: Float, width: Float = 3f) =
        scope.drawArc(color, from, sweep, false, at(x - radius, y - radius), Size(radius * 2 * unit, radius * 2 * unit),
            style = Stroke(width * unit, cap = StrokeCap.Round))
    fun shape(color: Color, vararg xy: Float) = scope.drawPath(Path().apply {
        for (i in xy.indices step 2) at(xy[i], xy[i + 1]).let { if (i == 0) moveTo(it.x, it.y) else lineTo(it.x, it.y) }
        close()
    }, color)
    fun star(color: Color, x: Float, y: Float, radius: Float) = scope.star(at(x, y), radius * unit, color)
}

/** [phase] is only movement. [whole] goes from broken (0) to mended (1) in the pictures that can be mended. */
internal fun DrawScope.adventurePicture(picture: AdventurePicture, center: Offset, span: Float, phase: Float = .5f, whole: Float = 1f) {
    val p = Pen(this, center, span / 100f)
    val wave = sin(phase * 2 * PI.toFloat())
    val glow = .5f + .5f * wave
    when (picture) {
        AdventurePicture.LANTERN -> {
            p.dot(Gold.copy(alpha = (.12f + .14f * glow) * whole), 0f, 6f, 46f)
            p.arc(Stone, 0f, -28f, 13f, 180f, 180f)
            p.shape(DarkStone, -18f, -18f, 18f, -18f, 12f, -28f, -12f, -28f)
            p.shape(Color(0xFF24407A), -18f, -16f, 18f, -16f, 22f, 32f, -22f, 32f)
            p.box(DarkStone, -26f, 32f, 52f, 8f)
            p.shape(Gold.copy(alpha = .25f + .75f * whole), 0f, -10f - 4f * glow, 10f, 14f, 0f, 24f, -10f, 14f)
        }
        AdventurePicture.LIGHTHOUSE -> {
            val turn = wave * 6f
            p.shape(Gold.copy(alpha = .35f), 0f, -28f, -50f, -44f + turn, -50f, -16f + turn)
            p.shape(Gold.copy(alpha = .35f), 0f, -28f, 50f, -44f - turn, 50f, -16f - turn)
            p.shape(Paper, -12f, -18f, 12f, -18f, 19f, 42f, -19f, 42f)
            p.shape(Red, -13.5f, -4f, 13.5f, -4f, 15.5f, 12f, -15.5f, 12f); p.shape(Red, -17f, 26f, 17f, 26f, 19f, 42f, -19f, 42f)
            p.box(DarkStone, -14f, -22f, 28f, 5f); p.box(Gold, -9f, -35f, 18f, 13f); p.shape(Red, -13f, -35f, 13f, -35f, 0f, -48f)
        }
        AdventurePicture.HOUSE -> {
            p.box(Paper, -30f, -6f, 60f, 44f); p.shape(Red, -38f, -6f, 38f, -6f, 0f, -40f)
            p.box(Wood, -8f, 14f, 16f, 24f); p.box(Blue, -24f, 4f, 11f, 11f); p.box(Blue, 13f, 4f, 11f, 11f)
            p.arc(Stone, 28f, 20f, 8f, 180f, 180f, 4f); p.box(Gold, 17f, 20f, 22f, 18f); p.dot(Ink, 28f, 28f, 3f)
        }
        AdventurePicture.PAIR -> {
            repeat(8) { i -> val a = i * PI.toFloat() / 4 + phase * .8f; p.line(Gold, -22f + 20f * cos(a), 20f * sin(a), -22f + 26f * cos(a), 26f * sin(a)) }
            p.dot(Gold, -22f, 0f, 15f); p.dot(Paper, 24f, 0f, 19f); p.dot(Color(0xFF1B2F5C), 32f, -5f, 16f); p.star(Paper, 40f, -24f, 5f)
        }
        AdventurePicture.BOOKS -> listOf(Triple(-24f, 14f, Red), Triple(2f, -14f, Blue), Triple(26f, 12f, Green)).forEachIndexed { i, (x, y, color) ->
            val lift = y + 4f * sin((phase + i / 3f) * 2 * PI.toFloat())
            p.shape(color, x - 15f, lift - 9f, x + 13f, lift - 13f, x + 16f, lift + 7f, x - 12f, lift + 11f)
            p.shape(Paper, x - 12f, lift + 11f, x + 16f, lift + 7f, x + 16f, lift + 11f, x - 12f, lift + 15f)
            p.line(Gold, x - 8f, lift - 3f, x + 8f, lift - 5f, 2f)
        }
        AdventurePicture.SHELF -> {
            p.box(DarkWood, -38f, -42f, 76f, 84f)
            repeat(3) { row ->
                p.box(Color(0xFF3B2414), -34f, -38f + row * 27f, 68f, 22f)
                repeat(7) { i -> if (row != 0 || i != 5) p.box(listOf(Red, Blue, Green, Gold)[(i + row) % 4], -32f + i * 9f, -34f + row * 27f + i % 3 * 2f, 7f, 18f - i % 3 * 2f) }
            }
            p.box(Gold.copy(alpha = .5f + .5f * glow), 13f, -36f - 3f * glow, 7f, 18f)
        }
        AdventurePicture.OPENBOOK -> {
            p.shape(Wood, -44f, -18f, 0f, -10f, 44f, -18f, 44f, 30f, 0f, 38f, -44f, 30f)
            p.shape(Paper, -40f, -24f, 0f, -14f, 0f, 32f, -40f, 24f); p.shape(Color(0xFFE2CD9C), 40f, -24f, 0f, -14f, 0f, 32f, 40f, 24f)
            repeat(3) { i -> p.line(Wood.copy(alpha = .6f), -32f, -10f + i * 10f, -8f, -4f + i * 10f, 2f); p.line(Wood.copy(alpha = .6f), 32f, -10f + i * 10f, 8f, -4f + i * 10f, 2f) }
            p.shape(Red, 20f, -22f, 28f, -24f, 28f, 6f, 24f, 1f, 20f, 8f)
        }
        AdventurePicture.FEATHER -> {
            val y = -6f * wave
            p.oval(Blue.copy(alpha = .25f), 0f, 40f, 50f, 9f)
            p.shape(Paper, -30f, 26f + y, -18f, -4f + y, 8f, -32f + y, 34f, -38f + y, 26f, -12f + y, 4f, 14f + y, -20f, 24f + y)
            p.line(Wood, -38f, 34f + y, 26f, -30f + y, 2.5f)
            repeat(3) { i -> p.line(Gold.copy(alpha = .7f), -20f + i * 20f, 38f, -20f + i * 20f, 30f - 6f * glow, 2f) }
        }
        AdventurePicture.MAP -> {
            val gap = 9f * (1f - whole)
            p.shape(Paper, -42f - gap, -26f, -2f - gap, -30f, -6f - gap, -10f, 0f - gap, 6f, -5f - gap, 30f, -42f - gap, 34f)
            p.shape(Color(0xFFE2CD9C), 42f + gap, -30f, -2f + gap, -30f, -6f + gap, -10f, 0f + gap, 6f, -5f + gap, 30f, 42f + gap, 26f)
            repeat(4) { i -> p.dot(Wood, -34f - gap + i * 8f, 18f - i * 7f, 2.4f) }
            repeat(3) { i -> p.dot(Wood, 6f + gap + i * 8f, -6f + i * 5f, 2.4f) }
            p.line(Red, 28f + gap, 6f, 36f + gap, 14f, 4f); p.line(Red, 36f + gap, 6f, 28f + gap, 14f, 4f)
        }
        AdventurePicture.LETTER -> {
            p.box(Paper, -40f, -24f, 80f, 52f); p.shape(Color(0xFFD8C08A), -40f, -24f, 40f, -24f, 0f, 8f); p.dot(Red, 0f, 7f, 8f)
            p.shape(Color(0xFF0F1E40), 40f, 0f, 22f, 6f, 32f, 12f, 18f, 20f, 40f, 28f)
        }
        AdventurePicture.GLASS -> {
            p.shape(Paper, -42f, -30f, 34f, -34f, 38f, 28f, -40f, 32f)
            val x = 4f + 6f * wave
            p.dot(Color(0xFF24407A), x, -4f, 20f); p.star(Gold, x, -4f, 12f); p.ring(Stone, x, -4f, 21f, 5f); p.line(Wood, x + 16f, 12f, x + 34f, 34f, 7f)
        }
        AdventurePicture.SIGN -> {
            p.box(DarkWood, -4f, -36f, 8f, 78f)
            p.shape(Wood, -4f, -30f, 34f, -30f, 44f, -20f, 34f, -10f, -4f, -10f); p.shape(Color(0xFFC08A52), 4f, -2f, -34f, -2f, -44f, 8f, -34f, 18f, 4f, 18f)
            p.oval(Green, 0f, 42f, 60f, 10f)
        }
        AdventurePicture.SHIELD -> {
            p.dot(Blue.copy(alpha = .14f + .14f * glow), 0f, 0f, 48f)
            p.shape(Gold, 0f, -40f, 32f, -28f, 30f, 6f, 0f, 40f, -30f, 6f, -32f, -28f); p.shape(Color(0xFF2B4F96), 0f, -33f, 26f, -23f, 24f, 4f, 0f, 32f, -24f, 4f, -26f, -23f)
            p.star(Gold, 0f, -4f, 14f)
        }
        AdventurePicture.RAIN -> {
            repeat(7) { i ->
                val fall = (phase + i / 7f) % 1f
                val x = -42f + i * 14f
                val limit = if (whole > .5f) -14f - 14f * (1f - x * x / 2000f) else 34f
                val y = -48f + fall * 82f
                if (y < limit) { p.line(Gold.copy(alpha = .35f), x + 5f, y - 12f, x, y, 2f); p.star(Gold, x, y, 5f) }
            }
            if (whole > 0f) p.arc(Blue.copy(alpha = whole), 0f, 26f, 44f, 200f, 140f, 5f)
            p.dot(Color(0xFFF1D3B3), 0f, 16f, 7f); p.shape(Red, 0f, 20f, 13f, 42f, -13f, 42f)
        }
        AdventurePicture.WANDS -> {
            p.line(Wood, -34f, 36f, 26f, -26f, 5f); p.line(DarkWood, 34f, 36f, -26f, -26f, 5f)
            p.star(Gold, 30f, -30f, 10f + 3f * glow); p.star(Blue, -30f, -30f, 13f - 3f * glow)
        }
        AdventurePicture.HOURGLASS -> {
            p.box(Wood, -26f, -42f, 52f, 7f); p.box(Wood, -26f, 35f, 52f, 7f)
            p.shape(Blue.copy(alpha = .35f), -20f, -35f, 20f, -35f, 2f, 0f, 20f, 35f, -20f, 35f, -2f, 0f)
            p.shape(Gold, -13f + 6f * phase, -22f + 12f * phase, 13f - 6f * phase, -22f + 12f * phase, 0f, 0f); p.line(Gold, 0f, 0f, 0f, 30f, 2f)
            p.shape(Gold, -18f, 35f, 18f, 35f, 0f, 28f - 12f * phase)
        }
        AdventurePicture.GARDEN -> {
            p.oval(Color(0xFF3E6B46), 0f, 38f, 92f, 16f)
            listOf(-28f to Red, 0f to Gold, 28f to Blue).forEachIndexed { i, (x, color) ->
                val droop = 1f - whole
                val headX = x + 14f * droop + wave * 2f * whole
                val headY = -14f - i % 2 * 10f + 30f * droop
                p.line(if (droop > .5f) Color(0xFF8A7448) else Green, x, 36f, headX, headY, 4f)
                val petal = if (droop > .5f) Color(0xFF9A7F5E) else color
                repeat(6) { k -> val a = k * PI.toFloat() / 3; p.dot(petal, headX + 8f * cos(a), headY + 8f * sin(a), 5f) }
                p.dot(Paper, headX, headY, 5f)
            }
        }
        AdventurePicture.ICE -> repeat(6) { i ->
            val a = i * PI.toFloat() / 3 + phase * .3f
            fun x(r: Float, d: Float = 0f) = r * cos(a + d)
            fun y(r: Float, d: Float = 0f) = r * sin(a + d)
            p.line(Color(0xFFBFE4FF), 0f, 0f, x(42f), y(42f), 4f)
            p.line(Color(0xFFBFE4FF), x(24f), y(24f), x(36f, .32f), y(36f, .32f)); p.line(Color(0xFFBFE4FF), x(24f), y(24f), x(36f, -.32f), y(36f, -.32f))
        }
        AdventurePicture.CLOUD -> {
            p.dot(Paper, -18f, -14f, 16f); p.dot(Paper, 4f, -22f, 20f); p.dot(Paper, 24f, -12f, 14f); p.box(Paper, -20f, -14f, 46f, 16f)
            repeat(5) { i -> val f = (phase + i * .23f) % 1f; p.oval(Blue.copy(alpha = 1f - f * .6f), -22f + i * 12f, 10f + f * 30f, 5f, 9f) }
        }
        AdventurePicture.BOAT -> {
            val y = 2.5f * wave
            p.shape(Paper, -2f, -40f + y, -2f, 6f + y, -28f, 6f + y); p.shape(Color(0xFFE2CD9C), 3f, -34f + y, 3f, 6f + y, 26f, 6f + y); p.line(DarkWood, 0f, -42f + y, 0f, 14f + y)
            p.shape(Wood, -40f, 10f + y, 40f, 10f + y, 26f, 28f + y, -26f, 28f + y)
            repeat(2) { r -> repeat(5) { i -> p.arc(Blue, -40f + i * 20f + 4f * wave * (1 - 2 * r), 28f + r * 9f, 10f, 20f, 140f) } }
        }
        AdventurePicture.KEY -> {
            p.dot(Gold.copy(alpha = .1f + .16f * glow), 0f, 0f, 46f)
            p.ring(Gold, -20f, 0f, 14f, 7f); p.line(Gold, -4f, 0f, 38f, 0f, 7f); p.line(Gold, 26f, 0f, 26f, 14f, 6f); p.line(Gold, 37f, 0f, 37f, 17f, 6f)
        }
        AdventurePicture.BOX -> {
            p.shape(Wood, -34f, -14f, 4f, -4f, 4f, 40f, -34f, 28f); p.shape(DarkWood, 4f, -4f, 36f, -18f, 36f, 24f, 4f, 40f); p.shape(Color(0xFFC08A52), -34f, -14f, -2f, -30f, 36f, -18f, 4f, -4f)
            p.line(Paper, -15f, -9f, -15f, 34f, 4f)
        }
        AdventurePicture.DOOR -> {
            p.arc(Stone, 0f, -8f, 32f, 180f, 180f, 8f); p.box(Stone, -36f, -8f, 8f, 50f); p.box(Stone, 28f, -8f, 8f, 50f)
            scope(p, Gold.copy(alpha = .75f)); val open = 40f * whole
            p.shape(Wood, -28f, -8f, -28f + 6f, -24f, 0f - open * .7f, -36f + open * .15f, 28f - open, -10f, 28f - open, 42f, -28f, 42f)
            if (whole < .5f) { p.arc(Stone, 16f, 12f, 5f, 180f, 180f); p.box(Gold, 9f, 12f, 14f, 11f) }
        }
        AdventurePicture.BRIDGE -> {
            repeat(5) { i -> p.arc(Blue, -40f + i * 20f + 3f * wave, 34f, 10f, 20f, 140f) }
            repeat(9) { i ->
                val x = -44f + i * 11f
                val y = (x * x) / 130f - 8f
                val lost = i in 3..5
                val fall = if (lost) (1f - whole) else 0f
                if (!lost || whole > 0f) p.shape(if (i % 2 == 0) Wood else Color(0xFFC08A52), x - 5f, y - 4f + fall * 26f, x + 5f, y - 4f + fall * 26f, x + 5f, y + 6f + fall * 26f, x - 5f, y + 6f + fall * 26f)
                if (!lost || whole > .9f) p.line(DarkWood, x, y - 4f, x, y - 20f, 2.5f)
            }
            if (whole < .5f) { p.shape(Wood, -14f, 8f, -4f, 12f, -8f, 22f, -16f, 16f); p.shape(Wood, 8f, 14f, 18f, 10f, 18f, 20f, 10f, 24f) }
        }
        AdventurePicture.MOON -> {
            p.dot(Paper, -4f, 0f, 30f); p.dot(Color(0xFF14264F), 10f, -8f, 26f)
            p.star(Gold.copy(alpha = .5f + .5f * glow), 26f, -22f, 7f); p.star(Gold.copy(alpha = 1f - .5f * glow), 34f, 10f, 5f); p.star(Gold, 12f, 4f, 4f)
        }
        AdventurePicture.OWL -> {
            p.dot(Blue.copy(alpha = .1f + .14f * glow), 0f, 0f, 48f)
            p.oval(Color(0xFFCFA877), 0f, 8f, 52f, 66f); p.oval(Paper, 0f, 18f, 32f, 42f)
            p.shape(Color(0xFFCFA877), -24f, -14f, -22f, -38f, -6f, -24f); p.shape(Color(0xFFCFA877), 24f, -14f, 22f, -38f, 6f, -24f)
            p.oval(Wood, -26f, 12f - 2f * wave, 13f, 40f); p.oval(Wood, 26f, 12f - 2f * wave, 13f, 40f)
            val blink = if (phase in .46f..0.5f) 2f else 18f
            p.oval(Color.White, -11f, -8f, 18f, blink); p.oval(Color.White, 11f, -8f, 18f, blink)
            if (blink > 2f) { p.dot(Ink, -10f, -8f, 5f); p.dot(Ink, 10f, -8f, 5f) }
            p.shape(Gold, -4f, 0f, 4f, 0f, 0f, 9f)
        }
        AdventurePicture.LINK -> {
            p.shape(Gold, -36f, -12f, -16f, -12f, -20f, 8f, -32f, 8f); p.dot(Gold, -26f, -16f, 14f); p.box(Stone, -32f, 8f, 12f, 9f)
            repeat(3) { i -> p.arc(Blue.copy(alpha = .4f + .6f * glow), 6f, 0f, 9f + i * 9f, -40f, 80f) }
            p.line(Red, 6f, 26f, 38f, -26f, 5f)
        }
        AdventurePicture.MEDAL -> {
            p.shape(Red, -20f, -44f, -4f, -44f, 8f, -8f, -6f, -4f); p.shape(Blue, 20f, -44f, 4f, -44f, -8f, -8f, 6f, -4f)
            p.dot(Gold, 0f, 14f, 27f); p.ring(Wood, 0f, 14f, 22f, 2.5f); p.star(Color(0xFFFFF4D6), 0f, 14f, 15f + 2f * glow)
        }
        AdventurePicture.STAIRS -> {
            repeat(5) { i -> p.box(if (i % 2 == 0) Stone else DarkStone, -44f + i * 18f, 30f - i * 15f, 18f, 12f + i * 15f) }
            if (whole > 0f) repeat(5) { i -> p.dot(Gold.copy(alpha = .35f * whole), -35f + i * 18f, 20f - i * 15f, 11f); p.dot(Gold.copy(alpha = whole), -35f + i * 18f, 20f - i * 15f, 4f) }
            else p.box(Ink.copy(alpha = .55f), -48f, -46f, 96f, 92f)
        }
        AdventurePicture.STAR -> {
            p.dot(Gold.copy(alpha = .2f * whole * (.6f + .4f * glow)), 0f, 0f, 48f)
            p.star(if (whole > .5f) Gold else Color(0xFFBBA571), 0f, 0f, 38f)
            if (whole < 1f) { val c = Ink.copy(alpha = 1f - whole); p.line(c, 2f, -36f, -6f, -12f, 4f); p.line(c, -6f, -12f, 7f, 4f, 4f); p.line(c, 7f, 4f, -2f, 22f, 4f) }
        }
        AdventurePicture.DOME -> {
            p.box(Stone, -30f, 4f, 60f, 38f); p.scope.drawArc(DarkStone, 180f, 180f, true, p.at(-34f, -30f), Size(68f * p.unit, 68f * p.unit))
            p.line(Gold, 0f, -6f, 26f, -38f, 9f); p.line(Paper, 24f, -36f, 29f, -42f, 11f); p.box(Wood, -8f, 18f, 16f, 24f)
            p.star(Gold.copy(alpha = .4f + .6f * glow), 42f, -30f, 6f); p.star(Gold.copy(alpha = 1f - .6f * glow), -34f, -38f, 5f)
        }
        AdventurePicture.RUNES -> repeat(6) { i ->
            val x = -28f + i % 3 * 28f; val y = -15f + i / 3 * 30f
            val lit = (phase * 5.99f).toInt() == listOf(0, 4, 2, 3, 1, 5)[i]
            if (lit) p.dot(Gold.copy(alpha = .3f), x, y, 17f)
            p.oval(if (lit) Gold else DarkStone, x, y, 22f, 24f); p.star(if (lit) Color.White else Stone, x, y, 6f)
        }
    }
}

/** Light behind an opening door. */
private fun scope(p: Pen, light: Color) { p.box(light, -28f, -8f, 56f, 50f); p.scope.drawArc(light, 180f, 180f, true, p.at(-28f, -36f), Size(56f * p.unit, 56f * p.unit)) }

/** The picture of the moment, large, at night, with the castle grounds around it. */
@Composable
internal fun StoryScene(picture: AdventurePicture, modifier: Modifier = Modifier, whole: Float = 1f, magic: Float = 0f) {
    val phase = scenePhase(LocalMagicMotion.current, 4_200, RepeatMode.Restart, still = .25f)
    val shape = RoundedCornerShape(18.dp)
    val aurora = if (picture == AdventurePicture.OWL) auroraArt() else null
    Canvas(modifier.fillMaxWidth().height(210.dp).clip(shape).border(1.5.dp, Color(0xFFB89A58), shape).clearAndSetSemantics { }) {
        drawRect(Brush.verticalGradient(listOf(Color(0xFF0B1636), Color(0xFF26356E), Color(0xFF1A2550))))
        repeat(26) { i -> drawCircle(Color.White.copy(alpha = .3f), (1 + i % 2).dp.toPx() * .6f, Offset(size.width * ((i * 37 % 100) / 100f), size.height * .6f * ((i * 53 % 100) / 100f))) }
        drawOval(Color(0xFF16305A), Offset(-size.width * .2f, size.height * .72f), Size(size.width * .9f, size.height * .6f))
        drawOval(Color(0xFF1E3D66), Offset(size.width * .35f, size.height * .76f), Size(size.width * .9f, size.height * .6f))
        drawCircle(Brush.radialGradient(listOf(Color(0x55FFD27E), Color.Transparent), center, size.height * .62f), size.height * .62f, center)
        if (aurora != null) auroraBird(aurora, Offset(center.x, size.height * .94f), size.height * .84f, phase.value, if (magic > 0f) magic else 1f, false)
        else adventurePicture(picture, center, size.height * .8f, phase.value, whole)
        if (magic > 0f && magic < 1f) repeat(16) { i ->
            val a = i * PI.toFloat() / 8
            star(center + Offset(cos(a), sin(a)) * (size.height * (.12f + .42f * magic)), 6.dp.toPx() * (1.2f - magic), Gold.copy(alpha = 1f - magic))
        }
    }
}

/** A small still picture for cards and places. */
@Composable
internal fun PictureTile(picture: AdventurePicture, modifier: Modifier = Modifier, moving: Boolean = false) {
    if (picture == AdventurePicture.OWL) { AuroraBird(modifier); return }
    val phase = scenePhase(moving && LocalMagicMotion.current, 4_200, still = .25f)
    Canvas(modifier.clearAndSetSemantics { }) { adventurePicture(picture, center, size.minDimension * .9f, phase.value) }
}

/** One choice: a drawing, its name and the whole card as the button. */
@Composable
internal fun PictureCard(title: String, onClick: () -> Unit, enabled: Boolean = true, note: String? = null, highlighted: Boolean = false, action: String? = null, chosen: Boolean? = null, picture: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().alpha(if (enabled) 1f else .5f).clip(shape)
        .background(Brush.verticalGradient(if (highlighted) listOf(Color(0xFF6A5420), Color(0xFF2B2A3C)) else listOf(Color(0xFF1B2F5C), Color(0xFF0A1730))))
        .border(if (highlighted) 2.dp else 1.dp, if (highlighted) Gold else Color(0xFFB89A58), shape)
        .clickable(enabled = enabled, role = if (chosen == null) Role.Button else Role.RadioButton, onClickLabel = action, onClick = onClick)
        .then(if (chosen == null) Modifier else Modifier.semantics { selected = chosen })
        .padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        picture()
        Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, textAlign = TextAlign.Center)
        if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = Gold, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun <T> PictureGrid(items: List<T>, across: Int = 2, card: @Composable (T) -> Unit) {
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = if (maxWidth < 240.dp || scale >= 1.6f) 1 else if (across > 2 && (maxWidth < 300.dp || scale >= 1.2f)) 2 else across
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(columns).forEach { pair ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { pair.forEach { Box(Modifier.weight(1f)) { card(it) } } }
            }
        }
    }
}

/** A spell is always shown with the same drawing that casts it. */
@Composable
internal fun SpellCard(id: String, enabled: Boolean = true, highlighted: Boolean = false, onClick: () -> Unit) {
    PictureCard(SpellBook.byId(id)?.name ?: id, onClick, enabled, highlighted = highlighted) {
        CatalogueGuides.entries[id]?.let { SpellGestureSymbol(it, Modifier.fillMaxWidth().height(92.dp).clearAndSetSemantics { }) }
    }
}

/** Story text for whoever reads and for whoever listens. */
@Composable
internal fun StoryText(text: String, spoken: String = text, ear: Color = Color(0xFFFFD27E)) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // A child learning to read needs whole words.
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium.merge(JustifiedParagraph).copy(hyphens = Hyphens.None))
        ListenButton(spoken.take(500), ear)
    }
}

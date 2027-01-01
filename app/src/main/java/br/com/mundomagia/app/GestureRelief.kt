package br.com.mundomagia.app

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val Night = Color(0xFF12080A)
private val Shine = Color(0xFFFFFBEA)
private val SkyBounce = Color(0xFF8FB4FF)
private const val LAYERS = 8

/** One opaque piece shown at [alpha]: its layers never show through each other. */
private inline fun DrawScope.solid(alpha: Float, block: DrawScope.() -> Unit) {
    if (alpha >= .99f) return block()
    val canvas = drawContext.canvas
    canvas.saveLayer(Rect(Offset.Zero, size).inflate(size.maxDimension), Paint().also { it.alpha = alpha })
    block()
    canvas.restore()
}

/** Gentle bends become curves, and real corners (the zigzag) stay corners. */
internal fun smoothPath(line: List<Offset>) = Path().apply {
    moveTo(line[0].x, line[0].y)
    for (i in 1 until line.lastIndex) {
        val before = line[i] - line[i - 1]
        val after = line[i + 1] - line[i]
        val size = before.getDistance() * after.getDistance()
        val gentle = size > 0f && (before.x * after.x + before.y * after.y) / size > .85f
        val middle = (line[i] + line[i + 1]) / 2f
        if (gentle) quadraticTo(line[i].x, line[i].y, middle.x, middle.y) else lineTo(line[i].x, line[i].y)
    }
    lineTo(line.last().x, line.last().y)
}

/**
 * A rod of polished metal following [line], lit from the upper left like the rest of the castle.
 * Every layer is narrower and closer to the light, as the slices of a round rod are.
 */
internal fun DrawScope.metalRod(line: List<Offset>, radius: Float, tone: Color, alpha: Float = tone.alpha) {
    if (line.size < 2) return
    val path = smoothPath(line)
    fun stroke(width: Float) = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val metal = tone.copy(alpha = 1f)
    solid(alpha) {
        translate(radius * .9f, radius * 1.5f) {
            drawPath(path, Color.Black.copy(alpha = .16f), style = stroke(radius * 3.4f))
            drawPath(path, Color.Black.copy(alpha = .30f), style = stroke(radius * 2.2f))
        }
        drawPath(path, lerp(Night, metal, .22f), style = stroke(radius * 2f))
        translate(radius * .22f, radius * .30f) { drawPath(path, lerp(lerp(Night, metal, .4f), SkyBounce, .22f), style = stroke(radius * 1.25f)) }
        for (i in 1..LAYERS) {
            val near = i / LAYERS.toFloat()
            val color = if (near < .6f) lerp(lerp(Night, metal, .38f), metal, near / .6f) else lerp(metal, Shine, (near - .6f) * 1.5f)
            translate(-radius * .44f * near, -radius * .52f * near) { drawPath(path, color, style = stroke(radius * (1.72f - 1.34f * near))) }
        }
        translate(-radius * .50f, -radius * .58f) { drawPath(path, Color.White.copy(alpha = .85f), style = stroke(radius * .16f)) }
    }
}

/** A solid arrow point that shows the way: a cone whose lit side depends on where it points. */
internal fun DrawScope.metalPoint(tip: Offset, direction: Offset, radius: Float, tone: Color, alpha: Float = tone.alpha) {
    val length = direction.getDistance()
    if (length <= 0f) return
    val degrees = atan2(direction.y, direction.x) * 180f / PI.toFloat()
    val long = radius * 5.6f
    val wide = radius * 2.9f
    // The light comes from the upper left: this is how much of it reaches the side above the axis.
    val up = (direction.x * .76f - direction.y * .65f) / length
    val metal = lerp(tone.copy(alpha = 1f), Shine, .12f)
    val dark = lerp(Color(0xFF3A1E08), metal, .52f)
    val top = lerp(dark, lerp(metal, Shine, .55f), (up + 1f) / 2f)
    val bottom = lerp(dark, lerp(metal, Shine, .55f), (1f - up) / 2f)
    fun cone() = Path().apply {
        moveTo(0f, 0f); lineTo(-long, -wide); quadraticTo(-long * 1.16f, 0f, -long, wide); close()
    }
    solid(alpha) {
        translate(radius * .9f, radius * 1.5f) {
            withTransform({ translate(tip.x, tip.y); rotate(degrees, Offset.Zero) }) { drawPath(cone(), Color.Black.copy(alpha = .34f)) }
        }
        withTransform({ translate(tip.x, tip.y); rotate(degrees, Offset.Zero) }) {
            drawPath(cone(), Brush.verticalGradient(0f to lerp(top, Night, .10f), .24f to top, .5f to lerp(top, bottom, .5f), .8f to bottom, 1f to lerp(bottom, Night, .28f), startY = -wide, endY = wide))
            // The round foot of the cone and the line where the light breaks.
            drawOval(Brush.verticalGradient(listOf(lerp(top, Night, .45f), lerp(bottom, Night, .55f)), -wide, wide), Offset(-long * 1.1f, -wide), Size(long * .2f, wide * 2f))
            val side = if (up >= 0f) -1f else 1f
            drawLine(Color.White.copy(alpha = .8f), Offset(-long * .9f, side * wide * .46f), Offset(-long * .12f, side * wide * .05f), radius * .22f, StrokeCap.Round)
        }
    }
}

/** A polished stone: the place where the movement starts. */
internal fun DrawScope.polishedStone(center: Offset, radius: Float, tone: Color, alpha: Float = tone.alpha) = solid(alpha) {
    val stone = tone.copy(alpha = 1f)
    drawCircle(Color.Black.copy(alpha = .3f), radius * 1.06f, center + Offset(radius * .28f, radius * .42f))
    drawCircle(Brush.radialGradient(0f to lerp(stone, Color.White, .75f), .35f to stone, .8f to lerp(stone, Night, .55f), 1f to lerp(stone, Night, .78f),
        center = center - Offset(radius * .34f, radius * .40f), radius = radius * 1.5f), radius, center)
    drawCircle(Brush.radialGradient(listOf(lerp(stone, SkyBounce, .6f).copy(alpha = .7f), Color.Transparent), center + Offset(radius * .38f, radius * .48f), radius * .6f), radius * .5f, center + Offset(radius * .38f, radius * .42f))
    drawCircle(Color.White.copy(alpha = .9f), radius * .17f, center - Offset(radius * .36f, radius * .42f))
}

/** A living light that runs over the metal towards the end, with its warm trail. */
internal fun DrawScope.runningLight(line: List<Offset>, fraction: Float, radius: Float, tone: Color = Color(0xFFFFC766)) {
    for (i in 9 downTo 1) {
        val behind = fraction - i * .022f
        if (behind < 0f) continue
        val at = pointAlong(line, behind)
        val fade = 1f - i / 10f
        drawCircle(Brush.radialGradient(listOf(tone.copy(alpha = .34f * fade), Color.Transparent), at, radius * (1.4f + 1.8f * fade)), radius * (1.4f + 1.8f * fade), at, blendMode = BlendMode.Plus)
    }
    val head = pointAlong(line, fraction)
    drawCircle(Brush.radialGradient(0f to tone.copy(alpha = .75f), .3f to tone.copy(alpha = .28f), 1f to Color.Transparent, center = head, radius = radius * 6f), radius * 6f, head, blendMode = BlendMode.Plus)
    drawCircle(Brush.radialGradient(0f to Color.White, .45f to Color(0xFFFFF1C9), 1f to Color.Transparent, center = head, radius = radius * 1.5f), radius * 1.5f, head, blendMode = BlendMode.Plus)
}

/**
 * A star of cut metal: every face takes the light its own way. A very small one is only an ember,
 * a point of warm light, because faces would not be seen at that size.
 */
internal fun DrawScope.star(center: Offset, radius: Float, color: Color = Color(0xFFFFD27E)) {
    if (radius <= 0f || color.alpha <= 0f) return
    if (radius < 7.dp.toPx()) return ember(center, radius, color)
    val metal = color.copy(alpha = 1f)
    val corners = List(10) { i ->
        val r = if (i % 2 == 0) radius else radius * .45f
        val angle = PI.toFloat() * (i / 5f - .5f)
        center + Offset(cos(angle), sin(angle)) * r
    }
    solid(color.alpha) {
        translate(radius * .08f, radius * .14f) {
            drawPath(Path().apply { corners.forEachIndexed { i, p -> if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y) }; close() }, Color.Black.copy(alpha = .35f))
        }
        corners.forEachIndexed { i, from ->
            val to = corners[(i + 1) % corners.size]
            val out = (from + to) / 2f - center
            val edge = to - from
            // The face looks away from the heart of the star, across its own outer edge.
            val normal = Offset(edge.y, -edge.x).let { if (it.x * out.x + it.y * out.y < 0f) -it else it }
            val light = ((-normal.x * .62f - normal.y * .78f) / normal.getDistance() + 1f) / 2f
            val face = if (light < .5f) lerp(lerp(Color(0xFF3A1E08), metal, .42f), metal, light * 2f) else lerp(metal, Shine, (light - .5f) * 1.5f)
            drawPath(Path().apply { moveTo(center.x, center.y); lineTo(from.x, from.y); lineTo(to.x, to.y); close() }, face)
        }
    }
}

/** A point of warm light with a soft halo. */
internal fun DrawScope.ember(center: Offset, radius: Float, color: Color) {
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = color.alpha * .7f), .3f to color.copy(alpha = color.alpha * .22f), 1f to Color.Transparent, center = center, radius = radius * 2.4f),
        radius * 2.4f, center, blendMode = BlendMode.Plus)
    drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = color.alpha), 1f to Color.Transparent, center = center, radius = radius * .7f), radius * .7f, center, blendMode = BlendMode.Plus)
}

/** A cut gem with four faces, the little ornament of the titles. */
internal fun DrawScope.cutGem(center: Offset, radius: Float, tone: Color = Color(0xFFFFD27E)) {
    val corners = listOf(Offset(0f, -radius), Offset(radius * .72f, 0f), Offset(0f, radius), Offset(-radius * .72f, 0f)).map { it + center }
    val faces = listOf(lerp(tone, Shine, .25f), lerp(Night, tone, .45f), lerp(Night, tone, .72f), lerp(tone, Shine, .85f))
    val heart = center + Offset(-radius * .10f, -radius * .14f)
    drawOval(Color.Black.copy(alpha = .35f), center + Offset(-radius * .55f, -radius * .7f), Size(radius * 1.5f, radius * 1.9f))
    faces.forEachIndexed { i, face ->
        drawPath(Path().apply { moveTo(heart.x, heart.y); lineTo(corners[i].x, corners[i].y); corners[(i + 1) % 4].let { lineTo(it.x, it.y) }; close() }, face)
    }
}

/** How far along [line] the finger is closest. */
internal fun nearestFraction(line: List<Offset>, finger: Offset): Float {
    if (line.size < 2) return 0f
    val nearest = line.indices.minBy { (line[it] - finger).getDistanceSquared() }
    return nearest / (line.size - 1f)
}

/** Where the finger rests on a relief. It never takes the touch from a button or from the scrolling. */
@Stable
internal class ReliefTouch {
    var finger by mutableStateOf<Offset?>(null)
    var board by mutableStateOf(IntSize.Zero)
}

@Composable
internal fun rememberReliefTouch() = remember { ReliefTouch() }

/** The relief leans towards the finger, like a plate held in the hand. */
@Composable
internal fun Modifier.leaningRelief(touch: ReliefTouch, motion: Boolean = LocalMagicMotion.current): Modifier {
    val finger = touch.finger
    val board = touch.board
    val x = if (!motion || finger == null || board.width == 0) 0f else (finger.x / board.width * 2f - 1f).coerceIn(-1f, 1f)
    val y = if (!motion || finger == null || board.height == 0) 0f else (finger.y / board.height * 2f - 1f).coerceIn(-1f, 1f)
    val swing = spring<Float>(Spring.DampingRatioMediumBouncy, Spring.StiffnessLow)
    val turnX by animateFloatAsState(-y * 16f, swing, label = "inclina")
    val turnY by animateFloatAsState(x * 16f, swing, label = "gira")
    return onSizeChanged { touch.board = it }
        .pointerInput(touch) {
            awaitEachGesture {
                touch.finger = awaitFirstDown(requireUnconsumed = false).position
                do {
                    val change = awaitPointerEvent().changes.firstOrNull { it.pressed }
                    touch.finger = change?.position
                } while (change != null)
            }
        }
        .graphicsLayer { rotationX = turnX; rotationY = turnY; cameraDistance = 9f * density }
}

package br.com.mundomagia.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

private val SceneGold = Color(0xFFFFE3A3)
private const val MAX_BURSTS = 4

/** 0..1 for decoration. Without motion it stays at [still] and no animation runs. */
@Composable
internal fun scenePhase(motion: Boolean, millis: Int, mode: RepeatMode = RepeatMode.Restart, still: Float = .5f): State<Float> =
    if (motion) rememberInfiniteTransition(label = "scene").animateFloat(
        0f, 1f, infiniteRepeatable(tween(millis, easing = LinearEasing), mode), label = "phase",
    ) else remember(still) { mutableFloatStateOf(still) }

private class SparkBurst(val at: Offset) { val progress = Animatable(0f) }

/**
 * Decorative scenery in layers: the picture breathes slowly, light crosses it, dust floats in front
 * and a touch leaves sparks. It has no semantics, never consumes a touch and stands still when the
 * person asked for reduced motion.
 */
@Composable
internal fun LivingScene(painter: Painter, modifier: Modifier = Modifier, motion: Boolean = LocalMagicMotion.current) {
    val drift = scenePhase(motion, 16_000, RepeatMode.Reverse)
    val dust = scenePhase(motion, 9_000)
    val bursts = remember { mutableStateListOf<SparkBurst>() }
    val scope = rememberCoroutineScope()
    val touch = if (!motion) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val burst = SparkBurst(awaitFirstDown(requireUnconsumed = false).position)
            if (bursts.size >= MAX_BURSTS) bursts.removeAt(0)
            bursts.add(burst)
            scope.launch { burst.progress.animateTo(1f, tween(900)); bursts.remove(burst) }
        }
    }
    Box(modifier.clipToBounds().then(touch)) {
        Image(
            painter = painter,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize().graphicsLayer {
                scaleX = 1.12f; scaleY = 1.12f
                translationX = (drift.value - .5f) * size.width * .09f
                translationY = (.5f - drift.value) * size.height * .05f
            },
        )
        Canvas(Modifier.fillMaxSize()) {
            lightBeam(drift.value)
            floatingDust(dust.value)
            bursts.forEach { sparks(it.at, it.progress.value) }
        }
    }
}

private fun DrawScope.lightBeam(phase: Float) {
    val center = Offset(size.width * (.15f + .7f * phase), 0f)
    drawRect(Brush.radialGradient(listOf(SceneGold.copy(alpha = .30f), Color.Transparent), center, size.width * .55f))
}

internal fun DrawScope.floatingDust(phase: Float, amount: Int = 18, color: Color = SceneGold) {
    repeat(amount) { i ->
        val seed = i * .618034f % 1f
        // Not the same ratio as the seed: with it every speck fell on one diagonal line.
        val y = (i * .754878f + 1f - phase) % 1f
        val sway = sin((phase + seed) * 2f * PI.toFloat()) * 6.dp.toPx()
        val alpha = .15f + .6f * sin(y * PI.toFloat())
        val at = Offset(seed * size.width + sway, y * size.height)
        val radius = (1f + i % 3 * .7f).dp.toPx()
        drawCircle(color.copy(alpha = alpha * .25f), radius * 2.6f, at)
        drawCircle(color.copy(alpha = alpha), radius, at)
    }
}

private fun DrawScope.sparks(at: Offset, progress: Float) {
    val fade = 1f - progress
    repeat(12) { i ->
        val angle = i * PI.toFloat() / 6f
        val reach = (14f + 46f * progress + i % 3 * 6f).dp.toPx()
        drawCircle(SceneGold.copy(alpha = fade), (3.4f * fade + .6f).dp.toPx(),
            at + Offset(cos(angle) * reach, sin(angle) * reach + progress * progress * 18.dp.toPx()))
    }
}

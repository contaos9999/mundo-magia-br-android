package br.com.mundomagia.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import br.com.mundomagia.domain.AdventureNode
import br.com.mundomagia.domain.AdventureStory
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class StoryAir { FIREFLIES, DUST, STARS, SNOW, EMBERS, BUBBLES, RAIN }

/** The place of a story before and after its great spell, and where the eye goes in it (0..1). */
internal class StoryStageArt(val before: Int, val after: Int, val focus: Offset, val air: StoryAir, val lit: StoryAir = air, val glow: Color = Color(0xFFFFD27E))

internal val storyStages = mapOf(
    "garden-bridge" to StoryStageArt(R.drawable.story_garden_before, R.drawable.story_garden_after, Offset(.45f, .62f), StoryAir.FIREFLIES),
    "library" to StoryStageArt(R.drawable.story_library_before, R.drawable.story_library_after, Offset(.50f, .53f), StoryAir.DUST),
    "observatory" to StoryStageArt(R.drawable.story_observatory_before, R.drawable.story_observatory_after, Offset(.50f, .36f), StoryAir.DUST, StoryAir.STARS, Color(0xFF9FC4FF)),
    "river" to StoryStageArt(R.drawable.story_river_before, R.drawable.story_river_after, Offset(.50f, .52f), StoryAir.STARS),
    "egg" to StoryStageArt(R.drawable.story_egg_before, R.drawable.story_egg_after, Offset(.50f, .53f), StoryAir.DUST, StoryAir.FIREFLIES),
    "lake" to StoryStageArt(R.drawable.story_lake_before, R.drawable.story_lake_after, Offset(.52f, .56f), StoryAir.SNOW, glow = Color(0xFFBFE2FF)),
    "clock" to StoryStageArt(R.drawable.story_clock_before, R.drawable.story_clock_after, Offset(.50f, .45f), StoryAir.DUST),
    "train" to StoryStageArt(R.drawable.story_train_before, R.drawable.story_train_after, Offset(.66f, .53f), StoryAir.SNOW, StoryAir.STARS),
    "forest" to StoryStageArt(R.drawable.story_forest_before, R.drawable.story_forest_after, Offset(.50f, .50f), StoryAir.FIREFLIES),
    "ship" to StoryStageArt(R.drawable.story_ship_before, R.drawable.story_ship_after, Offset(.68f, .48f), StoryAir.BUBBLES),
    "potion" to StoryStageArt(R.drawable.story_potion_before, R.drawable.story_potion_after, Offset(.50f, .47f), StoryAir.BUBBLES, StoryAir.FIREFLIES),
    "stairs" to StoryStageArt(R.drawable.story_stairs_before, R.drawable.story_stairs_after, Offset(.50f, .50f), StoryAir.DUST),
    "forge" to StoryStageArt(R.drawable.story_forge_before, R.drawable.story_forge_after, Offset(.42f, .53f), StoryAir.EMBERS, glow = Color(0xFFFF9A4A)),
    "greenhouse" to StoryStageArt(R.drawable.story_greenhouse_before, R.drawable.story_greenhouse_after, Offset(.50f, .50f), StoryAir.FIREFLIES, glow = Color(0xFFFFA6E6)),
    "lighthouse" to StoryStageArt(R.drawable.story_lighthouse_before, R.drawable.story_lighthouse_after, Offset(.55f, .40f), StoryAir.RAIN, StoryAir.STARS),
    "mirror" to StoryStageArt(R.drawable.story_mirror_before, R.drawable.story_mirror_after, Offset(.50f, .52f), StoryAir.DUST, StoryAir.FIREFLIES, Color(0xFFB9A8FF)),
)

/** The cover in the list: one quarter of the picture is enough there. */
@Composable
internal fun StoryPoster(story: String, lit: Boolean, modifier: Modifier) {
    val art = storyStages.getValue(story)
    val resources = LocalContext.current.applicationContext.resources
    val id = if (lit) art.after else art.before
    val picture by produceState<ImageBitmap?>(null, id) {
        value = withContext(Dispatchers.IO) {
            BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2; inPreferredConfig = Bitmap.Config.RGB_565 })?.asImageBitmap()
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(CastleNight)) {
        picture?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(art.focus.x * 2 - 1, art.focus.y * 2 - 1)) }
    }
}

/** Full screen: the picture is the world of the story and everything else is in front of it. */
@Composable
internal fun StoryTheater(onClose: () -> Unit, content: @Composable () -> Unit) =
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) { MagicSceneHold(); content() }

/**
 * [magic] goes from 0 to 1 while a spell works. The camera comes close to hear a question and steps back to see the magic.
 * [panel] receives the bottom of the screen; while it is null only the picture is there.
 */
@Composable
internal fun StoryStageScene(story: AdventureStory, node: AdventureNode, magic: Float?, motion: Boolean, top: @Composable () -> Unit, panel: (@Composable ColumnScope.() -> Unit)?) {
    val art = storyStages.getValue(story.id)
    val before = castlePicture(art.before)
    val after = castlePicture(art.after)
    val phase = scenePhase(motion, 24_000, still = .4f)
    val lit = remember { Animatable(if (node.lit) 1f else 0f) }
    val near = remember { Animatable(if (motion) 0f else .6f) }
    val side = remember { Animatable(0f) }
    val open = panel != null
    LaunchedEffect(node.lit) { val to = if (node.lit) 1f else 0f; if (motion) lit.animateTo(to, tween(2_200)) else lit.snapTo(to) }
    LaunchedEffect(node.id, open) {
        val closer = when { !open -> 0f; node.complete || node.lit -> .45f; node.id == "start" -> .5f; else -> 1f }
        // Each moment is seen from a slightly different place, like another shot of the same film.
        val turn = if (!open) 0f else (node.id.hashCode().mod(5) - 2) / 2f
        if (motion) { launch { side.animateTo(turn, tween(5_000, easing = FastOutSlowInEasing)) }; near.animateTo(closer, tween(if (open) 5_000 else 1_300, easing = FastOutSlowInEasing)) }
        else { side.snapTo(turn); near.snapTo(closer) }
    }
    val camera = Modifier.graphicsLayer {
        val frame = pictureFrame(size)
        val zoom = 1.04f + .42f * near.value
        val eye = Offset(frame.left + frame.width * (art.focus.x + .05f * side.value), frame.top + frame.height * art.focus.y)
        transformOrigin = TransformOrigin(0f, 0f)
        scaleX = zoom; scaleY = zoom
        val drift = Offset(sin(phase.value * 2f * PI.toFloat()) * 6.dp.toPx(), cos(phase.value * 4f * PI.toFloat()) * 4.dp.toPx())
        translationX = (size.width * .5f - eye.x * zoom + drift.x).coerceIn(size.width * (1f - zoom), 0f)
        translationY = (size.height * (.5f - .18f * near.value) - eye.y * zoom + drift.y).coerceIn(size.height * (1f - zoom), 0f)
    }
    Box(Modifier.fillMaxSize().clipToBounds().background(CastleNight).testTag("story-stage")) {
        Box(Modifier.matchParentSize().then(camera).clearAndSetSemantics { }) {
            if (before != null) Image(before, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
            if (after != null) Image(after, null, Modifier.matchParentSize().graphicsLayer { alpha = lit.value }, contentScale = ContentScale.Crop)
            Canvas(Modifier.matchParentSize()) {
                val frame = pictureFrame(size)
                val eye = Offset(frame.left + frame.width * art.focus.x, frame.top + frame.height * art.focus.y)
                val beat = .5f + .5f * sin(phase.value * 26f * PI.toFloat())
                val reach = frame.width * .42f
                drawCircle(Brush.radialGradient(listOf(art.glow.copy(alpha = (.05f + .05f * beat) + lit.value * (.10f + .08f * beat)), Color.Transparent), eye, reach), reach, eye, blendMode = BlendMode.Plus)
                if (magic != null) spellWave(eye, frame.width, magic, art.glow)
            }
        }
        Canvas(Modifier.matchParentSize().clearAndSetSemantics { }) {
            storyAir(if (lit.value > .5f) art.lit else art.air, phase.value)
            // The bars of the cinema close a little while the magic happens.
            val bar = size.height * (if (magic == null) 0f else .055f * minOf(1f, magic * 6f, (1f - magic) * 6f).coerceAtLeast(0f))
            if (bar > 0f) { drawRect(Color.Black, size = Size(size.width, bar)); drawRect(Color.Black, Offset(0f, size.height - bar), Size(size.width, bar)) }
        }
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to CastleNight.copy(alpha = .62f), .17f to Color.Transparent, .6f to Color.Transparent, 1f to CastleNight.copy(alpha = if (open) .9f else .25f)))
            .safeDrawingPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
            top()
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                val limit = maxHeight
                if (panel != null) {
                    val rise = remember(node.id) { Animatable(if (motion) 0f else 1f) }
                    LaunchedEffect(node.id) { rise.animateTo(1f, tween(520, easing = FastOutSlowInEasing)) }
                    val shape = RoundedCornerShape(22.dp)
                    val scroll = rememberScrollState()
                    Column(
                        Modifier.widthIn(max = 620.dp).fillMaxWidth().heightIn(max = if (limit < 460.dp) limit else limit * .80f)
                            .graphicsLayer { alpha = rise.value; translationY = (1f - rise.value) * 40.dp.toPx() }
                            .clip(shape).background(Brush.verticalGradient(listOf(Color(0xD60B0E26), Color(0xF20B0E26)))).border(1.dp, Color(0xFFE9B95A), shape)
                            .verticalScroll(scroll).padding(14.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally,
                    ) { CompositionLocalProvider(LocalContentColor provides Color(0xFFF7EBD2), LocalPageScroll provides scroll) { panel() } }
                }
            }
        }
    }
}

/** The end of every story: the two friends, together. */
@Composable
internal fun StoryCelebration() {
    val picture = castlePicture(R.drawable.story_celebration)
    val phase = scenePhase(LocalMagicMotion.current, 9_000, androidx.compose.animation.core.RepeatMode.Reverse, still = .3f)
    val shape = RoundedCornerShape(16.dp)
    Box(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1.5f).clip(shape).background(CastleNight).border(1.5.dp, Color(0xFFFFD27E), shape).clearAndSetSemantics { }) {
        if (picture != null) Image(picture, null, Modifier.matchParentSize().graphicsLayer { scaleX = 1.02f + .07f * phase.value; scaleY = scaleX }, contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -.25f))
        Canvas(Modifier.matchParentSize()) { floatingDust(phase.value, 22) }
    }
}

/** One of the ways of the story. */
@Composable
internal fun StoryWay(text: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Box(
        Modifier.fillMaxWidth().clip(shape).background(Brush.horizontalGradient(listOf(Color(0xFF3B2F12), Color(0xFF1A1236))))
            .border(1.5.dp, Color(0xFFFFD27E), shape).clickable(enabled = enabled, role = Role.Button, onClickLabel = "Escolher", onClick = onClick)
            .heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = CastleLight, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium) }
}

/** The story is told aloud when the sound is on. It waits for the sound of the spell to end and never insists. */
@Composable
internal fun StoryVoice(moment: Any, text: String) {
    val voice = LocalMagicVoice.current
    LaunchedEffect(moment) {
        if (voice == null) return@LaunchedEffect
        delay(700)
        repeat(12) {
            if (voice.available()) { voice.speak(text) {}; return@LaunchedEffect }
            delay(500)
        }
    }
    DisposableEffect(Unit) { onDispose { voice?.stop() } }
}

private fun DrawScope.spellWave(eye: Offset, width: Float, magic: Float, color: Color) {
    val grown = 1f - (1f - magic) * (1f - magic)
    val fade = (1f - magic).coerceIn(0f, 1f)
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .85f * fade), color.copy(alpha = .55f * fade), Color.Transparent), eye, width * (.12f + .7f * grown)), width * (.12f + .7f * grown), eye, blendMode = BlendMode.Plus)
    repeat(3) { i ->
        val t = ((magic - i * .12f) / .76f).coerceIn(0f, 1f)
        if (t > 0f) drawCircle(color.copy(alpha = .7f * (1f - t)), width * .75f * t, eye, style = androidx.compose.ui.graphics.drawscope.Stroke((3f * (1f - t) + .5f).dp.toPx()), blendMode = BlendMode.Plus)
    }
    repeat(70) { i ->
        val a = i * 2.399963f + magic * (1.2f + i % 3 * .5f)
        val far = width * (.06f + .62f * grown * (.35f + (i * .618034f % 1f) * .65f))
        val at = eye + Offset(cos(a) * far, sin(a) * far * .8f - width * .12f * magic)
        drawCircle(color.copy(alpha = .35f * fade), (4f + i % 4).dp.toPx(), at, blendMode = BlendMode.Plus)
        drawCircle(Color.White.copy(alpha = fade), (1f + i % 3 * .6f).dp.toPx(), at)
    }
}

/** What floats in the air of each place. Whole turns per cycle, so the loop has no visible seam. */
private fun DrawScope.storyAir(air: StoryAir, phase: Float) {
    fun seed(i: Int) = i * .618034f % 1f
    fun turn(i: Int, turns: Int) = (phase * turns + i * .381966f) % 1f
    when (air) {
        StoryAir.DUST -> floatingDust(phase * 3f % 1f, 26)
        StoryAir.FIREFLIES -> repeat(24) { i ->
            val wave = phase * 2f * PI.toFloat()
            val at = Offset(size.width * (seed(i) + .05f * sin(wave * (2 + i % 3) + i)), size.height * (.18f + .7f * (i * .754878f % 1f) + .03f * cos(wave * (3 + i % 2) + i * 2f)))
            val shine = (.5f + .5f * sin(wave * (5 + i % 4) + i * 1.7f)).let { it * it }
            drawCircle(Color(0xFFFFE08A).copy(alpha = .22f * shine), 7.dp.toPx(), at, blendMode = BlendMode.Plus)
            drawCircle(Color(0xFFFFF6D0).copy(alpha = .95f * shine), 1.6.dp.toPx(), at)
        }
        StoryAir.STARS -> repeat(36) { i ->
            val shine = (.5f + .5f * sin((phase * (4 + i % 6) + seed(i)) * 2f * PI.toFloat())).let { it * it }
            val at = Offset(size.width * seed(i), size.height * .42f * (i * .754878f % 1f))
            drawCircle(Color(0xFFDDE8FF).copy(alpha = .2f * shine), 3.5.dp.toPx(), at)
            drawCircle(Color.White.copy(alpha = .9f * shine), (.7f + i % 3 * .4f).dp.toPx(), at)
        }
        StoryAir.SNOW -> repeat(60) { i ->
            val t = turn(i, 2 + i % 3)
            val at = Offset(size.width * ((seed(i) + .05f * sin((phase * (3 + i % 2) + seed(i)) * 2f * PI.toFloat()) + 1f) % 1f), size.height * t)
            drawCircle(Color.White.copy(alpha = .30f + .4f * seed(i + 3)), (.9f + i % 4 * .6f).dp.toPx(), at)
        }
        StoryAir.EMBERS -> repeat(40) { i ->
            val t = turn(i, 4 + i % 3)
            val at = Offset(size.width * (seed(i) + .04f * sin((phase * (5 + i % 3) + seed(i)) * 2f * PI.toFloat())), size.height * (1f - t))
            drawCircle(Color(0xFFFF9A4A).copy(alpha = .9f * (1f - t)), (.9f + i % 3 * .6f).dp.toPx(), at, blendMode = BlendMode.Plus)
        }
        StoryAir.BUBBLES -> repeat(22) { i ->
            val t = turn(i, 2 + i % 2)
            val at = Offset(size.width * (seed(i) + .02f * sin((phase * 6f + seed(i)) * 2f * PI.toFloat())), size.height * (1.02f - t))
            val r = (2f + i % 5 * 1.3f).dp.toPx()
            drawCircle(Color(0xFFD8F4FF).copy(alpha = .45f), r, at, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawCircle(Color.White.copy(alpha = .7f), r * .22f, at - Offset(r * .35f, r * .35f))
        }
        StoryAir.RAIN -> repeat(70) { i ->
            val t = turn(i, 22 + i % 7)
            val at = Offset(size.width * ((seed(i) - t * .08f + 1f) % 1f), size.height * t)
            drawLine(Color(0xFFBCD4FF).copy(alpha = .20f + .2f * seed(i + 5)), at, at + Offset(-3.dp.toPx(), 20.dp.toPx()), 1.dp.toPx(), StrokeCap.Round)
        }
    }
}

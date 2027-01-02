package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CanonicalSpell62
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How long a spell drawn by the app stays. A film stays for its own length. */
internal const val DRAWN_SPELL_MS = 5_000L

private val SpellLights = listOf(Color(0xFFFFD27E), Color(0xFF7FD9FF), Color(0xFFC9A2FF), Color(0xFF8FE3B0), Color(0xFFFF9E7A))

/** Each spell always has the same light. */
internal fun spellLight(id: String) = SpellLights[id.sumOf { it.code } % SpellLights.size]

/** The whole screen belongs to the spell. [drawn] shows the app's own magic when there is no film for it. */
@Composable
internal fun SpellStage(spellId: String, drawn: Boolean, closeLabel: String, onEmergencyStop: () -> Unit, onClose: () -> Unit, film: @Composable () -> Unit) {
    val record = CanonicalSpell62.find(spellId)
    val light = spellLight(spellId)
    val close by rememberUpdatedState(onClose)
    if (drawn) LaunchedEffect(spellId) { delay(DRAWN_SPELL_MS); close() }
    val motion = LocalMagicMotion.current
    val dust = scenePhase(motion, 6_000)
    val wave = scenePhase(motion, 2_600, still = .45f)
    BoxWithConstraints(Modifier.fillMaxSize().testTag("spell-stage").background(Brush.verticalGradient(listOf(Color(0xFF02040C), Color(0xFF0B1A3C), Color(0xFF02040C))))) {
        val height = maxHeight
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }) {
            drawRect(Brush.radialGradient(listOf(light.copy(alpha = .55f), light.copy(alpha = .14f), Color.Transparent), center, size.maxDimension * .55f))
            if (drawn) spellWave(wave.value, light)
            floatingDust(dust.value, 34, light)
        }
        Column(Modifier.fillMaxWidth().heightIn(min = height).verticalScroll(rememberScrollState()).safeDrawingPadding().padding(vertical = 12.dp),
            Arrangement.SpaceBetween, Alignment.CenterHorizontally) {
            Button(onClick = onEmergencyStop, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 48.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text("Parar tudo") }
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
                Text(record?.spell?.name ?: spellId, Modifier.fillMaxWidth().padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = Color(0xFFFFE9B8), // The dark edge keeps the name readable when a ring passes behind it.
                    style = MaterialTheme.typography.displaySmall.copy(shadow = Shadow(Color(0xFF02040C), Offset.Zero, 24f)), textAlign = TextAlign.Center)
                if (drawn) record?.let { SpellGestureSymbol(it.steps, Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(300.dp), framed = false) } else film()
            }
            OutlinedButton(onClick = onClose, modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(min = 48.dp),
                shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text(closeLabel) }
        }
    }
}

/** Soft waves of light and embers that leave the centre, as if the tip of the wand were there. */
private fun DrawScope.spellWave(phase: Float, light: Color) {
    repeat(3) { ring ->
        val at = (phase + ring / 3f) % 1f
        // A wave has no edge: the light swells and fades across its width.
        val reach = size.minDimension * (.12f + .66f * at)
        val fade = (1f - at) * (1f - at)
        drawCircle(Brush.radialGradient(.52f to Color.Transparent, .80f to light.copy(alpha = .30f * fade), .90f to light.copy(alpha = .62f * fade), 1f to Color.Transparent, center = center, radius = reach),
            reach, center, blendMode = BlendMode.Plus)
    }
    repeat(28) { i ->
        val at = (phase + i * .381966f) % 1f
        val angle = i * 2f * PI.toFloat() / 28f
        val way = Offset(cos(angle), sin(angle))
        val reach = size.minDimension * (.08f + .62f * at)
        ember(center + way * reach, (2f + 3f * (1f - at)).dp.toPx(), Color(0xFFFFD79A).copy(alpha = (1f - at) * .8f))
    }
}

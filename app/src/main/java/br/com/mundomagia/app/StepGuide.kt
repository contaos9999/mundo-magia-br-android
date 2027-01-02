package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.LabGesture

private val StepGold = Color(0xFFFFD27E)
private val StepBlue = Color(0xFF7DB8FF)

/** One drawing and one short sentence. [draw] receives 0..1 and must also make sense standing still.
 * [room] is the place behind the objects; the gestures have none, so the line to follow is all there is. */
internal class MagicStep(val text: String, val room: Int? = null, val draw: DrawScope.(Float) -> Unit)

/** Guides already seen since the app opened, so they fold by themselves on the next visit. */
private val seenGuides = mutableStateMapOf<String, Boolean>()

@Composable
internal fun MagicStepGuide(id: String, steps: List<MagicStep>) {
    var step by rememberSaveable(id) { mutableIntStateOf(0) }
    val voice = LocalMagicVoice.current
    if (seenGuides[id] == true) {
        OutlinedButton(onClick = { step = 0; seenGuides[id] = false }, Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Ver de novo como se faz")
        }
        return
    }
    val current = steps[step.coerceIn(steps.indices)]
    val phase = scenePhase(LocalMagicMotion.current, 2_600, still = 1f)
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Color(0xFF14243B), contentColor = Color(0xFFF8F1E2)) {
        Column(Modifier.padding(14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            Canvas(
                Modifier.fillMaxWidth().height(168.dp).clip(RoundedCornerShape(14.dp))
                    .background(Brush.radialGradient(listOf(Color(0xFF24407A), Color(0xFF0A1730)))),
            ) {
                current.room?.let { backdrop(it) }
                current.draw(this, phase.value)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(current.text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                    textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                ListenButton(current.text)
            }
            Row(Modifier.semantics { contentDescription = "Passo ${step + 1} de ${steps.size}" }, Arrangement.spacedBy(8.dp)) {
                steps.indices.forEach { i ->
                    Canvas(Modifier.size(20.dp)) { objectArt(if (i <= step) R.drawable.obj_star_gold else R.drawable.obj_star_dim, center, size.minDimension) }
                }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                if (step > 0) OutlinedButton(onClick = { step-- }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Voltar") }
                Button(onClick = {
                    voice?.stop?.invoke()
                    if (step < steps.lastIndex) step++ else seenGuides[id] = true
                }, Modifier.weight(1f).heightIn(min = 48.dp)) { Text(if (step < steps.lastIndex) "Próximo" else "Já sei!") }
            }
        }
    }
}

/** The three steps of every touch gesture. The line is the same one the recognizer accepts. */
internal val touchGestureSteps = listOf(
    MagicStep("Escolha um desenho.") { phase ->
        val cell = size.width / 4f
        listOf(LabGesture.CIRCLE, LabGesture.ZIGZAG, LabGesture.UP).forEachIndexed { i, gesture ->
            val center = Offset(cell * (i + 1), size.height / 2f)
            val chosen = i == (phase * 2.99f).toInt()
            if (chosen) objectGlow(center, size.height * .46f, .6f)
            gestureDrawing(gesture, center, size.height * .42f, if (chosen) StepGold else StepGold.copy(alpha = .5f), 4.dp.toPx())
        }
    },
    MagicStep("Passe o dedo por cima da linha.") { phase ->
        val guide = gestureDrawing(LabGesture.ZIGZAG, center, size.height * .66f, StepGold.copy(alpha = .5f), 5.dp.toPx())
        val at = phase * (guide.size - 1)
        val i = at.toInt().coerceIn(0, guide.size - 2)
        val tip = guide[i] + (guide[i + 1] - guide[i]) * (at - i)
        metalRod(guide.take(i + 1) + tip, 3.5.dp.toPx(), StepBlue)
        finger(tip)
    },
    MagicStep("Solte o dedo e veja a magia!") { phase ->
        repeat(3) { ring ->
            val p = (phase + ring / 3f) % 1f
            objectGlow(center, size.height * (.16f + .40f * p), (1f - p) * .5f, StepGold)
        }
        star(center, size.height * .2f)
        floatingDust(phase, 14, StepGold)
    },
)

private fun DrawScope.finger(tip: Offset) {
    objectGlow(tip, 20.dp.toPx(), .8f, StepBlue)
    // In the picture the tip of the finger is at 29% of the width and 16% of the height.
    val side = 96.dp.toPx()
    objectArt(R.drawable.obj_finger, tip + Offset(side * .21f, side * .34f), side / OBJECT_FRAME)
}


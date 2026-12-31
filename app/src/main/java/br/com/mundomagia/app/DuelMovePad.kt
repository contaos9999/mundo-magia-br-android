package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.DuelMove
import br.com.mundomagia.domain.GestureCoach

/** The way every duel is played: draw one of three movements, or press its button.
 * [onPlay] still goes through the rules, the turn and the session of the duel that owns it. */
@Composable
internal fun DuelMovePad(turn: Int, profileId: String, motion: Boolean, buttons: MutableState<Boolean>, minConfidence: Double = .85, onPlay: (DuelMove) -> Unit) {
    // Kept by the duel: the choice stays while the other player has the turn.
    var withButtons by buttons
    var hint by remember(turn) { mutableStateOf<String?>(null) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        duelGestures.forEach { (move, gesture) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                SpellGestureSymbol(listOf(gesture), Modifier.fillMaxWidth().height(84.dp), motion = motion)
                if (withButtons) OutlinedButton(onClick = { onPlay(move) }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    contentPadding = PaddingValues(4.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text(duelMoveName(move)) }
                else Text(duelMoveName(move), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
    GestureHint(hint)
    if (!withButtons) key(turn) {
        TouchTrainingPad(null, true, onStart = {}, onComplete = { points ->
            val seen = recognizeTouch(profileId, points, minConfidence).spellId
            val move = duelGestures.entries.firstOrNull { it.value.id == seen }?.key
            if (move != null) onPlay(move) else hint = if (points.size < 5) GestureCoach.hint(null, points) else "Quase! Faça um dos três desenhos."
        }, motionAllowed = motion, guidance = "Faça um dos três desenhos aqui.")
    }
    TextButton(onClick = { withButtons = !withButtons; hint = null }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (withButtons) "Jogar com desenhos" else "Jogar com botões")
    }
}

/** Between two turns on the same phone: whose turn it is, large, and one button. */
@Composable
internal fun PassThePhone(name: String, house: String, enabled: Boolean, onReady: () -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp), color = Color(0xFF14243B), border = BorderStroke(1.dp, Color(0xFFB89A58))) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            ProfileCrest(house, Modifier.size(96.dp))
            Text("Passe o celular para $name", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Button(enabled = enabled, onClick = onReady, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Sou eu! Vamos lá") }
        }
    }
}

/** Steps with a number and a bar, the same in every guided screen of the duel. */
@Composable
internal fun StepTrack(step: Int, total: Int) {
    MagicProgressTrack("Passo $step de $total", step, total)
}

/** Two phones: one shows the code, the other looks at it. */
@Composable
internal fun PhonePicture(showing: Boolean, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current, 2_200, androidx.compose.animation.core.RepeatMode.Reverse, still = .6f)
    androidx.compose.foundation.Canvas(modifier.clearAndSetSemantics { }) {
        val p = Pen(this, center, size.minDimension / 100f)
        p.box(Color(0xFFB89A58), -25f, -46f, 50f, 92f)
        p.box(Color(0xFF0B1636), -21f, -39f, 42f, 74f)
        p.dot(Color(0xFF0B1636), 0f, 41f, 2.5f)
        if (showing) {
            p.box(Color.White, -17f, -20f, 34f, 34f)
            listOf(-14f to -17f, 5f to -17f, -14f to 2f).forEach { (x, y) -> p.box(Color.Black, x, y, 9f, 9f); p.box(Color.White, x + 2.5f, y + 2.5f, 4f, 4f) }
            for (i in 0 until 9) if (i % 2 == 0) p.box(Color.Black, 4f + i % 3 * 4f, 2f + i / 3 * 4f, 4f, 4f)
            p.ring(Color(0xFFFFD27E).copy(alpha = .3f + .6f * phase.value), 0f, -3f, 30f, 2f)
        } else {
            p.ring(Color(0xFFFFD27E), 0f, -3f, 15f, 3f); p.dot(Color(0xFF7DB8FF), 0f, -3f, 8f); p.dot(Color.White, -3f, -6f, 2.5f)
            p.line(Color(0xFFFFD27E), -18f, -22f + 38f * phase.value, 18f, -22f + 38f * phase.value, 2f)
        }
    }
}

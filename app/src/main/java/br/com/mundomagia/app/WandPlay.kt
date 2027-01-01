package br.com.mundomagia.app

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import br.com.mundomagia.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal enum class WandKnowledge { LOOKING, NO_OWNER, OTHER_OWNER, UNTAUGHT, READY }

/** What the connected wand can do in the games of the chosen profile. */
internal class WandPlay(val lab: CasterLab, val onTeach: () -> Unit) {
    var knowledge by mutableStateOf(WandKnowledge.LOOKING)
    var model by mutableStateOf<PhysicalTemplateModel?>(null)
}

/** Null where the wand has another use, as in a network duel. */
internal val LocalWandPlay = staticCompositionLocalOf<WandPlay?> { null }

/** Looks up whose wand this is and what it learned. Nothing to type and nothing leaves the phone. */
@Composable
internal fun rememberWandPlay(lab: CasterLab, profileId: String?, onTeach: () -> Unit): WandPlay {
    val context = LocalContext.current
    val teach by rememberUpdatedState(onTeach)
    val play = remember(lab) { WandPlay(lab) { teach() } }
    LaunchedEffect(play, lab.connectionToken, lab.kind, profileId) {
        play.knowledge = WandKnowledge.LOOKING; play.model = null
        val address = lab.wandAddress() ?: return@LaunchedEffect
        val (knowledge, model) = try {
            withContext(Dispatchers.IO) {
                val binding = WandBindingVault(context).read(address)
                val model = binding?.takeIf { it.profileId == profileId }?.let { PhysicalModelVault(context, it.modelScope).read() }?.takeIf { it.calibration != null }
                when {
                    binding == null -> WandKnowledge.NO_OWNER
                    binding.profileId != profileId -> WandKnowledge.OTHER_OWNER
                    model == null -> WandKnowledge.UNTAUGHT
                    else -> WandKnowledge.READY
                } to model
            }
        } catch (e: CancellationException) { throw e } catch (_: Exception) { WandKnowledge.UNTAUGHT to null }
        play.model = model; play.knowledge = knowledge
    }
    return play
}

/** Holding the four points starts a movement and letting go ends it. Returns true while a movement is being read. */
@Composable
internal fun rememberWandHold(lab: CasterLab, enabled: Boolean, onRelease: () -> Unit): Boolean {
    val release by rememberUpdatedState(onRelease)
    val mine = remember(lab) { mutableStateOf(false) }
    val held = lab.held
    DisposableEffect(lab, enabled) {
        val end = { if (mine.value) { mine.value = false; release() } }
        if (enabled) lab.onRelease = end
        onDispose {
            if (lab.onRelease === end) lab.onRelease = null
            if (mine.value) { mine.value = false; lab.discardExample() }
        }
    }
    LaunchedEffect(lab, held, enabled, lab.authorized, lab.subscribed) {
        if (!held || !enabled || !lab.authorized || !lab.subscribed) return@LaunchedEffect
        // The hand settles first: a movement is only read from a wand at rest.
        delay(350)
        repeat(10) {
            if (mine.value || lab.capturing) return@LaunchedEffect
            lab.whenFree { if (lab.held && lab.onRelease != null && !lab.capturing && lab.beginExample()) mine.value = true }
            delay(200)
        }
    }
    LaunchedEffect(lab.capturing) { if (!lab.capturing) mine.value = false }
    return mine.value
}

/** The line under every drawing area. It is empty without a wand, so the finger game stays as it was. */
@Composable
internal fun WandPadLine(play: WandPlay, enabled: Boolean, onMovement: (LabGesture, Long) -> Unit) {
    val lab = play.lab
    if (lab.kind != CasterKind.WAND) return
    when (play.knowledge) {
        WandKnowledge.LOOKING -> return
        WandKnowledge.OTHER_OWNER -> { WandBanner("Esta varinha é de outra pessoa. Use o dedo."); return }
        WandKnowledge.NO_OWNER, WandKnowledge.UNTAUGHT -> {
            WandBanner("Sua varinha chegou! Ensine os movimentos para fazer magia com ela.")
            OutlinedButton(onClick = play.onTeach, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Ensinar a varinha") }
            return
        }
        WandKnowledge.READY -> Unit
    }
    // The permission opens with the drawing area and ends with the page: closing it here would end the game too.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(lab, lab.connectionToken, owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { if (!lab.authorized && !lab.sceneRunning) lab.openSession(); delay(300) }
        }
    }
    val movement by rememberUpdatedState(onMovement)
    var hint by remember { mutableStateOf<String?>(null) }
    val reading = rememberWandHold(lab, enabled) {
        val model = play.model
        val reference = model?.calibration
        if (reference == null) lab.discardExample()
        else {
            val capture = lab.finishGesture(reference)
            val gesture = capture?.let { PhysicalTemplateLearning.classify(model, it.feature) }
            hint = when {
                capture == null -> "Não consegui ler. Segure parado, na posição da aula, faça o movimento e solte."
                gesture == null -> "Quase! A varinha não conhece esse movimento. Olhe o desenho e tente de novo."
                else -> null
            }
            if (capture != null && gesture != null) movement(gesture, capture.lastPacketAt - capture.firstPacketAt)
        }
    }
    WandBanner(when {
        !enabled -> "A varinha espera um pouquinho."
        !lab.authorized || !lab.subscribed -> "Acordando a varinha..."
        reading && lab.capturedCount > 0 -> "Agora! Faça o movimento e solte."
        reading || lab.held -> "Segure parado..."
        else -> hint ?: "Com a varinha: segure os quatro pontos, faça o movimento e solte."
    }, glowing = reading && lab.capturedCount > 0)
}

/** The same answers of the buttons above, chosen with the wand. Nothing appears without a wand that learned. */
@Composable
internal fun WandChoice(options: List<String>, enabled: Boolean, onPick: (Int) -> Unit) {
    val play = LocalWandPlay.current ?: return
    if (options.isEmpty() || play.lab.kind != CasterKind.WAND) return
    if (play.knowledge == WandKnowledge.READY) {
        val ways = remember(options) { WandAnswer.of(options) }
        val answer = remember(options) { WandAnswer(ways) }
        var made by remember(options) { mutableIntStateOf(0) }
        AccessibleSectionTitle("Ou responda com a varinha", large = false)
        // The cards of the spells already show the same movements.
        if (ways == WandAnswer.simple(options.size)) options.forEachIndexed { i, option ->
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                SpellGestureSymbol(ways[i], Modifier.width((72 + 36 * (ways[i].size - 1)).dp).height(64.dp))
                Text(option, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            }
        }
        if (made > 0) GestureHint("Muito bem! Agora faça o próximo.")
        WandPadLine(play, enabled) { gesture, _ ->
            val picked = answer.take(gesture)
            made = answer.progress
            picked?.let(onPick)
        }
    } else WandPadLine(play, enabled) { _, _ -> }
}

@Composable
internal fun WandBanner(text: String, glowing: Boolean = false) {
    Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), color = if (glowing) Color(0xFF3B2F12) else Color(0xFF14243B),
        contentColor = Color(0xFFFFE9B8), border = BorderStroke(if (glowing) 2.dp else 1.dp, if (glowing) Color(0xFFFFD27E) else Color(0xFFB89A58))) {
        Row(Modifier.padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
            DevicePicture(NearbyKind.WAND, Modifier.size(44.dp))
            Text(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
        }
    }
}

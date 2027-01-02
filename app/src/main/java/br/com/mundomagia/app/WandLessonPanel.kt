package br.com.mundomagia.app

import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.WandLesson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val STILL_SAMPLES = 48

/** Hold, move, let go: the wand learns one movement at a time and nothing has to be pressed on the phone. */
@Composable
internal fun WandLessonPanel(lab: CasterLab, binding: WandBinding, onTaught: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val connection = lab.connectionToken
    val vault = remember(binding.modelScope) { PhysicalModelVault(context, binding.modelScope) }
    var lesson by remember { mutableStateOf<WandLesson?>(null) }
    var turn by remember { mutableIntStateOf(0) }
    var saving by remember { mutableStateOf(false) }
    var learned by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    fun finish(current: WandLesson) {
        val authorize = lab.modelWriteGate(binding.profileId, connection)
        if (authorize == null) { hint = "A varinha não está pronta. Toque em Guardar de novo."; return }
        saving = true
        scope.launch {
            try {
                val model = withContext(Dispatchers.IO) {
                    current.finish(vault.read())?.also {
                        check(vault.saveCalibration(current.calibration) { enqueue -> authorize { ensureActive(); enqueue() } })
                        check(vault.save(it) { enqueue -> authorize { ensureActive(); enqueue() } })
                    }
                }
                turn++
                if (model != null) { lab.keptLesson = null; learned = true; hint = null; onTaught() }
                else if (current.stuck) { lab.keptLesson = null; lesson = null; hint = "Os movimentos ficaram parecidos demais. Vamos recomeçar?" }
                else hint = "Quase lá! Vamos repetir só os que se confundiram."
            } catch (e: CancellationException) { throw e } catch (_: Exception) { hint = "Não consegui guardar. Toque em Guardar de novo." }
            finally { saving = false }
        }
    }
    AccessibleSectionTitle("Aula da varinha", large = false)
    val current = lesson
    val step = remember(current, turn) { current?.step }
    val kept = lab.keptLesson?.takeIf { it.first == binding.modelScope }?.second
    if (learned) {
        GestureHint("A varinha aprendeu! Agora ela faz magia no treino, na escola e nas aventuras.")
        Button(onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Pronto") }
        return
    }
    val reading = rememberWandHold(lab, !saving && (current == null || step != null)) {
        if (current == null) { lab.discardExample(); hint = "Foi rápido demais. Segure parado até eu avisar." }
        else {
            val capture = lab.finishGesture(current.calibration)
            if (capture != null && current.take(capture.feature)) {
                hint = null; turn++
                view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
                if (current.step == null) finish(current)
            } else hint = "Não consegui ler. Segure parado primeiro, faça o movimento e solte."
        }
    }
    // The position at rest is read while the hand is still there, so letting go does not shake it.
    val still = current == null && reading && lab.capturedCount >= STILL_SAMPLES
    LaunchedEffect(still) {
        if (still) {
            val rest = lab.finishCalibration()
            if (rest == null) hint = "Mexeu um pouquinho. Solte e segure de novo, sem mexer."
            // What was taught only holds in the position where it was taught.
            else if (kept != null && !kept.calibration.accepts(rest)) hint = "A posição mudou. Segure a varinha como antes para continuar."
            else { lesson = kept ?: WandLesson(rest).also { lab.keptLesson = binding.modelScope to it }; hint = null; view.performHapticFeedback(HapticFeedbackConstants.CONFIRM) }
        }
    }
    GestureHint(hint)
    when {
        current == null && kept != null -> {
            MagicProgressTrack("${kept.done} de ${kept.total} movimentos", kept.done, kept.total)
            MagicGuidance("Sua aula ficou guardada! Segure os quatro pontos como antes, sem mexer, até o celular tremer.",
                details = "A aula continua de onde parou se a varinha estiver na mesma posição. Ela fica guardada enquanto o aplicativo estiver aberto.")
            TextButton(onClick = { lab.keptLesson = null; hint = null }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Começar a aula de novo") }
        }
        current == null -> MagicGuidance("Segure os quatro pontos, sem mexer, até o celular tremer. Essa é a posição da aula.",
            details = "A varinha precisa começar cada movimento nesta mesma posição. Se ela desconectar, a aula continua de onde parou.")
        step != null -> {
            MagicProgressTrack("${current.done} de ${current.total} movimentos", current.done, current.total)
            if (step.label == null) MagicGuidance("Agora invente um movimento diferente dos seis desenhos.",
                details = "Assim a varinha aprende o que não é feitiço e erra menos.")
            else {
                AccessibleSectionTitle("Faça: " + step.label!!.ptName(), large = false)
                SpellGestureSymbol(listOf(step.label!!), Modifier.fillMaxWidth().height(180.dp))
            }
        }
        saving -> MagicGuidance("Guardando o que a varinha aprendeu...")
        else -> Button(onClick = { finish(current) }, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Guardar de novo") }
    }
    if (current == null || step != null) WandBanner(when {
        !lab.authorized || !lab.subscribed -> "Acordando a varinha..."
        reading && lab.capturedCount > 0 -> if (current == null) "Continue parado..." else "Agora! Faça o movimento e solte."
        current != null && !reading && lab.held -> "Pode soltar."
        reading || lab.held -> "Segure parado..."
        else -> "Segure os quatro pontos da varinha."
    }, glowing = reading && lab.capturedCount > 0)
    OutlinedButton(enabled = !saving, onClick = onClose, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Sair da aula") }
}

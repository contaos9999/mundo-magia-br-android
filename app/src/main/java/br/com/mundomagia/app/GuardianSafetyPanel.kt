package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.AudioSafetyPolicy
import kotlinx.coroutines.*

/** The emergency button explained, what the phone itself guards, and the loudest sound allowed. */
@Composable
internal fun GuardianSafetyPanel(limit: AudioLimit, onStopAll: () -> Unit) {
    val scope = rememberCoroutineScope()
    val owner = LocalDeviceOwner.current
    var busy by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var current by remember(limit) { mutableIntStateOf(limit.percent()) }
    var draft by remember(limit) { mutableIntStateOf(current) }
    val statusNotice = remember { NoticeState("") }
    var status by statusNotice
    MagicGuidance("Esta parte é para um adulto.")
    MMBRSectionCard("Parada de emergência") {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Canvas(Modifier.size(56.dp).clearAndSetSemantics { }) {
                drawCircle(Color(0xFFD9363E))
                val a = size.minDimension * .3f
                drawRect(Color.White, Offset(center.x - a / 2, center.y - a / 2), Size(a, a))
            }
            Text("O botão vermelho, no alto da tela, para tudo na hora. Não pede senha.", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        }
        GuardianNote("O ícone vermelho no canto superior direito encerra as sessões, desconecta a varinha, interrompe os efeitos locais, revoga as autorizações e cancela as programações residenciais. O acionamento é imediato. Confira se os efeitos físicos cessaram: um comando já enviado a um equipamento pode não ser reversível.")
    }
    MMBRSectionCard("Quem protege é o celular") {
        Text("O aplicativo não tem senha própria. Em três lugares, ele pede a digital ou o bloqueio de tela deste celular:")
        Text("1. Na chave da casa e ao juntar ou tirar lâmpadas.")
        Text("2. Na sala privada pela internet.")
        Text("3. No limite do som.")
        GuardianNote("A proteção só vale se a digital da criança não estiver cadastrada neste celular. O aplicativo não vê nem guarda a sua digital.")
    }
    MMBRSectionCard("Altura do som") {
        MagicProgressTrack("Som até $current%", current, AudioSafetyPolicy.MAX_PERCENT)
        MagicGuidance("Escolha a altura máxima dos sons do aplicativo.", details = "Não altera o volume do aparelho nem o volume da varinha ou da TV.")
        OutlinedButton(enabled = !busy, onClick = { editing = !editing; draft = current }, shape = MMBRControlShape, colors = mmbrSecondaryColors()) {
            Text(if (editing) "Cancelar ajuste de áudio" else "Ajustar limite de áudio")
        }
        if (editing) {
            Text("Novo limite: $draft%")
            Slider(draft.toFloat(), { draft = it.toInt().coerceIn(0, AudioSafetyPolicy.MAX_PERCENT) }, enabled = !busy,
                valueRange = 0f..AudioSafetyPolicy.MAX_PERCENT.toFloat(), steps = AudioSafetyPolicy.MAX_PERCENT - 1, modifier = Modifier.testTag("parentAudioLimit"))
            Button(enabled = !busy, onClick = {
                val requested = draft
                busy = true
                scope.launch {
                    try {
                        val answer = owner.confirm("Mudar o limite do som para $requested%")
                        val saved = withContext(Dispatchers.IO) { limit.save(requested, answer) }
                        // Sounds already playing keep the earlier limit, so they stop.
                        if (saved) onStopAll()
                        current = limit.percent()
                        status = if (saved) "Limite de áudio atualizado." else answer.message.ifEmpty { "Ajuste de áudio recusado." }
                        if (saved) editing = false
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "Ajuste de áudio não confirmado." }
                    finally { busy = false }
                }
            }, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Confirmar limite de áudio") }
        }
    }
    NoticeText(status, revision = statusNotice.revision, persistent = busy)
}

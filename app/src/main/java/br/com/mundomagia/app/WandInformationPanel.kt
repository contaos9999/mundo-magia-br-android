package br.com.mundomagia.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

internal const val NOT_INFORMED = "Não informado"

/** Everything the page shows about the wand or the box, live or from the last connection. */
internal class WandReading(val kind: CasterKind, val live: Boolean, val battery: Int?, val rssi: Int?, val firmware: String,
    val facts: Map<WandInfoStep, String>, val mtu: Int?, val inventory: List<String>, val diagnostics: CasterConnectionDiagnostics)

internal fun BleLab.reading(): WandReading? = caster.kind?.let {
    WandReading(it, true, caster.batteryPercent, linkRssi, caster.firmware, caster.facts, caster.negotiatedMtu, inventory, diagnostics)
} ?: lastSeen?.let { WandReading(it.kind, false, it.battery, it.rssi, it.firmware, it.facts, it.mtu, it.inventory, it.diagnostics) }

private fun WandReading.firmwareText() = firmware.takeIf { it != "Não consultado" } ?: NOT_INFORMED

internal fun durationText(seconds: Int): String = when {
    seconds < 60 -> "$seconds s"
    seconds < 3600 -> "${seconds / 60} min ${seconds % 60} s"
    else -> "${seconds / 3600} h ${seconds % 3600 / 60} min"
}

internal fun WandEvent.sentence(): String = listOfNotNull(cause.title,
    seconds?.takeIf { cause != WandEventCause.CONNECTED }?.let { "durou " + durationText(it) },
    rssi?.let { "sinal $it dBm" }, battery?.let { "bateria $it%" }, status?.let { "código $it" }).joinToString(" · ")

private fun WandEvent.whenText() = SimpleDateFormat("dd/MM HH:mm:ss", Locale.forLanguageTag("pt-BR")).format(Date(at))

/** Text to ask for help. It carries no serial number, address, device name or profile. */
internal fun wandReport(reading: WandReading?, drops: Int, events: List<WandEvent>): String = buildString {
    appendLine("Relatório da varinha, Mundo Magia BR")
    appendLine("Android: API ${Build.VERSION.SDK_INT}")
    reading?.let {
        appendLine("Aparelho: " + if (it.kind == CasterKind.WAND) "varinha" else "caixa")
        appendLine("Agora: " + if (it.live) "conectada" else "desconectada; dados da última conexão")
        appendLine("Bateria: " + (it.battery?.let { v -> "$v%" } ?: NOT_INFORMED))
        appendLine("Sinal: " + (it.rssi?.let { v -> "$v dBm" } ?: NOT_INFORMED))
        appendLine("Firmware: " + it.firmwareText())
        if (it.kind == CasterKind.WAND) appendLine("Modelo: " + (WandModel.name(it.facts[WandInfoStep.MODEL]) ?: NOT_INFORMED))
        appendLine("Tamanho das mensagens (MTU): " + (it.mtu ?: NOT_INFORMED))
        for ((cause, total) in it.diagnostics.failures) appendLine("${cause.title}: $total")
    }
    appendLine("Quedas desde que o aplicativo abriu: $drops")
    appendLine("Histórico:")
    if (events.isEmpty()) appendLine("Nada registrado.")
    events.asReversed().forEach { appendLine(it.whenText() + " · " + it.sentence()) }
}.trim()

@Composable
private fun Fact(name: String, value: String) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Text(name, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.End, color = DeviceGold)
    }
}

/** All that the wand tells about itself. Nothing to type: it appears as soon as the wand connects. */
@Composable
internal fun WandInformationPanel(lab: BleLab) {
    val reading = lab.reading()
    val context = LocalContext.current
    if (reading != null) WandFacts(reading, lab.caster, lab.drops, lab.events)
    if (lab.events.isEmpty()) return
    AdultTools("Histórico da conexão") {
        lab.events.asReversed().forEach { Text(it.whenText() + "\n" + it.sentence(), style = MaterialTheme.typography.bodySmall) }
        MagicGuidance("Guardo os últimos ${WandHistory.LIMIT} acontecimentos neste celular.", details = "O relatório copiado não leva número de série, endereço, nome do aparelho nem perfil.")
        var copied by remember { mutableStateOf(false) }
        OutlinedButton(onClick = {
            val text = wandReport(lab.reading(), lab.drops, lab.events)
            copied = runCatching {
                (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Relatório da varinha", text))
            }.isSuccess
        }, modifier = Modifier.heightIn(min = 48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Copiar relatório") }
        if (copied) Text("Relatório copiado. Agora é só colar onde quiser.")
    }
}

@Composable
internal fun WandFacts(reading: WandReading, caster: CasterLab, drops: Int, events: List<WandEvent>) {
    val wand = reading.kind == CasterKind.WAND
    var show by rememberSaveable { mutableStateOf(false) }
    val now by produceState(SystemClock.elapsedRealtime(), reading.live) { while (reading.live) { value = SystemClock.elapsedRealtime(); delay(1_000) } }
    fun fact(step: WandInfoStep) = reading.facts[step] ?: NOT_INFORMED
    fun private(step: WandInfoStep) = reading.facts[step]?.let { if (show || it == "Nenhuma") it else maskedIdentifier(it) } ?: NOT_INFORMED
    MMBRSectionCard(if (wand) "Minha varinha" else "Minha caixa") {
        if (!reading.live) Text("Dados da última conexão.")
        Fact("Bateria", reading.battery?.let { "$it%" } ?: NOT_INFORMED)
        Fact("Sinal", reading.rssi?.let { NearbyDevices.signalWords(it) + " ($it dBm)" } ?: NOT_INFORMED)
        Fact("Firmware", reading.firmwareText())
        if (wand) {
            Fact("Modelo", WandModel.name(reading.facts[WandInfoStep.MODEL]) ?: NOT_INFORMED)
            Fact("Código do produto", fact(WandInfoStep.PRODUCT))
            Fact("Número de série", private(WandInfoStep.SERIAL))
            Fact("Caixa pareada", private(WandInfoStep.BOX_ADDRESS))
            val hidden = listOf(WandInfoStep.SERIAL, WandInfoStep.BOX_ADDRESS).any { reading.facts[it]?.let { v -> v != "Nenhuma" } == true }
            if (hidden) TextButton(onClick = { show = !show }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (show) "Esconder os números" else "Mostrar os números") }
            if (reading.live) {
                Fact("Botões tocados", caster.contactMask?.let { mask -> "${Integer.bitCount(mask and 15)} de 4" } ?: "Nenhum ainda")
                Fact("Último feitiço da varinha", caster.lastSpell ?: "Nenhum ainda")
            }
        }
        if (reading.live) Fact("Conectada há", durationText(((now - caster.connectedSince).coerceAtLeast(0) / 1000).toInt()))
        Fact("Quedas", drops.toString())
        events.lastOrNull { it.cause != WandEventCause.CONNECTED }?.let { Fact("Última saída", it.cause.title) }
    }
    AdultTools("Dados técnicos do Bluetooth") {
        Text("Tamanho das mensagens (MTU): " + (reading.mtu ?: NOT_INFORMED))
        Text("Tentativas de reconexão: ${reading.diagnostics.reconnectAttempts}")
        reading.facts[WandInfoStep.MODEL]?.let { Text("Código do aparelho: $it") }
        for ((cause, total) in reading.diagnostics.failures) Text("${cause.title}: $total")
        if (reading.inventory.isNotEmpty()) SelectionContainer { Text(reading.inventory.joinToString("\n"), style = MaterialTheme.typography.bodySmall) }
    }
}

package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CasterConnectionDiagnostics
import br.com.mundomagia.domain.CasterKind
import br.com.mundomagia.domain.NearbyDevices
import br.com.mundomagia.domain.NearbyKind
import kotlinx.coroutines.delay

internal val DeviceGold = Color(0xFFFFD27E)
private val DeviceWood = Color(0xFFA9713F)
private val DeviceBlue = Color(0xFF7DB8FF)
private val DeviceDim = Color(0xFF3A4A68)

/** The wand, the box or an unknown device. */
internal fun DrawScope.devicePicture(kind: NearbyKind, center: Offset, span: Float, phase: Float) {
    val p = Pen(this, center, span / 100f)
    when (kind) {
        NearbyKind.WAND -> {
            p.dot(DeviceGold.copy(alpha = .10f + .16f * phase), 27f, -27f, 22f)
            p.line(Color(0xFF6E4526), -34f, 34f, -12f, 12f, 11f); p.line(DeviceWood, -14f, 14f, 24f, -24f, 6f)
            p.ring(DeviceGold, -13f, 13f, 5f, 3f); p.star(DeviceGold, 30f, -30f, 12f + 4f * phase)
        }
        NearbyKind.BOX -> {
            p.shape(DeviceWood, -40f, -6f, 40f, -6f, 34f, 34f, -34f, 34f); p.shape(Color(0xFF6E4526), -40f, -8f, -30f, -30f, 30f, -30f, 40f, -8f)
            p.box(DeviceGold, -5f, -10f, 10f, 14f); p.star(DeviceGold.copy(alpha = .4f + .6f * phase), 0f, 20f, 8f)
        }
        NearbyKind.OTHER -> {
            p.box(DeviceDim, -18f, -32f, 36f, 62f); p.box(Color(0xFF0B1636), -13f, -26f, 26f, 44f); p.dot(DeviceBlue, 0f, -4f, 6f)
        }
    }
}

@Composable
internal fun DevicePicture(kind: NearbyKind, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current && kind != NearbyKind.OTHER, 2_400, androidx.compose.animation.core.RepeatMode.Reverse, still = .7f)
    Canvas(modifier.clearAndSetSemantics { }) { devicePicture(kind, center, size.minDimension, phase.value) }
}

/** A drawing and the same information in words: color is never the only clue. */
@Composable
internal fun BatteryPicture(percent: Int?) = DeviceGauge(percent?.let { "$it%. " }.orEmpty() + NearbyDevices.batteryWords(percent)) {
    val p = Pen(this, center, size.minDimension / 100f)
    val level = percent?.coerceIn(0, 100)
    p.box(Color(0xFFF3E3BC), -44f, -22f, 80f, 44f); p.box(Color(0xFFF3E3BC), 36f, -9f, 8f, 18f); p.box(Color(0xFF0B1636), -39f, -17f, 70f, 34f)
    if (level != null) p.box(if (level <= 15) Color(0xFFFF8A7A) else if (level <= 40) DeviceGold else Color(0xFF7FCB86), -36f, -14f, .64f * level, 28f)
    else p.line(DeviceDim, -14f, 0f, 6f, 0f, 5f)
}

@Composable
internal fun SignalPicture(rssi: Int?) = DeviceGauge(NearbyDevices.signalWords(rssi)) {
    val p = Pen(this, center, size.minDimension / 100f)
    val bars = NearbyDevices.signalBars(rssi)
    for (i in 0..3) p.box(if (i < bars) DeviceBlue else DeviceDim, -38f + i * 20f, 26f - (i + 1) * 15f, 14f, (i + 1) * 15f)
}

@Composable
private fun DeviceGauge(words: String, draw: DrawScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.size(76.dp).clearAndSetSemantics { }) { draw() }
        Text(words, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center)
    }
}

/** Your wand and your box first, with a drawing. The other devices stay folded. */
@Composable
internal fun NearbyDevicesList(devices: List<BleLab.Peripheral>, enabled: Boolean, onChoose: (BleLab.Peripheral) -> Unit) {
    val own = devices.filter { it.kind != NearbyKind.OTHER }.sortedBy { it.kind }
    val others = devices.filter { it.kind == NearbyKind.OTHER }.sortedBy { it.name == null }
    var open by rememberSaveable { mutableStateOf(false) }
    if (own.isNotEmpty()) PictureGrid(own) { device ->
        val title = if (device.kind == NearbyKind.WAND) "Sua varinha" else "Sua caixa"
        PictureCard(title, { onChoose(device) }, enabled, note = device.label, highlighted = true, action = "Conectar") {
            DevicePicture(device.kind, Modifier.size(92.dp))
        }
    }
    if (others.isEmpty()) return
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) {
        Text(if (open) "Esconder outros aparelhos" else "Outros aparelhos: ${others.size}")
    }
    if (open) Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
        others.forEach { device ->
            OutlinedButton(onClick = { onChoose(device) }, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text(device.label) }
        }
    }
}

private val findWandSteps = listOf(
    MagicStep("Deixe a varinha perto do celular.") { phase ->
        devicePicture(NearbyKind.WAND, Offset(size.width * .32f, center.y), size.height * .8f, phase)
        val p = Pen(this, Offset(size.width * .68f, center.y), size.height / 110f)
        p.box(Color(0xFFB89A58), -20f, -38f, 40f, 76f); p.box(Color(0xFF12305A), -16f, -32f, 32f, 60f); p.star(DeviceGold, 0f, -2f, 9f)
    },
    MagicStep("Toque em Procurar minha varinha.") { phase ->
        val p = Pen(this, center, size.height / 110f)
        p.box(Color(0xFFB89A58), -24f, -44f, 48f, 88f); p.box(Color(0xFF12305A), -19f, -38f, 38f, 70f)
        repeat(3) { i -> p.ring(DeviceBlue.copy(alpha = 1f - (phase + i / 3f) % 1f), 0f, -4f, 6f + 34f * ((phase + i / 3f) % 1f), 2f) }
    },
    MagicStep("Quando ela aparecer, toque nela.") { phase ->
        drawCircle(DeviceGold.copy(alpha = .12f + .14f * phase), size.height * .44f, center)
        devicePicture(NearbyKind.WAND, center, size.height * .8f, phase)
    },
)

@Composable
internal fun DevicesPanel(lab: BleLab, vault: ParentPinVault, stopEpoch: Int, speech: LocalSpeechLab, requestBluetooth: () -> Unit) {
    val kind = lab.caster.kind
    val wide = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    if (kind == null) {
        MagicStepGuide("find_wand", findWandSteps)
        Button(enabled = !lab.scanning && !lab.connecting, onClick = { if (lab.hasPermissions()) lab.scan() else requestBluetooth() },
            modifier = wide, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (lab.scanning) "Procurando..." else "Procurar minha varinha") }
        if (lab.state != "Desconectado") MagicGuidance(lab.state)
        val looked = !lab.scanning && lab.devices.isNotEmpty() && lab.devices.none { it.kind != NearbyKind.OTHER }
        if (looked) MagicGuidance("Não achei a sua varinha. Chegue mais perto e procure de novo.",
            details = "A varinha se apresenta com um nome que começa com MCW e a caixa com MCB. Se ela estiver ligada a outro celular, desconecte de lá primeiro. Um aparelho sem nome também pode ser ela: veja em Outros aparelhos.")
        NearbyDevicesList(lab.devices, !lab.connecting, lab::connect)
        if (lab.canReconnect) OutlinedButton(enabled = !lab.connecting, onClick = lab::reconnect, modifier = wide, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Conectar de novo") }
        if (lab.scanning || lab.connecting || lab.canReconnect) TextButton(onClick = lab::requestDisconnect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") }
        return
    }
    DeviceNow(lab, kind)
    CasterPanel(lab.caster, vault, stopEpoch, speech)
    DeviceRecord(lab.diagnostics, lab.inventory, lab.linkRssi, lab.caster.firmware)
    OutlinedButton(onClick = lab::requestDisconnect, modifier = wide, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Desconectar") }
}

/** Who is connected, its battery and its signal, measured again while the page is open. */
@Composable
private fun DeviceNow(lab: BleLab, kind: CasterKind) {
    LaunchedEffect(lab, lab.caster.connectionToken) { while (true) { lab.measureSignal(); delay(5_000) } }
    val near = if (kind == CasterKind.WAND) NearbyKind.WAND else NearbyKind.BOX
    MMBRSectionCard(null) {
        Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            DevicePicture(near, Modifier.size(120.dp))
            Text(if (kind == CasterKind.WAND) "Sua varinha está conectada" else "Sua caixa está conectada", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            lab.linked?.name?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = DeviceGold) }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { BatteryPicture(lab.caster.batteryPercent) }
                Box(Modifier.weight(1f)) { SignalPicture(lab.linkRssi) }
            }
        }
    }
}

/** Leaving the connection page disconnects by safety, so this page shows the last reading and says so. */
@Composable
internal fun DeviceStatePanel(lab: BleLab, onConnect: () -> Unit) {
    val last = lab.lastSeen
    if (last == null) MagicGuidance("Ainda não vi a sua varinha hoje.", details = "A bateria e o sinal aparecem depois que a varinha é conectada e um adulto autoriza com o PIN.")
    else {
        MagicGuidance("Foi assim na última vez.", details = "Ao sair da página de conexão, o aplicativo desconecta por segurança. Estes valores são da última conexão desde que o aplicativo abriu.")
        DevicePicture(if (last.kind == CasterKind.WAND) NearbyKind.WAND else NearbyKind.BOX, Modifier.fillMaxWidth().height(110.dp))
        last.name?.let { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = DeviceGold) }
    }
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f)) { BatteryPicture(last?.battery) }
        Box(Modifier.weight(1f)) { SignalPicture(last?.rssi) }
    }
    Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text("Conectar a varinha") }
    if (last != null) DeviceRecord(last.diagnostics, last.inventory, last.rssi, last.firmware)
}

@Composable
private fun DeviceRecord(diagnostics: CasterConnectionDiagnostics, inventory: List<String>, rssi: Int?, firmware: String) = AdultTools("Registro técnico") {
    Text("Tentativas de reconexão: ${diagnostics.reconnectAttempts}")
    for ((cause, total) in diagnostics.failures) Text("${cause.title}: $total")
    Text("Firmware: $firmware")
    rssi?.let { Text("Sinal medido: $it dBm") }
    if (inventory.isNotEmpty()) SelectionContainer { Text(inventory.joinToString("\n"), style = MaterialTheme.typography.bodySmall) }
}

/** Technical controls stay complete and one touch away, out of the child's path. */
@Composable
internal fun AdultTools(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (open) "$title  −" else "$title  +", color = Color(0xFFE7C77F)) }
    if (open) MMBRSectionCard(null, content = content)
}

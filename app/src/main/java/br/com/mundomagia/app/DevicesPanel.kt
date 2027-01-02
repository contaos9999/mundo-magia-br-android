package br.com.mundomagia.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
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
import br.com.mundomagia.domain.CasterKind
import br.com.mundomagia.domain.NearbyDevices
import br.com.mundomagia.domain.NearbyKind

internal val DeviceGold = Color(0xFFFFD27E)
private val DeviceBlue = Color(0xFF7DB8FF)

/** The wand, the box or an unknown device. */
internal fun DrawScope.devicePicture(kind: NearbyKind, center: Offset, span: Float, phase: Float) {
    if (kind == NearbyKind.WAND) objectGlow(center + Offset(span * .19f, -span * .21f), span * .34f, .25f + .45f * phase)
    if (kind == NearbyKind.BOX) objectGlow(center + Offset(0f, -span * .12f), span * .5f, .12f + .25f * phase)
    objectArt(when (kind) {
        NearbyKind.WAND -> R.drawable.obj_d_wand
        NearbyKind.BOX -> R.drawable.obj_d_box
        NearbyKind.OTHER -> R.drawable.obj_d_other
    }, center, span)
}

/** A phone, as large as [span]. */
internal fun DrawScope.phonePicture(center: Offset, span: Float) = objectArt(R.drawable.obj_phone, center, span)

@Composable
internal fun DevicePicture(kind: NearbyKind, modifier: Modifier) {
    val phase = scenePhase(LocalMagicMotion.current && kind != NearbyKind.OTHER, 2_400, androidx.compose.animation.core.RepeatMode.Reverse, still = .7f)
    Canvas(modifier.clearAndSetSemantics { }) { devicePicture(kind, center, size.minDimension, phase.value) }
}

/** A drawing and the same information in words: color is never the only clue. */
@Composable
internal fun BatteryPicture(percent: Int?) = DeviceGauge(percent?.let { "$it%. " }.orEmpty() + NearbyDevices.batteryWords(percent)) {
    val charge = when { percent == null || percent <= 5 -> 0; percent <= 25 -> 1; percent <= 50 -> 2; percent <= 75 -> 3; else -> 4 }
    objectArt(listOf(R.drawable.obj_battery_0, R.drawable.obj_battery_1, R.drawable.obj_battery_2, R.drawable.obj_battery_3, R.drawable.obj_battery_4)[charge], center, size.minDimension, alpha = if (percent == null) .5f else 1f)
}

@Composable
internal fun SignalPicture(rssi: Int?) = DeviceGauge(NearbyDevices.signalWords(rssi)) {
    val crystals = listOf(R.drawable.obj_signal_0, R.drawable.obj_signal_1, R.drawable.obj_signal_2, R.drawable.obj_signal_3, R.drawable.obj_signal_4)
    objectArt(crystals[NearbyDevices.signalBars(rssi).coerceIn(0, 4)], center, size.minDimension)
}

@Composable
private fun DeviceGauge(words: String, draw: DrawScope.() -> Unit) {
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
        Canvas(Modifier.size(96.dp).clearAndSetSemantics { }) { draw() }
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
    MagicStep("Deixe a varinha perto do celular.", R.drawable.tv_hall) { phase ->
        devicePicture(NearbyKind.WAND, Offset(size.width * .32f, center.y), size.height * .8f, phase)
        phonePicture(Offset(size.width * .68f, center.y), size.height * .9f)
    },
    MagicStep("Toque em Procurar minha varinha.", R.drawable.tv_hall) { phase ->
        val p = Pen(this, center, size.height / 110f)
        phonePicture(center, size.height * .95f)
        repeat(3) { i -> p.ring(DeviceBlue.copy(alpha = 1f - (phase + i / 3f) % 1f), 0f, 0f, 10f + 44f * ((phase + i / 3f) % 1f), 2f) }
    },
    MagicStep("Quando ela aparecer, toque nela.", R.drawable.tv_hall) { phase ->
        objectGlow(center, size.height * .5f, .3f + .35f * phase)
        devicePicture(NearbyKind.WAND, center, size.height * .8f, phase)
    },
)

@Composable
internal fun DevicesPanel(lab: BleLab, stopEpoch: Int, speech: LocalSpeechLab, requestBluetooth: () -> Unit) {
    val kind = lab.caster.kind
    val wide = Modifier.fillMaxWidth().heightIn(min = 56.dp)
    if (kind == null) {
        MagicStepGuide("find_wand", findWandSteps)
        Button(enabled = !lab.scanning && !lab.connecting && !lab.reconnecting, onClick = { if (lab.hasPermissions()) lab.scan() else requestBluetooth() },
            modifier = wide, shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (lab.scanning) "Procurando..." else "Procurar minha varinha") }
        if (lab.state != "Desconectado") MagicGuidance(lab.state)
        val looked = !lab.scanning && lab.devices.isNotEmpty() && lab.devices.none { it.kind != NearbyKind.OTHER }
        if (looked) MagicGuidance("Não achei a sua varinha. Chegue mais perto e procure de novo.",
            details = "A varinha se apresenta com um nome que começa com MCW e a caixa com MCB. Se ela estiver ligada a outro celular, desconecte de lá primeiro. Um aparelho sem nome também pode ser ela: veja em Outros aparelhos.")
        NearbyDevicesList(lab.devices, !lab.connecting && !lab.reconnecting, lab::connect)
        if (lab.canReconnect) OutlinedButton(enabled = !lab.connecting, onClick = lab::reconnect, modifier = wide, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Conectar de novo") }
        if (lab.scanning || lab.connecting || lab.reconnecting || lab.canReconnect) TextButton(onClick = lab::requestDisconnect, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancelar") }
        WandInformationPanel(lab)
        return
    }
    DeviceNow(lab, kind)
    WandInformationPanel(lab)
    CasterPanel(lab.caster, stopEpoch, speech)
    OutlinedButton(onClick = lab::requestDisconnect, modifier = wide, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Desconectar") }
}

/** Who is connected, its battery and its signal, measured again by the connection itself. */
@Composable
private fun DeviceNow(lab: BleLab, kind: CasterKind) {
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

/** The state on its own page: live while the wand is connected, otherwise the last reading, and it says which. */
@Composable
internal fun DeviceStatePanel(lab: BleLab, onConnect: () -> Unit) {
    val kind = lab.caster.kind
    if (kind != null) DeviceNow(lab, kind)
    else {
        val last = lab.lastSeen
        if (last == null) MagicGuidance("Ainda não vi a sua varinha hoje.", details = "A bateria, o sinal e as outras informações aparecem assim que a varinha é conectada.")
        else {
            MagicGuidance("Foi assim na última vez.", details = "A varinha não está conectada agora. Estes valores são da última conexão desde que o aplicativo abriu.")
            DevicePicture(if (last.kind == CasterKind.WAND) NearbyKind.WAND else NearbyKind.BOX, Modifier.fillMaxWidth().height(110.dp))
            last.name?.let { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, color = DeviceGold) }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            Box(Modifier.weight(1f)) { BatteryPicture(last?.battery) }
            Box(Modifier.weight(1f)) { SignalPicture(last?.rssi) }
        }
    }
    Button(onClick = onConnect, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()) { Text(if (kind == null) "Conectar a varinha" else "Usar a varinha") }
    WandInformationPanel(lab)
}

/** Technical controls stay complete and one touch away, out of the child's path. */
@Composable
internal fun AdultTools(title: String, content: @Composable () -> Unit) {
    var open by rememberSaveable(title) { mutableStateOf(false) }
    TextButton(onClick = { open = !open }, modifier = Modifier.heightIn(min = 48.dp)) { Text(if (open) "$title  −" else "$title  +", color = Color(0xFFE7C77F)) }
    if (open) MMBRSectionCard(null, content = content)
}

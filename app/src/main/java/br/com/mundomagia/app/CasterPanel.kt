package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.CasterKind

@Composable
fun CasterPanel(lab:CasterLab,vault:ParentPinVault,stopEpoch:Int,speech:LocalSpeechLab) {
    AccessibleSectionTitle("Laboratório da varinha e caixa",large=true)
    MagicGuidance(lab.status)
    val kind=lab.kind ?: return
    Text(if(kind==CasterKind.WAND)"Varinha identificada por GATT" else "Caixa identificada por GATT")
    MagicGuidance("Use só a sua varinha e a sua caixa.",details="Autorize somente dispositivo próprio.")
    ParentPinPanel(lab,vault)
    val ready=lab.authorized&&!lab.busy&&!lab.capturing
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=ready&&!lab.subscribed,onClick=lab::subscribe, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Habilitar notificações")} }
            1 -> { Button(enabled=ready,onClick=lab::readBattery, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Ler bateria")} }
            else -> Unit
        }
    }
    Text("Bateria: "+(lab.batteryPercent?.let{"$it%"}?:"Não confirmada"))
    val commands=ready&&lab.subscribed&&!lab.capturing
    OutlinedButton(enabled=commands,onClick=lab::firmwareQuery, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Consultar firmware")}
    Text("Firmware: "+lab.firmware)
    Text("MTU: " + (lab.negotiatedMtu?.toString() ?: "Não confirmado"))
    if(kind==CasterKind.WAND) {
        Text("Toque: "+lab.touch);Text("Feitiço: "+lab.spell);Text("IMU: "+lab.imu)
        lab.lastCaptureMetrics?.let { metrics ->
            Text("Captura anterior: ${metrics.packets} pacotes, ${metrics.samples} amostras; " +
                "${metrics.missingSamples} ausências e ${metrics.duplicates} duplicidades.")
            metrics.observedHz?.let { Text("Frequência estimada pelo recebimento: $it Hz") }
            metrics.largestGapMs?.let { Text("Maior intervalo entre pacotes: $it ms") }
            metrics.arrivalJitterMs?.let { Text("Variação média na chegada: $it ms") }
            metrics.rejection?.let { MagicGuidance("Captura descartada por ${it.message}.") }
        }
        if (lab.streamRecoveries > 0) Text("Tentativas de recuperação nesta conexão: ${lab.streamRecoveries}")
        if (lab.authorized && lab.lastStreamHeaders.isNotEmpty()) {
            var showHeaders by remember(lab.connectionToken) { mutableStateOf(false) }
            TextButton(onClick = { showHeaders = !showHeaders }) {
                Text(if (showHeaders) "Ocultar índices IMU" else "Ver índices IMU da última captura")
            }
            if (showHeaders) {
                if (lab.lastStreamHeadersTruncated) Text("Registro limitado aos primeiros 128 pacotes.")
                SelectionContainer {
                    Text(lab.lastStreamHeaders.joinToString("\n", prefix = "Tempo relativo (ms) · Índice · Amostras\n") {
                        "${it.elapsedMs} · ${it.firstIndex} · ${it.sampleCount}"
                    })
                }
            }
        }
        MMBROptionGrid(listOf(0,1,2)) { action ->
            when(action) {
                0 -> { Button(enabled=commands,onClick=lab::startImu, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Iniciar captura IMU")} }
                1 -> { OutlinedButton(enabled=commands,onClick=lab::stopImu, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Parar captura IMU")} }
                2 -> { Button(enabled=commands&&!lab.capturing,onClick=lab::vibrate, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Testar um pulso de vibração")} }
                else -> Unit
            }
        }
        if (lab.ledProbeAccepted && lab.authorized) {
            FilterChip(
                selected = lab.effectCapabilities.led,
                onClick = { lab.setLedObserved(!lab.effectCapabilities.led) },
                label = { Text("LED observado · habilitar retorno de feitiços") }, shape = MMBRControlShape, colors = MMBRChoiceColors()
            )
            if (lab.effectCapabilities.led && lab.motorProbeAccepted) {
                FilterChip(
                    selected = lab.effectCapabilities.vibration,
                    onClick = { lab.setMotorObserved(!lab.effectCapabilities.vibration) },
                    label = { Text("Vibração observada · incluir pulso") }, shape = MMBRControlShape, colors = MMBRChoiceColors()
                )
            }
        }
        val binding=WandBindingPanel(lab,vault,stopEpoch)
        if(binding!=null)key(binding.modelScope){PhysicalLearningPanel(lab,stopEpoch,binding,speech,vault)}
    } else {
        Text("Tampa: "+lab.lid+" · Varinha: "+lab.presence+" · USB: "+lab.usb)
        MMBROptionGrid(listOf(0,1,2,3)) { action ->
            when(action) {
                0 -> { Button(enabled=commands,onClick={lab.boxQuery(0x10)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Consultar tampa e presença")} }
                1 -> { OutlinedButton(enabled=commands,onClick={lab.boxQuery(0x11)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Habilitar aviso de tampa")} }
                2 -> { OutlinedButton(enabled=commands,onClick={lab.boxQuery(0x12)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Habilitar aviso de presença")} }
                3 -> { OutlinedButton(enabled=commands,onClick={lab.boxQuery(0x13)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Habilitar aviso USB")} }
                else -> Unit
            }
        }
    }
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=commands,onClick=lab::ledProbe, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Testar LED breve")} }
            1 -> { OutlinedButton(enabled=commands,onClick=lab::clearLed, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Apagar LEDs")} }
            else -> Unit
        }
    }
    MagicGuidance("Olhe a varinha: ela acendeu ou tremeu? Pare antes de desconectar.",details="O envio BLE não comprova a atuação. Observe a luz, vibração e sensores reais. Pare a captura antes de desconectar.")
}

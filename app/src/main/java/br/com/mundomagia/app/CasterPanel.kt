package br.com.mundomagia.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.CasterKind

@Composable
fun CasterPanel(lab:CasterLab,stopEpoch:Int,speech:LocalSpeechLab) {
    val kind=lab.kind ?: return
    WandSession(lab)
    val ready=lab.authorized&&!lab.occupied&&!lab.capturing
    val commands=ready&&lab.subscribed&&!lab.capturing
    if(lab.authorized){
        if(!commands)MagicGuidance(if(lab.capturing)"Lendo o movimento..." else if(lab.occupied||!lab.subscribed)"Falando com o aparelho..." else "Quase pronto...")
        if(kind==CasterKind.WAND)PictureGrid(listOf("LIGHT","SHAKE")){id->
            if(id=="LIGHT")PictureCard("Acender a luz",{lab.whenFree(lab::ledProbe)},commands){DevicePicture(br.com.mundomagia.domain.NearbyKind.WAND,Modifier.size(84.dp))}
            else PictureCard("Fazer tremer",{lab.whenFree(lab::vibrate)},commands){ShakePicture(Modifier.size(84.dp))}
        }else{
            BoxLook(lab)
            Button(enabled=commands,onClick={lab.whenFree{lab.boxQuery(0x10)}},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Olhar a caixa")}
            OutlinedButton(enabled=commands,onClick={lab.whenFree(lab::ledProbe)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Acender a luz")}
        }
        MagicGuidance("Olhe bem: ela acendeu ou tremeu?",details="O envio por Bluetooth não comprova que a luz ou a vibração aconteceu. Observe o aparelho. Pare a captura antes de desconectar.")
    }
    if(kind==CasterKind.WAND){
        if(lab.ledProbeAccepted&&lab.authorized){
            FilterChip(
                selected = lab.effectCapabilities.led,
                onClick = { lab.setLedObserved(!lab.effectCapabilities.led) },
                label = { Text("Eu vi a luz: usar nos feitiços") }, shape = MMBRControlShape, colors = mmbrChoiceColors()
            )
            if (lab.effectCapabilities.led && lab.motorProbeAccepted) {
                FilterChip(
                    selected = lab.effectCapabilities.vibration,
                    onClick = { lab.setMotorObserved(!lab.effectCapabilities.vibration) },
                    label = { Text("Eu senti tremer: usar nos feitiços") }, shape = MMBRControlShape, colors = mmbrChoiceColors()
                )
            }
        }
        val binding=wandBindingPanel(lab,stopEpoch)
        if(binding!=null){
            var lesson by remember(binding.modelScope){mutableStateOf(false)}
            var taught by remember(binding.modelScope){mutableIntStateOf(0)}
            if(lesson)key(lab.connectionToken){WandLessonPanel(lab,binding,{taught++},{lesson=false})}
            else{
                MMBRSectionCard("Aula da varinha"){
                    MagicGuidance("Faça os movimentos e a varinha aprende com você.",details="São 36 movimentos curtos, com a varinha na mão. Depois disso ela vale no treino, na escola, nas aventuras e nos minijogos. Ensinar de novo troca o aprendizado anterior.")
                    Button(enabled=lab.authorized&&lab.subscribed&&!lab.capturing,onClick={lab.discardSceneIntent();lesson=true},modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text(if(lab.keptLesson?.first==binding.modelScope)"Continuar a aula" else "Ensinar a varinha")}
                }
                key(binding.modelScope,taught){PhysicalLearningPanel(lab,stopEpoch,binding,speech)}
            }
        }
    }
    AdultTools("Ferramentas técnicas"){
    Text(lab.status)
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=ready&&!lab.subscribed,onClick={lab.whenFree(lab::subscribe)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Habilitar notificações")} }
            1 -> { Button(enabled=ready,onClick={lab.whenFree(lab::readBattery)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Ler bateria")} }
            else -> Unit
        }
    }
    OutlinedButton(enabled=commands,onClick={lab.whenFree(lab::firmwareQuery)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Consultar firmware")}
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
        MMBROptionGrid(listOf(0,1)) { action ->
            when(action) {
                0 -> { Button(enabled=commands&&!lab.streaming,onClick={lab.whenFree(lab::startImu)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Iniciar captura IMU")} }
                1 -> { OutlinedButton(enabled=lab.streaming&&!lab.capturing,onClick=lab::stopImu, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Parar captura IMU")} }
                else -> Unit
            }
        }
    } else {
        Text("Tampa: "+lab.lid+" · Varinha: "+lab.presence+" · USB: "+lab.usb)
        MMBROptionGrid(listOf(0,1,2,3)) { action ->
            when(action) {
                0 -> { Button(enabled=commands,onClick={lab.whenFree{lab.boxQuery(0x10)}}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Consultar tampa e presença")} }
                1 -> { OutlinedButton(enabled=commands,onClick={lab.whenFree{lab.boxQuery(0x11)}}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Habilitar aviso de tampa")} }
                2 -> { OutlinedButton(enabled=commands,onClick={lab.whenFree{lab.boxQuery(0x12)}}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Habilitar aviso de presença")} }
                3 -> { OutlinedButton(enabled=commands,onClick={lab.whenFree{lab.boxQuery(0x13)}}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Habilitar aviso USB")} }
                else -> Unit
            }
        }
    }
    OutlinedButton(enabled=commands,onClick={lab.whenFree(lab::clearLed)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Apagar a luz")}
    }
}

@Composable private fun ShakePicture(modifier:Modifier){
    val phase=scenePhase(LocalMagicMotion.current,900,still=.5f)
    androidx.compose.foundation.Canvas(modifier.clearAndSetSemantics{}){
        val move=kotlin.math.sin(phase.value*2*Math.PI.toFloat())*size.minDimension*.05f
        devicePicture(br.com.mundomagia.domain.NearbyKind.WAND,center.copy(x=center.x+move),size.minDimension*.8f,.2f)
        val p=Pen(this,center,size.minDimension/100f)
        listOf(-1f,1f).forEach{s->p.arc(DeviceGold,s*34f,14f,9f,if(s<0)110f else -70f,140f,3f);p.arc(DeviceGold.copy(alpha=.5f),s*40f,14f,15f,if(s<0)110f else -70f,140f,3f)}
    }
}

/** The box as it says it is. Nothing is drawn as certain before the box answers. */
@Composable private fun BoxLook(lab:CasterLab){
    val lid=when(lab.lid){"Aberta"->"A tampa está aberta.";"Fechada"->"A tampa está fechada.";else->"Ainda não sei da tampa."}
    val wand=when(lab.presence){"Presente"->"A varinha está guardada.";"Ausente"->"A varinha está fora da caixa.";else->"Ainda não sei da varinha."}
    val cable=when(lab.usb){"Conectado"->"O cabo está ligado.";"Desconectado"->"O cabo está solto.";else->null}
    MagicGuidance(listOfNotNull(lid,wand,cable).joinToString(" "))
}

package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

/** Virtual-only diagnostics. No physical transport or protected grant is accepted. */
@Composable internal fun VirtualCasterPanel() {
    val link=remember { VirtualCasterTransport() }
    var expanded by remember { mutableStateOf(false) }
    var connected by remember { mutableStateOf(false) }
    val statusNotice=remember{NoticeState("Protocolo simulado desconectado")};var status by statusNotice
    DisposableEffect(Unit) { onDispose { link.disconnect() } }
    OutlinedButton(onClick={
        expanded=!expanded
        if(!expanded){link.disconnect();connected=false;status="Protocolo simulado desconectado"}
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()) { Text("Laboratório de protocolo simulado") }
    if(!expanded)return
    MagicGuidance("Varinha de faz de conta. Nada de verdade acende.",details="SIMULADO: sem Bluetooth e sem comandos externos.")
    fun open(kind:CasterKind,available:Boolean=true) {
        connected=link.connect(kind,available=available)
        if(connected) {
            check(link.submit(LabAction.SUBSCRIBE,0,0))
            check(link.advance(0)==VirtualCompletion.COMPLETED)
        }
        status=if(!connected)"Dispositivo simulado indisponível" else if(kind==CasterKind.BOX)"Caixa virtual conectada" else "Varinha virtual conectada"
    }
    MMBROptionGrid(listOf(0,1,2)) { action ->
        when(action) {
            0 -> { OutlinedButton(onClick={open(CasterKind.WAND)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Conectar varinha virtual")} }
            1 -> { OutlinedButton(onClick={open(CasterKind.BOX)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Conectar caixa virtual")} }
            2 -> { OutlinedButton(onClick={open(CasterKind.BOX,false)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Simular caixa ausente")} }
            else -> Unit
        }
    }
    OutlinedButton(enabled=connected,onClick={
        val sent=link.submit(LabAction.LED_PROBE,0,0)
        status=if(sent&&link.advance(0)==VirtualCompletion.COMPLETED&&link.virtualLed)"LED do protocolo virtual confirmado" else "Operação virtual recusada"
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Testar LED do protocolo virtual")}
    OutlinedButton(enabled=connected,onClick={
        link.disconnect();connected=false;status="Protocolo simulado desconectado"
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Simular perda da conexão")}
    NoticeText(status,revision=statusNotice.revision,persistent=false)
}

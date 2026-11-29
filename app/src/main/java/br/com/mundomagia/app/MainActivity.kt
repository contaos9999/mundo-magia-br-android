package br.com.mundomagia.app

import android.Manifest
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.util.UUID

class MainActivity: ComponentActivity() {
    private lateinit var lab: BleLab
    private val policy=SessionPolicy()
    private val fake=SimulatedWand()
    private var session: String? by mutableStateOf(null)
    private var result by mutableStateOf("Nenhuma tentativa")
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){r->if(lab.hasPermissions())lab.scan() else result="Permissões Bluetooth negadas"}
    override fun onCreate(savedInstanceState: Bundle?){
        super.onCreate(savedInstanceState);lab=BleLab(this)
        setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFE1C17E),surface=Color(0xFF17182C),background=Color(0xFF101322))) {
            Surface(Modifier.fillMaxSize()) { Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Mundo Magia BR",style=MaterialTheme.typography.headlineMedium)
                Text("V0.1 experimental • laboratório",color=MaterialTheme.colorScheme.primary)
                Text("Laboratório experimental. Teste apenas sua própria varinha ou caixa. Não há automação residencial nem homologação física.")
                Button(enabled=!lab.scanning,onClick={if(lab.hasPermissions())lab.scan() else permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))}){Text(if(lab.scanning)"Buscando..." else "Buscar dispositivos Bluetooth")}
                Text(lab.state)
                lab.devices.forEach { d -> OutlinedButton(onClick={lab.connect(d)}){Text(d.label)} }
                OutlinedButton(onClick={lab.disconnect()}){Text("Desconectar")}
                lab.inventory.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
                HorizontalDivider()
                CasterPanel(lab.caster)
                HorizontalDivider()
                Text("Simulador isolado",style=MaterialTheme.typography.titleLarge)
                Button(onClick={val id=UUID.randomUUID().toString();policy.start(id);session=id;result="Sessão simulada iniciada"}){Text("Iniciar sessão simulada")}
                Button(enabled=session!=null,onClick={simulate()}){Text("Simular gesto vertical")}
                Text(result)
                OutlinedButton(onClick={stopAll()}){Text("Parar tudo")}
                Text("Diagnóstico local: sem internet, sem microfone, sem gravação de MAC ou credenciais.",style=MaterialTheme.typography.bodySmall)
            } }
        } }
    }
    private fun simulate(){
        val id=session?:return
        val t=SystemClock.elapsedRealtime();val cal=GestureEngine.calibrate((0..4).map{Point(0.0,0.0,it*100L)})
        val candidate=GestureEngine.recognize(listOf(Point(0.0,0.0,t-200),Point(0.0,0.5,t-100),Point(0.0,1.0,t)),cal,true,t)
        val spell=candidate.spellId?:run{result="Gesto desconhecido";return}
        val intent=EffectIntent(SpellConfirmed(Envelope(sessionId=id,profileId="local",source=Source.SIMULATED,monotonicTimeMs=t),spell,candidate.confidence,Context.LAB),Capability.LED,40,1000)
        result=if(policy.allowSimulation(intent,t)&&fake.render(intent)) "SIMULADO: gesto vertical reconhecido; LED virtual" else "Ação bloqueada"
        fake.stop()
    }
    private fun stopAll(){policy.stop();fake.stop();session=null;lab.disconnect();result="Sessões encerradas; confira se os efeitos físicos cessaram"}
    override fun onStop(){stopAll();super.onStop()}
}

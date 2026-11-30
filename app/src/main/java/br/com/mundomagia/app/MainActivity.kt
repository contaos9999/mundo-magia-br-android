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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import br.com.mundomagia.domain.*
import java.util.UUID
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

class MainActivity: androidx.fragment.app.FragmentActivity() {
    private lateinit var lab: BleLab
    private var stopEpoch by mutableIntStateOf(0)
    private val homeActive=java.util.concurrent.atomic.AtomicBoolean(false)
    private val sceneActive=java.util.concurrent.atomic.AtomicBoolean(false)
    private val spellActive=java.util.concurrent.atomic.AtomicBoolean(false)
    private lateinit var speech:LocalSpeechLab
    private lateinit var pinVault:ParentPinVault
    private var nativeHome:NativeHomeLightAccess?=null
    private val policy=SessionPolicy()
    private val fake=SimulatedWand()
    private lateinit var preferenceStore: LocalPreferencesStore
    private var preferences by mutableStateOf(LocalPreferences())
    private var preferencesReady by mutableStateOf(false)
    private var saving by mutableStateOf(false)
    private var preferenceStatus by mutableStateOf("Carregando configurações...")
    private var exportStatus by mutableStateOf("Nenhum relatório exportado")
    private var pendingReport: String? by mutableStateOf(null)
    private var tone: ToneGenerator?=null
    private val exportDocument=registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val report=pendingReport;pendingReport=null
        if(uri==null || report==null){exportStatus="Exportação cancelada";return@registerForActivityResult}
        lifecycleScope.launch {
            try { withContext(Dispatchers.IO){contentResolver.openOutputStream(uri)?.use{it.write(report.toByteArray(Charsets.UTF_8))}?:error("Destino indisponível")};exportStatus="Relatório sanitizado salvo" }
            catch(e:CancellationException){throw e} catch(_:Exception){exportStatus="Não foi possível salvar o relatório"}
        }
    }
    private var syntheticCalibration:MotionCalibration? by mutableStateOf(null)
    private var session: String? by mutableStateOf(null)
    private var result by mutableStateOf("Nenhuma tentativa")
    private val permissions=registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){r->if(lab.hasPermissions())lab.scan() else result="Permissões Bluetooth negadas"}
    override fun onCreate(savedInstanceState: Bundle?){
        super.onCreate(savedInstanceState);lab=BleLab(this);speech=LocalSpeechLab(this);pinVault=ParentPinVault(this);preferenceStore=LocalPreferencesStore(this)
        nativeHome=try{createNativeHomeLightAccess(this)}catch(_:Exception){null}
        lifecycleScope.launch { try { preferences=preferenceStore.read();speech.applyPreferences(preferences);preferencesReady=true;preferenceStatus="Preferências carregadas" } catch(e:CancellationException){throw e} catch(_:Exception){preferenceStatus="Preferências incompatíveis ou indisponíveis; dados preservados"} }
        setContent { MaterialTheme(colorScheme=darkColorScheme(primary=Color(0xFFE1C17E),surface=Color(0xFF17182C),background=Color(0xFF101322))) {
            Surface(Modifier.fillMaxSize()) { Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                Text("Mundo Magia BR",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.headlineMedium)
                Text("Prévia cumulativa V0.1–V5.0 • experimental • laboratório",color=MaterialTheme.colorScheme.primary)
                AccessibleEmergencyStop(::emergencyStop)
                Text("Laboratório experimental. Teste apenas sua própria varinha ou caixa. Integração residencial experimental com autorização explícita, inclusive sessão única de voz; sem homologação física.")
                Button(enabled=!lab.scanning,onClick={if(lab.hasPermissions())lab.scan() else permissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))}){Text(if(lab.scanning)"Buscando..." else "Buscar dispositivos Bluetooth")}
                Text(lab.state)
                lab.devices.forEach { d -> OutlinedButton(onClick={lab.connect(d)}){Text(d.label)} }
                if(lab.canReconnect)OutlinedButton(enabled=!lab.connecting,onClick={lab.reconnect()}){Text("Reconectar ao último dispositivo")}
                OutlinedButton(onClick={lab.disconnect()}){Text("Desconectar")}
                lab.inventory.forEach{Text(it,style=MaterialTheme.typography.bodySmall)}
                HorizontalDivider()
                CasterPanel(lab.caster,pinVault,speech,stopEpoch)
                HorizontalDivider()
                PreferencesPanel(preferences,preferencesReady&&!saving,::savePreferences,preferenceStatus)
                HorizontalDivider()
                AccessibleSectionTitle("Diagnóstico técnico",large=true)
                Text("Exportação voluntária: versão do Android, estado BLE, bateria, firmware e códigos de falha. Sem nomes, MAC, áudio ou credenciais.")
                Button(enabled=pendingReport==null,onClick={exportReport(DiagnosticMode.PHYSICAL_LAB)}){Text("Exportar diagnóstico BLE")}
                OutlinedButton(enabled=pendingReport==null,onClick={exportReport(DiagnosticMode.SIMULATOR)}){Text("Exportar diagnóstico simulado")}
                Text(exportStatus)
                HorizontalDivider()
                AccessibleSectionTitle("Simulador isolado",large=true)
                Button(onClick={val id=UUID.randomUUID().toString();policy.start(id);session=id;syntheticCalibration=null;result="Sessão simulada iniciada"}){Text("Iniciar sessão simulada")}
                Button(enabled=session!=null,onClick={syntheticCalibration=MotionCalibrator.calibrate("local",Source.SIMULATED,TrajectoryRecognizer.stillFixture(SystemClock.elapsedRealtime()));result=if(syntheticCalibration!=null)"Calibração sintética válida" else "Calibração rejeitada"}){Text("Calibrar simulador")}
                for(gesture in LabGesture.entries)OutlinedButton(enabled=session!=null&&syntheticCalibration!=null,onClick={simulate(gesture)}){Text("Simular "+when(gesture){LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"})}
                OutlinedButton(enabled=session!=null&&syntheticCalibration!=null,onClick={simulate(LabGesture.UP,false)}){Text("Testar toque incompleto")}
                Text(result,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
                AccessibleEmergencyStop(::emergencyStop)
                HorizontalDivider()
                LocalSpeechPanel(speech,::stopAll)
                HorizontalDivider()
                IndependentV1Panel(::stopAll,speech,stopEpoch,this@MainActivity,pinVault)
                HorizontalDivider()
                PrivateRoomPanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                VirtualHomePanel(::stopAll)
                HorizontalDivider()
                HomeIntegrationPanel(pinVault,stopEpoch,homeActive,::stopAll)
                HorizontalDivider()
                ResidentialScenePanel(pinVault,speech,sceneActive,stopEpoch,::stopAll)
                HorizontalDivider()
                NativeTvProbePanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                LgWakePanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                AtvNativePanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                ResidentialDiagnosticPanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                MatterCommissionPanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                IndependentMatterPanel(pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                NativeHomeLightPanel(nativeHome,pinVault,stopEpoch,::stopAll)
                HorizontalDivider()
                LightingSchedulePanel(pinVault)
                HorizontalDivider()
                SpellLightPanel(pinVault,speech,spellActive,stopEpoch,::stopAll)
                HorizontalDivider()
                LocalVisualPanel(::stopAll)
                HorizontalDivider()
                if(preferencesReady&&!preferences.reducedMotion){
                    CameraEffectsPanel(this@MainActivity,stopEpoch,::stopAll)
                    OutlinedButton(onClick={stopAll();startActivity(android.content.Intent(this@MainActivity,SpatialArActivity::class.java))}){Text("Abrir realidade aumentada espacial (ARCore)")}
                }else Text("Modo estático: câmera e AR desativadas. Efeitos 2D e texto disponíveis.")
                Text("Diagnóstico local: sem gravação de áudio, imagens, MAC ou credenciais.",style=MaterialTheme.typography.bodySmall)
            } }
        } }
    }
    private fun simulate(gesture:LabGesture,contacts:Boolean=true){
        speech.stop()
        val id=session?:return
        val t=SystemClock.elapsedRealtime();val trace=TrajectoryRecognizer.fixture(gesture,"local",t,contacts)
        val candidate=TrajectoryRecognizer.recognize(trace,syntheticCalibration,t,preferences.sensitivity.minConfidence)
        val spell=candidate.spellId?.takeIf{candidate.confidence>=preferences.sensitivity.minConfidence}?:run{result="Gesto desconhecido ou abaixo da sensibilidade";return}
        val intent=EffectIntent(SpellConfirmed(Envelope(sessionId=id,profileId="local",source=Source.SIMULATED,monotonicTimeMs=t),spell,candidate.confidence,Context.LAB),Capability.LED,40,1000)
        result=if(policy.allowSimulation(intent,t)&&fake.render(intent)) "SIMULADO: "+spell+" reconhecido; LED virtual" else "Ação bloqueada"
        if(fake.lastEffect!=null && preferences.sound && preferencesReady){try{tone?.release();tone=null;tone=ToneGenerator(AudioManager.STREAM_MUSIC,20);tone?.startTone(ToneGenerator.TONE_PROP_ACK,100)}catch(_:RuntimeException){tone?.release();tone=null}}
        fake.stop()
    }
    private fun savePreferences(next:LocalPreferences){
        if(!preferencesReady || saving)return
        saving=true
        if((next.reducedMotion&&!preferences.reducedMotion)||(!next.sound&&preferences.sound))stopAll()
        lifecycleScope.launch { try{preferenceStore.save(next);preferences=next;speech.applyPreferences(next);preferenceStatus="Preferências salvas"}catch(e:CancellationException){throw e}catch(_:Exception){preferenceStatus="Falha ao salvar; configuração anterior mantida"}finally{saving=false} }
    }
    private fun exportReport(mode:DiagnosticMode){
        if(pendingReport!=null)return
        val c=lab.caster
        val report=DiagnosticReport.create(mode,Build.VERSION.SDK_INT,c.kind,c.subscribed,c.batteryPercent,c.firmware,lab.lastScanError,lab.lastGattStatus)
        pendingReport=DiagnosticEnvelope.encode(report);exportDocument.launch("mundo-magia-diagnostico.json")
    }
    private fun emergencyStop(){stopAll();runCatching{LightingScheduleVault(this).revoke()}.onFailure{result="Sessões locais encerradas; revogação da programação não confirmada."}}
    private fun stopAll(){homeActive.set(false);sceneActive.set(false);spellActive.set(false);stopEpoch++;speech.stop();tone?.release();tone=null;policy.stop();fake.stop();session=null;syntheticCalibration=null;lab.disconnect();result="Sessões encerradas; confira se os efeitos físicos cessaram"}
    override fun onStop(){stopAll();super.onStop()}
    override fun onDestroy(){speech.close();super.onDestroy()}
}

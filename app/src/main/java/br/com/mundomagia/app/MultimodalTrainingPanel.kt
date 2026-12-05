package br.com.mundomagia.app
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay
import java.util.UUID

@Composable fun MultimodalTrainingPanel(profile:ProfileRow,speech:LocalSpeechLab,stopEpoch:Int,onStopAll:()->Unit,minConfidence:Double=.85,authority:ProtectedSessionAuthority){
    val context=LocalContext.current
    var target by remember(profile.id){mutableStateOf(LabGesture.UP)}
    var fusion by remember(profile.id){mutableStateOf<MixedTrainingFusion?>(null)}
    var id by remember(profile.id){mutableStateOf("")}
    var activeEpoch by remember(profile.id){mutableStateOf<Int?>(null)}
    var security by remember(profile.id){mutableStateOf<SecurityContext?>(null)}
    var status by remember(profile.id){mutableStateOf("Treino desarmado.")}
    val currentEpoch by rememberUpdatedState(stopEpoch)
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){status=if(it)"Permissão concedida; inicie novamente." else "Microfone recusado."}
    fun close(){fusion?.close();fusion=null;activeEpoch=null;security=null}
    fun offer(c:RecognitionCandidate){
        if(activeEpoch!=currentEpoch||c.confidence<minConfidence||security?.profileId!=profile.id||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY)return
        val result=fusion?.offer(c,SystemClock.elapsedRealtime(),speech.speaking)
        if(result!=null){close();speech.stop();status="Treino confirmado: "+(SpellBook.byId(result)?.name?:result)+". Nenhuma ação física."}
        else status="Candidato recebido; aguardando combinação válida."
    }
    LaunchedEffect(stopEpoch){if(activeEpoch!=null&&activeEpoch!=stopEpoch){close();status="Sessão encerrada."}}
    LaunchedEffect(activeEpoch){if(activeEpoch!=null){delay(15000);close();speech.stop();status="Tempo encerrado; nenhum efeito."}}
    DisposableEffect(profile.id){onDispose{fusion?.close();speech.stop()}}
    Text("Treino integrado de voz e movimento na tela",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleMedium)
    Text("Diga o nome enquanto desenha a guia, dentro de três segundos entre candidatos. Gestos editoriais de treino, não movimentos oficiais ou físicos. Não há automação.")
    for(g in LabGesture.entries)FilterChip(selected=target==g,enabled=activeEpoch==null,onClick={target=g},label={Text(g.ptName()+" — "+SpellBook.byId(TrainingGestureMap.entries.getValue(g))!!.name)})
    Button(enabled=activeEpoch==null,onClick={
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.RECORD_AUDIO);return@Button}
        onStopAll();val sid=UUID.randomUUID().toString();id=sid;val now=SystemClock.elapsedRealtime()
        security=authority.securityContext()
        if(security?.profileId!=profile.id||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY){close();status="Contexto de treino recusado.";return@Button}
        fusion=MixedTrainingFusion(profile.id,sid,now);activeEpoch=authority.generation()
        speech.listenWithThresholdAuthorized(minConfidence,security){spell,score->if(id==sid)offer(RecognitionCandidate(Modality.VOICE,spell.id,profile.id,sid,Source.REAL,score.toDouble(),SystemClock.elapsedRealtime()))}
        status="Fale e trace a guia. Nenhum comando físico."
    }){Text("Iniciar treino combinado")}
    TouchTrainingPad(target,activeEpoch==stopEpoch,onStart={},onComplete={points->
        val now=SystemClock.elapsedRealtime()
        val cal=MotionCalibrator.calibrate(profile.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
        val candidate=TrajectoryRecognizer.recognize(GestureTrace(profile.id,Source.SIMULATED,points,true),cal,now,minConfidence)
        val gesture=LabGesture.entries.firstOrNull{it.id==candidate.spellId}
        if(gesture==null||speech.speaking)status=LocalTutor.assessAuthorized(target,candidate,minConfidence,speech.speaking,profile.id,authority,security).text+" Nenhum efeito."
        else offer(RecognitionCandidate(Modality.MOTION,TrainingGestureMap.entries.getValue(gesture),profile.id,id,Source.SIMULATED,candidate.confidence,now))
    })
    OutlinedButton(onClick={close();onStopAll();status="Treino cancelado."}){Text("Cancelar treino combinado")}
    Text(status,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
}

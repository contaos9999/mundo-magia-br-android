package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.Locale

@Composable internal fun PhysicalLearningPanel(lab:CasterLab,speech:LocalSpeechLab,stopEpoch:Int,binding:WandBinding){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    val selected=profiles.singleOrNull{it.id==binding.profileId}
    var label by remember{mutableStateOf<LabGesture?>(LabGesture.UP)}
    var reserve by remember{mutableStateOf(false)}
    var training by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var validation by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var model by remember(selected?.id){mutableStateOf<PhysicalTemplateModel?>(null)}
    var calibration by remember(lab.connectionToken) { mutableStateOf<PhysicalImuCalibration?>(null) }
    var priorCalibration by remember { mutableStateOf<PhysicalImuCalibration?>(null) }
    var batchCalibration by remember(lab.connectionToken) { mutableStateOf<PhysicalImuCalibration?>(null) }
    var calibrating by remember(lab.connectionToken) { mutableStateOf(false) }
    var diagnostic by remember(selected?.id,lab.connectionToken){mutableStateOf<PhysicalDiagnosticFusion?>(null)}
    var diagnosticCapture by remember(selected?.id,lab.connectionToken){mutableStateOf(false)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
    val currentEpoch by rememberUpdatedState(stopEpoch)
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Modelo físico experimental, somente diagnóstico.")}
    val vault=remember(binding.modelScope){PhysicalModelVault(context,binding.modelScope)}
    LaunchedEffect(Unit){try{profiles=LocalDatabase.get(context).dao().profiles()}catch(e:CancellationException){throw e}catch(_:Exception){}}
    LaunchedEffect(vault) {
        try {
            val stored = withContext(Dispatchers.IO) { vault.read() to vault.readCalibration() }
            model = stored.first
            priorCalibration = stored.second
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            message = "Armazenamento de aprendizado protegido indisponível."
        }
    }
    DisposableEffect(lab.connectionToken){onDispose{diagnostic?.close();if(diagnosticCapture||diagnostic!=null)speech.stop();if(lab.capturing)lab.discardExample()}}
    LaunchedEffect(stopEpoch, lab.authorized, selected?.id) {
        calibration = null
        calibrating = false
        batchCalibration = null
        training = emptyList()
        validation = emptyList()
        if (!lab.authorized || diagnostic != null) {
            diagnostic?.close()
            diagnostic = null
            diagnosticCapture = false
        }
    }
    LaunchedEffect(lab.capturing) { if (!lab.capturing) calibrating = false }
    LaunchedEffect(diagnostic){val pending=diagnostic;if(pending!=null){delay(3000);if(diagnostic===pending){pending.close();diagnostic=null;speech.stop();message="Tempo da combinação diagnóstica encerrado."}}}
    Text("Aprendizado com IMU física — diagnóstico",style=MaterialTheme.typography.titleMedium)
    Text("Selecione perfil, capture exemplos de seis movimentos com quatro contatos, em treino e validação distintos. Nenhum modelo habilita feitiços ou efeitos físicos.")
    selected?.let{Text("Perfil vinculado: "+it.nickname)}
    if(selected==null){Text("Crie um perfil no aplicativo e retorne ao laboratório.");return}
    FilterChip(selected=reserve,enabled=!lab.capturing&&!busy,onClick={reserve=!reserve},label={Text(if(reserve)"Validação reservada" else "Treino")})
    for(g in LabGesture.entries)FilterChip(selected=label==g,enabled=!lab.capturing&&!busy,onClick={label=g},label={Text(g.ptName())})
    FilterChip(selected=label==null,enabled=!lab.capturing&&!busy,onClick={label=null},label={Text("Movimento negativo")})
    val canCapture = lab.authorized && lab.subscribed && !lab.busy && !busy && diagnostic == null
    Text("Mantenha a varinha imóvel na posição inicial e segure os quatro contatos durante a calibração.")
    val storedInterval = priorCalibration?.intervalMs
    if (storedInterval != null) {
        Text("Intervalo estimado da última calibração: " + String.format(Locale.forLanguageTag("pt-BR"), "%.1f ms", storedInterval))
    }
    Button(enabled = canCapture && !lab.capturing, onClick = {
        if (lab.beginExample()) {
            calibration = null
            calibrating = true
            message = "Mantenha a posição até reunir pelo menos 32 amostras."
        } else message = "Calibração recusada."
    }) { Text("Iniciar calibração imóvel") }
    OutlinedButton(enabled = canCapture && lab.capturing && calibrating && lab.capturedCount >= 32, onClick = {
        val current = lab.finishCalibration()
        calibrating = false
        if (current == null) {
            message = "Calibração rejeitada. Confira a posição, os contatos e a estabilidade da captura."
            return@OutlinedButton
        }
        val connection = lab.connectionToken
        val epoch = currentEpoch
        busy = true
        scope.launch {
            try {
                val saved = withContext(Dispatchers.IO) { vault.saveCalibration(current) }
                if (connection == lab.connectionToken && epoch == currentEpoch && lab.authorized) {
                    if (saved) {
                        val previous = batchCalibration
                        val replaced = previous != null && !previous.accepts(current)
                        if (replaced) {
                            training = emptyList()
                            validation = emptyList()
                        }
                        if (previous == null || replaced) batchCalibration = current
                        priorCalibration = current
                        calibration = current
                        message = if (replaced) "Posição alterada. Inicie um novo conjunto de exemplos."
                        else "Referência física registrada. Inicie os gestos na mesma posição."
                    } else message = "Não foi possível salvar a calibração."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Calibração não salva."
            } finally {
                busy = false
            }
        }
    }) { Text("Registrar posição de repouso") }
    val ready = canCapture && calibration != null && !calibrating
    Button(enabled=ready&&!lab.capturing&&(if(reserve)validation.size else training.size)<120,onClick={diagnosticCapture=false;message=if(lab.beginExample())"Capture em até 10 segundos; mantenha os quatro contatos." else "Captura recusada."}){Text("Capturar exemplo físico")}
    Text("Amostras IMU: "+lab.capturedCount)
    Button(enabled=ready&&lab.capturing&&!diagnosticCapture,onClick={
        val reference = calibration ?: return@Button
        val f = lab.finishExample(reference)
        if (f == null) {
            calibration = null
            message = "Exemplo rejeitado. Refaça a calibração antes de reconhecer novos movimentos."
        }
        else {val e=PhysicalExample(label,f);if(reserve)validation=validation+e else training=training+e;message="Exemplo registrado em memória. Classificação atual: "+(model?.let{PhysicalTemplateLearning.classify(it,f)?.ptName()}?:"desconhecida")}
    }){Text("Concluir exemplo")}
    OutlinedButton(enabled=lab.capturing,onClick={lab.discardExample();calibrating=false;diagnosticCapture=false;message="Captura descartada."}){Text("Descartar exemplo")}
    Text("Treino "+training.size+" · Validação "+validation.size+" · Modelo "+(model?.version?:0))
    Button(enabled=ready&&!lab.capturing&&training.size>=18&&validation.size>=18,onClick={
        busy=true;val tr=training;val va=validation;val old=model;training=emptyList();validation=emptyList()
        scope.launch{try{
            val next=withContext(Dispatchers.IO){PhysicalTemplateLearning.propose(old,tr,va)?.takeIf{vault.save(it)}}
            if(next!=null){model=next;message="Modelo diagnóstico salvo; validação reservada aprovada localmente. Sem homologação física."}else message="Modelo recusado: evidência insuficiente ou degradação."
        }catch(e:CancellationException){throw e}catch(_:Exception){message="Falha de armazenamento seguro."}finally{busy=false}}
    }){Text("Treinar, validar e salvar modelo")}
    OutlinedButton(enabled=!busy&&!lab.capturing&&diagnostic==null,onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){check(vault.rollback())};model=withContext(Dispatchers.IO){vault.read()};message="Modelo revertido."}catch(e:CancellationException){throw e}catch(_:Exception){message="Reversão indisponível."}finally{busy=false}}}){Text("Reverter modelo físico")}
    HorizontalDivider()
    Text("Combinação física e voz — diagnóstico",modifier=Modifier.semantics{heading()},style=MaterialTheme.typography.titleMedium)
    Text("Usa modelo do perfil, captura IMU real e voz local em até três segundos após a captura. Não é autorização para feitiço, LED, TV ou automação.")
    Button(enabled=ready&&!lab.capturing&&model!=null&&!speech.listening&&!speech.speaking,onClick={
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.RECORD_AUDIO);return@Button}
        diagnosticCapture=lab.beginExample()
        message=if(diagnosticCapture)"Execute movimento com quatro contatos; finalize e fale." else "Captura recusada."
    }){Text("Capturar movimento para combinar")}
    Button(enabled=ready&&lab.capturing&&diagnosticCapture,onClick={
        diagnosticCapture=false
        val reference = calibration ?: return@Button
        val feature = lab.finishExample(reference)
        if (feature == null) {
            calibration = null
            message = "Movimento rejeitado. Refaça a calibração."
            return@Button
        }
        val m=model;val profile=selected
        val gesture=if(m!=null)PhysicalTemplateLearning.classify(m,feature) else null
        if(gesture==null||m==null||profile==null||speech.listening||speech.speaking){message="Movimento desconhecido ou voz ocupada.";return@Button}
        val connection=lab.connectionToken;val startEpoch=currentEpoch
        val gate=PhysicalDiagnosticFusion(profile.id,connection,m.version,gesture,SystemClock.elapsedRealtime())
        diagnostic=gate
        speech.listen{spell,score->
            if(diagnostic!==gate)return@listen
            val now=SystemClock.elapsedRealtime()
            val candidate=RecognitionCandidate(Modality.VOICE,spell.id,profile.id,gate.sessionId,Source.REAL,score.toDouble(),now)
            val matched=gate.confirm(candidate,selected?.id.orEmpty(),lab.connectionToken,model?.version?:0,now,lab.authorized&&lab.subscribed&&startEpoch==currentEpoch,speech.speaking)
            diagnostic=null
            message=if(matched!=null)"Combinação diagnóstica reconhecida: "+(SpellBook.byId(matched)?.name?:matched)+". Nenhum efeito." else "Combinação rejeitada. Nenhum efeito."
        }
        message="Fale o nome do feitiço editorial agora."
    }){Text("Finalizar captura e ouvir voz")}
    OutlinedButton(enabled=diagnosticCapture||diagnostic!=null,onClick={if(diagnosticCapture&&lab.capturing)lab.discardExample();diagnosticCapture=false;diagnostic?.close();diagnostic=null;speech.stop();message="Combinação cancelada."}){Text("Cancelar combinação")}
    Text(message,modifier=Modifier.semantics{liveRegion=LiveRegionMode.Polite})
}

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

@Composable fun PhysicalLearningPanel(lab:CasterLab,speech:LocalSpeechLab,stopEpoch:Int){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var selected by remember(lab.connectionToken){mutableStateOf<ProfileRow?>(null)}
    var label by remember{mutableStateOf<LabGesture?>(LabGesture.UP)}
    var reserve by remember{mutableStateOf(false)}
    var training by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var validation by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var model by remember(selected?.id){mutableStateOf<PhysicalTemplateModel?>(null)}
    var diagnostic by remember(selected?.id,lab.connectionToken){mutableStateOf<PhysicalDiagnosticFusion?>(null)}
    var diagnosticCapture by remember(selected?.id,lab.connectionToken){mutableStateOf(false)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){}
    val currentEpoch by rememberUpdatedState(stopEpoch)
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Modelo físico experimental, somente diagnóstico.")}
    val vault=remember(selected?.id){selected?.let{PhysicalModelVault(context,it.id)}}
    LaunchedEffect(Unit){try{profiles=LocalDatabase.get(context).dao().profiles()}catch(e:CancellationException){throw e}catch(_:Exception){}}
    LaunchedEffect(vault){try{model=withContext(Dispatchers.IO){vault?.read()}}catch(e:CancellationException){throw e}catch(_:Exception){message="Modelo protegido indisponível."}}
    DisposableEffect(lab.connectionToken){onDispose{diagnostic?.close();if(diagnosticCapture||diagnostic!=null)speech.stop();if(lab.capturing)lab.discardExample()}}
    LaunchedEffect(stopEpoch,lab.authorized,selected?.id){if(!lab.authorized||diagnostic!=null){diagnostic?.close();diagnostic=null;diagnosticCapture=false}}
    LaunchedEffect(diagnostic){val pending=diagnostic;if(pending!=null){delay(3000);if(diagnostic===pending){pending.close();diagnostic=null;speech.stop();message="Tempo da combinação diagnóstica encerrado."}}}
    Text("Aprendizado com IMU física — diagnóstico",style=MaterialTheme.typography.titleMedium)
    Text("Selecione perfil, capture exemplos de seis movimentos com quatro contatos, em treino e validação distintos. Nenhum modelo habilita feitiços ou efeitos físicos.")
    for(p in profiles)FilterChip(selected=selected?.id==p.id,enabled=!lab.capturing&&!busy&&diagnostic==null,onClick={selected=p},label={Text(p.nickname)})
    if(selected==null){Text("Crie um perfil no aplicativo e retorne ao laboratório.");return}
    FilterChip(selected=reserve,enabled=!lab.capturing&&!busy,onClick={reserve=!reserve},label={Text(if(reserve)"Validação reservada" else "Treino")})
    for(g in LabGesture.entries)FilterChip(selected=label==g,enabled=!lab.capturing&&!busy,onClick={label=g},label={Text(g.ptName())})
    FilterChip(selected=label==null,enabled=!lab.capturing&&!busy,onClick={label=null},label={Text("Movimento negativo")})
    val ready=lab.authorized&&lab.subscribed&&!lab.busy&&!busy&&diagnostic==null
    Button(enabled=ready&&!lab.capturing&&(if(reserve)validation.size else training.size)<120,onClick={diagnosticCapture=false;message=if(lab.beginExample())"Capture em até 10 segundos; mantenha os quatro contatos." else "Captura recusada."}){Text("Capturar exemplo físico")}
    Text("Amostras IMU: "+lab.capturedCount)
    Button(enabled=ready&&lab.capturing&&!diagnosticCapture,onClick={
        val f=lab.finishExample()
        if(f==null)message="Exemplo rejeitado: toque, lacuna, duração ou amplitude."
        else {val e=PhysicalExample(label,f);if(reserve)validation=validation+e else training=training+e;message="Exemplo registrado em memória. Classificação atual: "+(model?.let{PhysicalTemplateLearning.classify(it,f)?.ptName()}?:"desconhecida")}
    }){Text("Concluir exemplo")}
    OutlinedButton(enabled=lab.capturing,onClick={lab.discardExample();diagnosticCapture=false;message="Exemplo descartado."}){Text("Descartar exemplo")}
    Text("Treino "+training.size+" · Validação "+validation.size+" · Modelo "+(model?.version?:0))
    Button(enabled=ready&&!lab.capturing&&training.size>=18&&validation.size>=18,onClick={
        busy=true;val tr=training;val va=validation;val old=model;training=emptyList();validation=emptyList()
        scope.launch{try{
            val next=withContext(Dispatchers.IO){PhysicalTemplateLearning.propose(old,tr,va)?.takeIf{vault?.save(it)==true}}
            if(next!=null){model=next;message="Modelo diagnóstico salvo; validação reservada aprovada localmente. Sem homologação física."}else message="Modelo recusado: evidência insuficiente ou degradação."
        }catch(e:CancellationException){throw e}catch(_:Exception){message="Falha de armazenamento seguro."}finally{busy=false}}
    }){Text("Treinar, validar e salvar modelo")}
    OutlinedButton(enabled=!busy&&!lab.capturing&&diagnostic==null,onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){check(vault?.rollback()==true)};model=withContext(Dispatchers.IO){vault?.read()};message="Modelo revertido."}catch(e:CancellationException){throw e}catch(_:Exception){message="Reversão indisponível."}finally{busy=false}}}){Text("Reverter modelo físico")}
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
        val feature=lab.finishExample();val m=model;val profile=selected
        val gesture=if(feature!=null&&m!=null)PhysicalTemplateLearning.classify(m,feature) else null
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

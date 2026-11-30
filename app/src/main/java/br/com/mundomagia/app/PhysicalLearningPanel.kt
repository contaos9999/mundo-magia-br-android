package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

@Composable fun PhysicalLearningPanel(lab:CasterLab){
    val context=LocalContext.current;val scope=rememberCoroutineScope()
    var profiles by remember{mutableStateOf<List<ProfileRow>>(emptyList())}
    var selected by remember(lab.connectionToken){mutableStateOf<ProfileRow?>(null)}
    var label by remember{mutableStateOf<LabGesture?>(LabGesture.UP)}
    var reserve by remember{mutableStateOf(false)}
    var training by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var validation by remember(selected?.id,lab.connectionToken){mutableStateOf<List<PhysicalExample>>(emptyList())}
    var model by remember(selected?.id){mutableStateOf<PhysicalTemplateModel?>(null)}
    var busy by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Modelo físico experimental, somente diagnóstico.")}
    val vault=remember(selected?.id){selected?.let{PhysicalModelVault(context,it.id)}}
    LaunchedEffect(Unit){try{profiles=LocalDatabase.get(context).dao().profiles()}catch(e:CancellationException){throw e}catch(_:Exception){}}
    LaunchedEffect(vault){try{model=withContext(Dispatchers.IO){vault?.read()}}catch(e:CancellationException){throw e}catch(_:Exception){message="Modelo protegido indisponível."}}
    DisposableEffect(lab.connectionToken){onDispose{if(lab.capturing)lab.discardExample()}}
    Text("Aprendizado com IMU física — diagnóstico",style=MaterialTheme.typography.titleMedium)
    Text("Selecione perfil, capture exemplos de seis movimentos com quatro contatos, em treino e validação distintos. Nenhum modelo habilita feitiços ou efeitos físicos.")
    for(p in profiles)FilterChip(selected=selected?.id==p.id,enabled=!lab.capturing&&!busy,onClick={selected=p},label={Text(p.nickname)})
    if(selected==null){Text("Crie um perfil no aplicativo e retorne ao laboratório.");return}
    FilterChip(selected=reserve,enabled=!lab.capturing&&!busy,onClick={reserve=!reserve},label={Text(if(reserve)"Validação reservada" else "Treino")})
    for(g in LabGesture.entries)FilterChip(selected=label==g,enabled=!lab.capturing&&!busy,onClick={label=g},label={Text(g.ptName())})
    FilterChip(selected=label==null,enabled=!lab.capturing&&!busy,onClick={label=null},label={Text("Movimento negativo")})
    val ready=lab.authorized&&lab.subscribed&&!lab.busy&&!busy
    Button(enabled=ready&&!lab.capturing&&(if(reserve)validation.size else training.size)<120,onClick={message=if(lab.beginExample())"Capture em até 10 segundos; mantenha os quatro contatos." else "Captura recusada."}){Text("Capturar exemplo físico")}
    Text("Amostras IMU: "+lab.capturedCount)
    Button(enabled=ready&&lab.capturing,onClick={
        val f=lab.finishExample()
        if(f==null)message="Exemplo rejeitado: toque, lacuna, duração ou amplitude."
        else {val e=PhysicalExample(label,f);if(reserve)validation=validation+e else training=training+e;message="Exemplo registrado em memória. Classificação atual: "+(model?.let{PhysicalTemplateLearning.classify(it,f)?.ptName()}?:"desconhecida")}
    }){Text("Concluir exemplo")}
    OutlinedButton(enabled=lab.capturing,onClick={lab.discardExample();message="Exemplo descartado."}){Text("Descartar exemplo")}
    Text("Treino "+training.size+" · Validação "+validation.size+" · Modelo "+(model?.version?:0))
    Button(enabled=ready&&!lab.capturing&&training.size>=18&&validation.size>=18,onClick={
        busy=true;val tr=training;val va=validation;val old=model;training=emptyList();validation=emptyList()
        scope.launch{try{
            val next=withContext(Dispatchers.IO){PhysicalTemplateLearning.propose(old,tr,va)?.takeIf{vault?.save(it)==true}}
            if(next!=null){model=next;message="Modelo diagnóstico salvo; validação reservada aprovada localmente. Sem homologação física."}else message="Modelo recusado: evidência insuficiente ou degradação."
        }catch(e:CancellationException){throw e}catch(_:Exception){message="Falha de armazenamento seguro."}finally{busy=false}}
    }){Text("Treinar, validar e salvar modelo")}
    OutlinedButton(enabled=!busy&&!lab.capturing,onClick={busy=true;scope.launch{try{withContext(Dispatchers.IO){check(vault?.rollback()==true)};model=withContext(Dispatchers.IO){vault?.read()};message="Modelo revertido."}catch(e:CancellationException){throw e}catch(_:Exception){message="Reversão indisponível."}finally{busy=false}}}){Text("Reverter modelo físico")}
    Text(message)
}

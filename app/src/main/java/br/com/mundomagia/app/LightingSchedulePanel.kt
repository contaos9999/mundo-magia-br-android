package br.com.mundomagia.app
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

@Composable fun LightingSchedulePanel(authority:ProtectedSessionAuthority,stopEpoch:Int,onStopAll:()->Unit,onScenes:()->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope();val vault=remember{LightingScheduleVault(ctx)}
    val profile=authority.securityContext().profileId
    var scenesFailed by remember(profile){mutableStateOf(false)};var cancelling by remember(profile){mutableStateOf(false)}
    var scenes by remember(profile){mutableStateOf<List<ResidentialScene>>(emptyList())}
    var selected by remember(profile){mutableStateOf<ResidentialScene?>(null)}
    var hour by remember(profile){mutableStateOf("19:00")};var days by remember(profile){mutableStateOf((1..7).toSet())}
    val tokenText=remember(profile){SecretText()};var token by tokenText;var fingerprint by remember(profile){mutableStateOf("")}
    var ask by remember(profile){mutableStateOf<ResidentialScene?>(null)};var busy by remember{mutableStateOf(false)}
    var situation by remember{mutableStateOf(vault.status())};var page by remember(profile){mutableIntStateOf(1)}
    val statusNotice=remember{NoticeState("")};var status by statusNotice
    val active=remember{java.util.concurrent.atomic.AtomicBoolean(false)}
    var session by remember{mutableStateOf<Int?>(null)}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){active.set(false);ask=null;token=""}}
    DisposableEffect(Unit){onDispose{active.set(false)}}
    val wide=Modifier.fillMaxWidth().heightIn(min=56.dp)
    // Only scenes with one light can have an hour; the list is read when the page opens.
    LaunchedEffect(profile){
        val read=runCatching{ctx.getSharedPreferences("residential_scene_defs",Context.MODE_PRIVATE).getStringSet("definitions",emptySet())!!.map(ResidentialSceneStorage::decode).filter{it.ownedBy(authority.securityContext().profileId)&&LightingSchedule(it,0,setOf(1),1,0,0).valid()}.sortedBy{it.name}}
        scenes=read.getOrDefault(emptyList());scenesFailed=read.isFailure
    }
    MMBRSectionCard("Horário marcado"){Text(scheduleWords(situation))}
    MagicGuidance("Escolha a hora de a luz mudar.",details="Uma programação ativa, por até sete dias, uma luz não crítica por ocorrência. Horário aproximado: janela máxima de 20 minutos, sem reposição de horário perdido. Pode funcionar com app fechado; após reinício ou alteração significativa do relógio, exige nova autorização.")
    // An hour outside the hours of the scene would never come.
    val hourFits=minuteOf(hour)?.let{selected?.window?.covers(it)}!=false
    GuidedPages(page,SCHEDULE_PAGES,{page=it},canGo=!busy&&when(page){1->selected!=null;2->hourFits;3->days.isNotEmpty();else->true}){
        when(page){
            1->{
                AccessibleSectionTitle("Qual cena?",large=false)
                if(scenesFailed)MagicGuidance("Não consegui abrir as cenas. Elas continuam guardadas.",details="Definições incompatíveis; dados preservados.")
                else if(scenes.isEmpty()){
                    MagicGuidance("Primeiro crie uma cena com uma luz só.")
                    Button(onClick=onScenes,modifier=wide,shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Ir para Cenas mágicas")}
                }
                PictureGrid(scenes) { s ->
                    PictureCard(s.name,{selected=s;token="";fingerprint=""},!busy,highlighted=selected==s,chosen=selected==s){SceneStepsPicture(s.steps)}
                }
            }
            2->{
                ClockChooser("Que horas?",hour,!busy){hour=it}
                if(!hourFits)selected?.let{MagicGuidance("Esta cena só funciona "+HomeSentences.hours(it.window)+". Escolha uma hora dentro disso.")}
            }
            3->{
                AccessibleSectionTitle("Em quais dias?",large=false)
                MMBROptionGrid((1..7).toList()) { i ->
                    FilterChip(selected=i in days,enabled=!busy,onClick={days=if(i in days)days-i else days+i},label={Text(labels[i-1])}, shape = MMBRControlShape, colors = mmbrChoiceColors())
                }
            }
            else->{
                AccessibleSectionTitle("Vai ser assim",large=false)
                selected?.steps?.singleOrNull()?.let{StoryText(HomeSentences.schedule(it,hour,days))}
                MagicGuidance("Chame um adulto para terminar.")
                SecretField(tokenText,"Chave da casa (fica cifrada)",2048,!busy)
                if(selected?.provider==SceneProvider.HUE)OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado")},modifier=Modifier.fillMaxWidth(),enabled=!busy, shape = MMBRControlShape)
                Button(enabled=!busy&&selected!=null&&hourFits&&days.isNotEmpty(),onClick={ask=selected},modifier=wide, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Marcar o horário")}
            }
        }
    }
    androidx.activity.compose.BackHandler(page>1){if(!busy)page--}
    ask?.let{s->MagicConfirmDialog(onDismissRequest={ask=null},title={Text("Um adulto confirma")},text={Text("Cena "+s.name+" ("+s.steps.single().resource+": "+(if(s.steps.single().on)"ligar" else "desligar")+") às "+hour+" no fuso "+s.window.zone+". Dias: "+days.sorted().joinToString{labels[it-1]}+". Substitui programação anterior. Até sete dias; nenhuma ação crítica.")},confirmButton={Button(onClick={
        ask=null
        val minute=runCatching{require(hour.matches(Regex("[0-9]{2}:[0-9]{2}")));val v=hour.split(":").map{it.toInt()};require(v[0] in 0..23&&v[1] in 0..59);v[0]*60+v[1]}.getOrNull()
        if(minute==null){status="Horário inválido.";return@Button}
        val plan=LightingSchedule(s,minute,days.toSet(),System.currentTimeMillis(),SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
        val storedGeneration=vault.generation();val secret=token.toCharArray();val cert=fingerprint;token="";busy=true
        onStopAll();val generation=authority.generation();session=generation;active.set(true)
        val access=ProtectedScope.SCHEDULE_INSTALL
        val bound=scheduleInstallTarget(plan,cert)
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val issued=authority.issue(generation,access,bound,active.get());grant=issued
            val security=authority.securityContext()
            val ok=withContext(Dispatchers.IO){vault.installAuthorized(plan,secret,cert,storedGeneration,authority,issued,security){active.get()}}
            if(authority.generation()==generation)status=if(ok)"Horário marcado! Nada muda agora." else "O horário não foi marcado. Confira a chave da casa."
            situation=vault.status()
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Programação não confirmada."}finally{authority.revoke(grant);active.set(false);secret.fill('\u0000');busy=false}}
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Marcar o horário")}},dismissButton={TextButton(onClick={ask=null}){Text("Cancelar")}})}
    if(cancelling)MagicConfirmDialog(onDismissRequest={cancelling=false},title={Text("Tem certeza?")},text={Text("O horário marcado será cancelado. Para usar de novo, é preciso marcar outra vez.")},
        confirmButton={TextButton(onClick={cancelling=false;active.set(false);ask=null;token="";status=runCatching{vault.revoke();"Horário cancelado. Um pedido já enviado ainda pode acontecer."}.getOrDefault("Não sei se o horário foi cancelado. Use o botão vermelho.");situation=vault.status()}){Text("Sim, cancelar")}},
        dismissButton={TextButton(onClick={cancelling=false}){Text("Não")}})
    OutlinedButton(enabled=remember(situation,busy){vault.configured()},onClick={cancelling=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp), shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar o horário marcado")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}
private const val SCHEDULE_PAGES=4
private val labels=listOf("Segunda","Terça","Quarta","Quinta","Sexta","Sábado","Domingo")

/** The vault keeps its exact record; the screen says the same in plain words. An unknown record is shown as it is. */
internal fun scheduleWords(status:String)=when{
    status=="Nenhuma programação."->"Nenhum horário marcado."
    status.startsWith("Programação revogada")->"Nenhum horário marcado. Se havia algum, foi cancelado, mas a luz ainda pode mudar uma vez."
    status.startsWith("Autorização ativa")->"Tem um horário marcado. Vale por até sete dias."
    status.startsWith("Registro pendente")||status.startsWith("Registro incompleto")||status.startsWith("Programação não confirmada")->"O horário não ficou marcado. Marque de novo."
    status.startsWith("Ocorrência reservada")->"Chegou a hora! Olhe se a luz mudou."
    status.startsWith("Última ocorrência")->"A luz mudou na hora marcada."
    status.startsWith("Ocorrência não confirmada")||status.startsWith("Falha")->"Não sei se a luz mudou. O horário foi cancelado. Olhe a lâmpada e marque de novo."
    status.startsWith("Autorização expirada")->"O horário venceu ou o celular foi reiniciado. Marque de novo."
    status.startsWith("Cena ausente")||status.startsWith("Programação inválida")->"A cena mudou e o horário foi cancelado. Marque de novo."
    else->status
}

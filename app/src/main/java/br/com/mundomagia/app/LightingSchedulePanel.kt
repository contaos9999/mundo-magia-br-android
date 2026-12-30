package br.com.mundomagia.app
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

@Composable fun LightingSchedulePanel(pinVault:ParentPinVault,authority:ProtectedSessionAuthority,stopEpoch:Int,onStopAll:()->Unit){
    val ctx=LocalContext.current;val scope=rememberCoroutineScope();val vault=remember{LightingScheduleVault(ctx)}
    val profile=authority.securityContext().profileId
    var scenes by remember(profile){mutableStateOf<List<ResidentialScene>>(emptyList())}
    var selected by remember(profile){mutableStateOf<ResidentialScene?>(null)}
    var hour by remember(profile){mutableStateOf("19:00")};var days by remember(profile){mutableStateOf((1..7).toSet())}
    var token by remember(profile){mutableStateOf("")};var pin by remember(profile){mutableStateOf("")};var fingerprint by remember(profile){mutableStateOf("")}
    var ask by remember(profile){mutableStateOf<ResidentialScene?>(null)};var busy by remember{mutableStateOf(false)}
    val statusNotice=remember{NoticeState(vault.status())};var status by statusNotice
    val active=remember{java.util.concurrent.atomic.AtomicBoolean(false)}
    var session by remember{mutableStateOf<Int?>(null)}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){active.set(false);ask=null;pin="";token=""}}
    DisposableEffect(Unit){onDispose{active.set(false)}}
    AccessibleSectionTitle("Programação autônoma de iluminação",large=true)
    MagicGuidance("Escolha a hora de a luz mudar. Um adulto confirma.",details="Uma programação ativa, por até sete dias, uma luz não crítica por ocorrência. Horário aproximado: janela máxima de 20 minutos, sem reposição de horário perdido. Pode funcionar com app fechado; após reinício ou alteração significativa do relógio, exige nova autorização.")
    Button(enabled=!busy,onClick={
        selected=null;scenes=runCatching{ctx.getSharedPreferences("residential_scene_defs",Context.MODE_PRIVATE).getStringSet("definitions",emptySet())!!.map(ResidentialSceneStorage::decode).filter{it.ownedBy(authority.securityContext().profileId)&&LightingSchedule(it,0,setOf(1),1,0,0).valid()}.sortedBy{it.name}}.getOrDefault(emptyList())
        status=vault.status()
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Carregar cenas de uma luz")}
    MMBROptionGrid((scenes).toList()) { s ->
        FilterChip(selected=selected==s,enabled=!busy,onClick={selected=s;token="";fingerprint=""},label={Text(s.name)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    OutlinedTextField(hour,{hour=it.take(5)},label={Text("Horário HH:mm")},enabled=!busy, shape = MMBRControlShape)
    val labels=listOf("Seg","Ter","Qua","Qui","Sex","Sáb","Dom")
    MMBROptionGrid((1..7).toList()) { i ->
        FilterChip(selected=i in days,enabled=!busy,onClick={days=if(i in days)days-i else days+i},label={Text(labels[i-1])}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    MMBRSectionCard("Credenciais e autorização") {
    OutlinedTextField(token,{token=it.take(2048)},label={Text("Credencial cifrada para programação")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    if(selected?.provider==SceneProvider.HUE)OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    }
    Button(enabled=!busy&&selected!=null&&days.isNotEmpty(),onClick={ask=selected}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Revisar e autorizar programação")}
    ask?.let{s->MagicConfirmDialog(onDismissRequest={ask=null},title={Text("Autorizar iluminação recorrente")},text={Text("Cena "+s.name+" ("+s.steps.single().resource+" — "+(if(s.steps.single().on)"ligar" else "desligar")+") às "+hour+" no fuso "+s.window.zone+". Dias: "+days.sorted().joinToString{labels[it-1]}+". Substitui programação anterior. Até sete dias; nenhuma ação crítica.")},confirmButton={Button(onClick={
        ask=null
        val minute=runCatching{require(hour.matches(Regex("[0-9]{2}:[0-9]{2}")));val v=hour.split(":").map{it.toInt()};require(v[0] in 0..23&&v[1] in 0..59);v[0]*60+v[1]}.getOrNull()
        if(minute==null){status="Horário inválido.";return@Button}
        val plan=LightingSchedule(s,minute,days.toSet(),System.currentTimeMillis(),SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
        val storedGeneration=vault.generation();val pass=pin.toCharArray();val secret=token.toCharArray();val cert=fingerprint;pin="";token="";busy=true
        onStopAll();val generation=authority.generation();session=generation;active.set(true)
        val access=ProtectedScope.SCHEDULE_INSTALL
        val bound=scheduleInstallTarget(plan,cert)
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){pinVault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued
            val security=authority.securityContext()
            val ok=withContext(Dispatchers.IO){vault.installAuthorized(plan,secret,cert,storedGeneration,authority,issued,security){active.get()}}
            if(authority.generation()==generation)status=if(ok)"Programação autorizada e registrada. Nenhum disparo imediato." else "Autorização recusada."
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Programação não confirmada."}finally{authority.revoke(grant);active.set(false);pass.fill('\u0000');secret.fill('\u0000');busy=false}}
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar com PIN")}},dismissButton={TextButton(onClick={ask=null}){Text("Cancelar")}})}
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { OutlinedButton(onClick={active.set(false);ask=null;pin="";token="";status=runCatching{vault.revoke();vault.status()}.getOrDefault("Revogação não confirmada.")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar programação")} }
            1 -> { OutlinedButton(onClick={status=vault.status()}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Consultar situação")} }
            else -> Unit
        }
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

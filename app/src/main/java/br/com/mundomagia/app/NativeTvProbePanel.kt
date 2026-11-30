package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable fun NativeTvProbePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    val scope=rememberCoroutineScope()
    var brand by remember{mutableStateOf(NativeTvBrand.SAMSUNG)}
    var ip by remember{mutableStateOf("")};var fingerprint by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)};var status by remember{mutableStateOf("Nenhuma consulta direta.")}
    val active=remember{AtomicBoolean(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch){active.set(false);pin=""}}
    DisposableEffect(Unit){onDispose{active.set(false)}}
    Text("Diagnóstico direto de Smart TV",style=MaterialTheme.typography.titleLarge)
    Text("Sem Home Assistant nesta consulta. Samsung: leitura experimental de estado. LG e Android TV: somente confirmação de transporte TLS; pareamento e comandos ainda não disponíveis. O certificado precisa ser conferido por canal independente.")
    for(v in NativeTvBrand.entries)FilterChip(selected=brand==v,enabled=!busy,onClick={brand=v;fingerprint=""},label={Text(when(v){NativeTvBrand.SAMSUNG->"Samsung";NativeTvBrand.LG_WEBOS->"LG webOS";NativeTvBrand.ANDROID_TV->"Android / Google TV"})})
    OutlinedTextField(ip,{ip=it.take(15)},label={Text("IPv4 privado da TV")},enabled=!busy)
    OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado conferido")},enabled=!busy)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),enabled=!busy)
    Button(enabled=!busy,onClick={
        val target=NativeTvEndpoint.parse(brand,ip,fingerprint)?:run{status="Endereço ou certificado inválido.";return@Button}
        val pass=pin.toCharArray();pin="";busy=true;onStopAll();sessionEpoch=stopEpoch+1;active.set(true)
        scope.launch{try{
            val result=withContext(Dispatchers.IO){if(vault.verify(pass)&&active.get())NativeTvProbe.probe(target){active.get()} else NativeTvObservation.UNAVAILABLE}
            if(active.get()&&sessionEpoch==epoch)status=when(result){NativeTvObservation.ON->"API informa ligado.";NativeTvObservation.OFF->"API informa desligado.";NativeTvObservation.STANDBY->"API informa espera.";NativeTvObservation.TLS_ONLY->"TLS com certificado conferido; sem confirmação de controle.";NativeTvObservation.UNKNOWN->"Resposta sem estado confiável.";NativeTvObservation.UNAVAILABLE->"Consulta indisponível ou não autorizada."}
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Consulta não confirmada."}finally{pass.fill('\u0000');active.set(false);busy=false}}
    }){Text("Consultar diretamente, sem comando")}
    OutlinedButton(onClick={active.set(false);status="Consulta cancelada."}){Text("Cancelar consulta")}
    Text(status)
}

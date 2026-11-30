package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.ResidentialDiagnosticEndpoint
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable fun ResidentialDiagnosticPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    var base by remember{mutableStateOf("")};var entity by remember{mutableStateOf("")}
    var pin by remember{mutableStateOf("")};var token by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)};var status by remember{mutableStateOf("Nenhuma consulta.")}
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch){active.set(false);pin="";token=""}}
    DisposableEffect(Unit){onDispose{active.set(false)}}
    Text("Diagnóstico residencial ampliado",style=MaterialTheme.typography.titleLarge)
    Text("Consulta autenticada via Home Assistant: tomada, climatização e alto-falante. Somente leitura; não identifica Echo/Alexa nem autoriza acionamento ou automação.")
    OutlinedTextField(base,{base=it.take(100)},label={Text("URL HTTPS privada do HA")},enabled=!busy)
    OutlinedTextField(entity,{entity=it.take(100)},label={Text("switch, climate ou media_player")},enabled=!busy)
    OutlinedTextField(token,{token=it.take(2048)},label={Text("Token não salvo")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
    Button(enabled=!busy&&token.isNotBlank()&&pin.length==6,onClick={
        val target=ResidentialDiagnosticEndpoint.parse(base,entity)?:run{status="Endereço ou entidade inválida.";return@Button}
        val secret=token.toCharArray();val pass=pin.toCharArray();token="";pin="";busy=true;onStopAll();sessionEpoch=stopEpoch+1;active.set(true)
        scope.launch{try{
            val observed=withContext(Dispatchers.IO){if(vault.verify(pass)&&active.get())ResidentialDiagnostic.read(target,secret){active.get()} else null}
            if(active.get()&&sessionEpoch==epoch)status=observed?:"Indisponível, não autorizado ou capacidade não comprovada."
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Consulta não confirmada."}finally{secret.fill('\u0000');pass.fill('\u0000');active.set(false);busy=false}}
    }){Text("Consultar capacidade e estado")}
    OutlinedButton(onClick={active.set(false);token="";pin="";status="Consulta cancelada."}){Text("Cancelar diagnóstico")}
    Text(status)
}

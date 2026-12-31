package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable fun ResidentialDiagnosticPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    fun cancel(){authority.revoke(grant);grant=null;active.set(false)}
    var base by remember{mutableStateOf("")};var entity by remember{mutableStateOf("")}
    var pin by remember{mutableStateOf("")};var token by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma consulta.") };var status by statusNotice
    var health by remember{mutableStateOf<HomeHealth?>(null)}
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch){cancel();pin="";token=""}}
    DisposableEffect(Unit){onDispose{cancel()}}
    HealthLight(health)
    MagicGuidance("Aqui nada liga nem desliga.",details="Consulta autenticada via Home Assistant: tomada, climatização e alto-falante. Somente leitura; não identifica Echo/Alexa nem autoriza acionamento ou automação.")
    MMBRSectionCard("Um adulto preenche") {
    OutlinedTextField(base,{base=it.take(100)},label={Text("Endereço do Home Assistant (https)")},enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(entity,{entity=it.take(100)},label={Text("Aparelho, ex.: switch.tomada")},enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(token,{token=it.take(2048)},label={Text("Chave da casa (não fica guardada)")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    }
    Button(enabled=!busy&&token.isNotBlank()&&pin.length==6,onClick={
        val target=ResidentialDiagnosticEndpoint.parse(base,entity)?:run{status="Confira o endereço e o nome do aparelho.";return@Button}
        val secret=token.toCharArray();val pass=pin.toCharArray();token="";pin="";health=null;busy=true;onStopAll();val expected=authority.generation();sessionEpoch=expected;active.set(true)
        scope.launch{try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val access=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
            val bound=protectedActionTarget(target.base,target.entity,"READ")
            val issued=authority.issue(expected,access,bound,verified&&active.get(),true)
            grant=issued
            if(issued==null||!authority.beginOnce(issued,access,bound)){
                status="Consulta não autorizada.";return@launch
            }
            val gate=HomeRequestGate(authority,issued,access,bound)
            val observed=withContext(Dispatchers.IO){ResidentialDiagnostic.read(target,secret,{active.get()},gate)}
            if(active.get()&&gate.allowed()){health=ResidentialDiagnostic.health(observed);status=observed?:"O aparelho não respondeu ou não informou o que é."}
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Consulta não confirmada."}finally{secret.fill('\u0000');pass.fill('\u0000');cancel();busy=false}}
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Olhar agora")}
    if(busy)OutlinedButton(onClick={cancel();token="";pin="";status="Consulta cancelada."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

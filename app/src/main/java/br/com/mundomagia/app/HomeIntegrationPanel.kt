package br.com.mundomagia.app
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import br.com.mundomagia.domain.*
import java.util.concurrent.atomic.AtomicBoolean

@Composable fun HomeIntegrationPanel(vault:ParentPinVault,stopEpoch:Int,active:AtomicBoolean,onStart:()->Unit){
    val scope=rememberCoroutineScope()
    var url by remember{mutableStateOf("")};var entity by remember{mutableStateOf("")}
    var listIds by remember { mutableStateOf("") }
    var token by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")};var confirmPin by remember{mutableStateOf("")}
    var enrolled by remember{mutableStateOf(vault.enrolled())}
    var busy by remember{mutableStateOf(false)};var message by remember{mutableStateOf("Integração real ainda não homologada.")}
    var ask by remember{mutableStateOf<HomeOperation?>(null)}
    val latestEpoch by rememberUpdatedState(stopEpoch)
    DisposableEffect(Unit){onDispose{active.set(false)}}
    LaunchedEffect(stopEpoch){ask=null;token="";pin="";confirmPin="";enrolled=vault.enrolled()}
    fun execute(operation:HomeOperation){
        val endpoint=HomeEndpoint.parse(url,entity)?:run{message="Use HTTPS com IP privado e entidade light ou media_player.";return}
        if(!enrolled||!PinRules.valid(pin.toCharArray())||token.isBlank()||token.any{it.isWhitespace()||it.isISOControl()}){message="PIN e token válidos são obrigatórios.";return}
        val secret=token.toCharArray();val pass=pin.toCharArray()
        token="";pin="";ask=null;busy=true
        // Does not reuse a BLE session or trigger from speech/gesture.
        onStart();active.set(true);val epoch=stopEpoch+1
        scope.launch {
            try{
                val result=withContext(Dispatchers.IO){
                    val verified=vault.verify(pass)
                    ExplicitHomeAction.execute(endpoint,operation,verified,true,HomeAssistantTransport(secret){active.get()}){active.get()}
                }
                if(active.get()&&epoch==latestEpoch)message=when(result.result){
                    HomeResult.CONFIRMED->"Estado confirmado pela API: "+result.state
                    HomeResult.REQUESTED_UNCONFIRMED->"Pedido sem confirmação de estado. Não foi repetido. Confira o equipamento."
                    HomeResult.UNAVAILABLE->"Estado indisponível; confira endereço, certificado, token e entidade."
                    HomeResult.BLOCKED->"Operação bloqueada pelo controle de segurança."
                    HomeResult.UNSUPPORTED->"A TV não informa suporte a este comando. Nenhuma solicitação foi enviada."
                }
            }catch(e:CancellationException){throw e}catch(_:Exception){message="Operação não confirmada."}finally{secret.fill('\u0000');pass.fill('\u0000');active.set(false);busy=false}
        }
    }
    fun observeAllowlist() {
        val ids = listIds.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        if (ids.size !in 1..32 || ids.any { HomeEndpoint.parse(url, it) == null } ||
            token.isBlank() || token.any { it.isWhitespace() || it.isISOControl() } || pin.length != 6
        ) {
            message = "Informe a URL, as entidades autorizadas, o token e o PIN."
            return
        }
        val base = url
        val pass = pin.toCharArray()
        val secret = token.toCharArray()
        onStart()
        val expectedEpoch = stopEpoch + 1
        active.set(true)
        pin = ""
        token = ""
        busy = true
        scope.launch {
            try {
                val found = withContext(Dispatchers.IO) {
                    check(vault.verify(pass) && active.get())
                    HomeAssistantTransport(secret) { active.get() }.readAllowlist(base, ids)
                }
                if (active.get() && expectedEpoch == latestEpoch) {
                    message = if (found.isEmpty()) "Nenhuma entidade autorizada respondeu."
                    else found.entries.joinToString("\n") { (id, state) -> "$id · $state" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Consulta indisponível ou recusada."
            } finally {
                pass.fill('\u0000')
                secret.fill('\u0000')
                active.set(false)
                busy = false
            }
        }
    }

    AccessibleSectionTitle("Home Assistant — integração real experimental",large=true)
    Text("Apenas conexão HTTPS com certificado válido e IP da rede privada; luz e TV. Nenhuma ação disparada por magia. Token apenas nesta operação, sem backup. O envio não garante atuação.")
    if(!enrolled){
        OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Criar PIN do responsável")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!busy)
        OutlinedTextField(value=confirmPin,onValueChange={confirmPin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar PIN")},visualTransformation=PasswordVisualTransformation(),enabled=!busy)
        Button(enabled=!busy&&pin.length==6&&pin==confirmPin,onClick={
            val a=pin.toCharArray();val b=confirmPin.toCharArray();pin="";confirmPin="";busy=true
            scope.launch{try{val ok=withContext(Dispatchers.IO){vault.enroll(a,b)};enrolled=vault.enrolled();message=if(ok)"PIN criado" else "Não foi possível criar PIN"}catch(e:CancellationException){throw e}catch(_:Exception){message="Proteção indisponível"}finally{a.fill('\u0000');b.fill('\u0000');busy=false}}
        }){Text("Criar PIN")}
    }else{
        OutlinedTextField(value=url,onValueChange={url=it.take(100)},label={Text("URL HTTPS do servidor local")},enabled=!busy,singleLine=true)
        OutlinedTextField(value=entity,onValueChange={entity=it.take(100)},label={Text("Entidade, ex.: light.sala")},enabled=!busy,singleLine=true)
        OutlinedTextField(value=token,onValueChange={token=it.take(2048)},label={Text("Token Home Assistant (não salvo)")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,singleLine=true)
        OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!busy)
        Button(enabled=!busy,onClick={execute(HomeOperation.READ)}){Text("Consultar estado real")}
        OutlinedTextField(listIds, { listIds = it.take(2048) },
            label = { Text("Entidades autorizadas, separadas por vírgula") }, enabled = !busy)
        OutlinedButton(enabled = !busy && listIds.isNotBlank(), onClick = ::observeAllowlist) {
            Text("Listar entidades autorizadas")
        }
        OutlinedButton(enabled=!busy,onClick={ask=HomeOperation.TURN_ON}){Text("Solicitar ligar")}
        OutlinedButton(enabled=!busy,onClick={ask=HomeOperation.TURN_OFF}){Text("Solicitar desligar")}
        ask?.let{op->AlertDialog(onDismissRequest={ask=null},title={Text("Confirmar comando físico")},text={Text("Enviar uma única solicitação para "+entity+"? Confirme que é seu equipamento e que a ação é segura.")},confirmButton={Button(onClick={execute(op)}){Text("Confirmar")}},dismissButton={TextButton(onClick={ask=null}){Text("Cancelar")}})}
    }
    OutlinedButton(onClick={active.set(false);ask=null;token="";pin="";confirmPin="";message="Sessão cancelada. Um comando já enviado pode ter efeito."}){Text("Cancelar operação")}
    Text(message)
}

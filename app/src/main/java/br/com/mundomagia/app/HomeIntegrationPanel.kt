package br.com.mundomagia.app
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*
import br.com.mundomagia.domain.*

@Composable fun HomeIntegrationPanel(vault:ParentPinVault,stopEpoch:Int,authority:ProtectedSessionAuthority,onStopAll:()->Unit){
    val scope=rememberCoroutineScope()
    val context=androidx.compose.ui.platform.LocalContext.current
    val credentials=remember(context){HomeAssistantCredentialVault(context)}
    val profile=authority.securityContext().profileId
    var useSaved by remember(profile){mutableStateOf(false)}
    var url by remember(profile){mutableStateOf("")};var entity by remember(profile){mutableStateOf("")}
    var listIds by remember(profile) { mutableStateOf("") }
    var token by remember(profile){mutableStateOf("")};var pin by remember(profile){mutableStateOf("")};var confirmPin by remember(profile){mutableStateOf("")}
    var enrolled by remember{mutableStateOf(vault.enrolled())}
    var busy by remember{mutableStateOf(false)};val messageNotice=remember{NoticeState("Integração real ainda não homologada.") };var message by messageNotice
    var ask by remember(profile){mutableStateOf<HomeOperation?>(null)}
    LaunchedEffect(stopEpoch){ask=null;token="";pin="";confirmPin="";enrolled=vault.enrolled()}
    fun execute(operation:HomeOperation){
        val endpoint=HomeEndpoint.parse(url,entity)?:run{message="Use HTTPS com IP privado e entidade light ou media_player.";return}
        val saved=useSaved
        if(!enrolled||!PinRules.valid(pin.toCharArray())||(!saved&&(token.isBlank()||token.any{it.isWhitespace()||it.isISOControl()}))){message="PIN e token válidos são obrigatórios.";return}
        val secret=if(saved)CharArray(0)else token.toCharArray();val pass=pin.toCharArray()
        token="";pin="";ask=null;busy=true
        val access = if (operation == HomeOperation.READ) ProtectedScope.HOME_ASSISTANT_READ
            else ProtectedScope.HOME_ASSISTANT_POWER
        val target = protectedActionTarget(endpoint.base, endpoint.entity, operation.name)
        onStopAll()
        val generation = authority.generation()
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            var loaded:CharArray?=null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val authorized = authority.issue(generation, access, target, verified, explicit = true)
                grant = authorized
                if (authorized == null) {
                    if (authority.generation() == generation) message = "Operação bloqueada pelo controle de segurança."
                    return@launch
                }
                val security=authority.securityContext()
                val permitted = { authority.decisionForContext(authorized,access,target,security)==PolicyDecision.ALLOW }
                val result = withContext(Dispatchers.IO) {
                    if(saved)loaded=credentials.readForOperation(endpoint,operation,authority,authorized,security)
                    val effective=if(saved)loaded else secret
                    if(effective==null)HomeObservation(HomeResult.BLOCKED,null)
                    else ExplicitHomeAction.execute(endpoint, operation, authority, authorized, HomeAssistantTransport(effective, permitted, HomeRequestGate(authority,authorized,access,target,security)))
                }
                if(permitted())message=when(result.result){
                    HomeResult.CONFIRMED->"Estado confirmado pela API: "+result.state
                    HomeResult.REQUESTED_UNCONFIRMED->"Pedido sem confirmação de estado. Não foi repetido. Confira o equipamento."
                    HomeResult.UNAVAILABLE->"Estado indisponível; confira endereço, certificado, token e entidade."
                    HomeResult.BLOCKED->"Operação bloqueada pelo controle de segurança."
                    HomeResult.UNSUPPORTED->"A TV não informa suporte a este comando. Nenhuma solicitação foi enviada."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (authority.generation() == generation) message = "Operação não confirmada."
            } finally {
                authority.revoke(grant)
                loaded?.fill('\u0000')
                secret.fill('\u0000')
                pass.fill('\u0000')
                busy = false
            }
        }
    }
    fun manageCredential(save:Boolean){
        val endpoint=HomeEndpoint.parse(url,entity)?:run{message="Destino HTTPS inválido.";return}
        if(!enrolled||pin.length!=6||(save&&(token.isBlank()||token.any{it.isWhitespace()||it.isISOControl()}))){
            message="Informe o PIN e, para salvar, o token.";return
        }
        val pass=pin.toCharArray();val secret=if(save)token.toCharArray()else CharArray(0)
        pin="";token="";ask=null;busy=true
        onStopAll()
        val generation=authority.generation()
        val access=ProtectedScope.HOME_ASSISTANT_CREDENTIAL
        val target=haCredentialTarget(endpoint,save)
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                val authorized=authority.issue(generation,access,target,verified,true)
                grant=authorized
                if(authorized==null){message="Credencial: autorização recusada.";return@launch}
                val security=authority.securityContext()
                val active={authority.decisionForContext(authorized,access,target,security)==PolicyDecision.ALLOW}
                val ok=withContext(Dispatchers.IO){
                    if(save){
                        val state=HomeAssistantTransport(secret,active,HomeRequestGate(authority,authorized,access,target,security)).read(endpoint)
                        state!=null&&state !in setOf("unknown","unavailable")&&active()&&
                            credentials.saveAuthorized(endpoint,secret,authority,authorized,security)
                    }else credentials.revokeAuthorized(endpoint,authority,authorized,security)
                }
                if(active())message=if(ok){if(save)"Credencial registrada no cofre local para esta entidade." else "Credencial removida e chave revogada."}else "Alteração da credencial não confirmada."
            }catch(e:CancellationException){throw e}
            catch(_:Exception){if(authority.generation()==generation)message="Alteração da credencial não confirmada."}
            finally{authority.revoke(grant);secret.fill('\u0000');pass.fill('\u0000');busy=false}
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
        val base = checkNotNull(HomeEndpoint.parse(url, ids.first())).base
        val access = ProtectedScope.HOME_ASSISTANT_READ
        val target = protectedActionTarget(base, "allowlist", *ids.sorted().toTypedArray())
        val pass = pin.toCharArray()
        val secret = token.toCharArray()
        onStopAll()
        val generation = authority.generation()
        pin = ""
        token = ""
        busy = true
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val authorized = checkNotNull(authority.issue(generation, access, target, verified, explicit = true))
                grant = authorized
                check(authority.beginOnce(authorized,access,target))
                val permitted = { authority.allows(authorized, access, target) }
                val found = withContext(Dispatchers.IO) {
                    HomeAssistantTransport(secret, permitted, HomeRequestGate(authority,authorized,access,target)).readAllowlist(base, ids)
                }
                if (permitted()) {
                    message = if (found.isEmpty()) "Nenhuma entidade autorizada respondeu."
                    else found.entries.joinToString("\n") { (id, state) -> "$id · $state" }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (authority.generation() == generation) message = "Consulta indisponível ou recusada."
            } finally {
                authority.revoke(grant)
                pass.fill('\u0000')
                secret.fill('\u0000')
                busy = false
            }
        }
    }

    AccessibleSectionTitle("Home Assistant — integração real experimental",large=true)
    MagicGuidance("Ligue a sua casa ao aplicativo com a ajuda de um adulto.",details="Apenas conexão HTTPS com certificado válido e IP da rede privada; luz e TV. Nenhuma ação disparada por magia. Token temporário por padrão; cofre opcional por perfil e entidade, sem backup. O envio não garante atuação.")
    if(!enrolled){
        OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Criar PIN do responsável")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(value=confirmPin,onValueChange={confirmPin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("Confirmar PIN")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        Button(enabled=!busy&&pin.length==6&&pin==confirmPin,onClick={
            val a=pin.toCharArray();val b=confirmPin.toCharArray();pin="";confirmPin="";busy=true
            scope.launch{try{val ok=withContext(Dispatchers.IO){vault.enroll(a,b)};enrolled=vault.enrolled();message=if(ok)"PIN criado" else "Não foi possível criar PIN"}catch(e:CancellationException){throw e}catch(_:Exception){message="Proteção indisponível"}finally{a.fill('\u0000');b.fill('\u0000');busy=false}}
        }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Criar PIN")}
    }else{
        MMBRSectionCard("Servidor e credenciais") {
        OutlinedTextField(value=url,onValueChange={url=it.take(100)},label={Text("URL HTTPS do servidor local")},enabled=!busy,singleLine=true,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(value=entity,onValueChange={entity=it.take(100)},label={Text("Entidade, ex.: light.sala")},enabled=!busy,singleLine=true,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(value=token,onValueChange={token=it.take(2048)},label={Text("Token Home Assistant (não salvo)")},visualTransformation=PasswordVisualTransformation(),enabled=!busy,singleLine=true,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedTextField(value=pin,onValueChange={pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        }
        FilterChip(selected=useSaved,enabled=!busy,onClick={useSaved=!useSaved;token="";ask=null},label={Text("Usar credencial do cofre")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
        MMBROptionGrid(listOf(0,1,2)) { action ->
            when(action) {
                0 -> { OutlinedButton(enabled=!busy&&!useSaved&&token.isNotBlank(),onClick={manageCredential(true)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Validar e guardar token com PIN")} }
                1 -> { OutlinedButton(enabled=!busy,onClick={manageCredential(false)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar credencial local com PIN")} }
                2 -> { Button(enabled=!busy,onClick={execute(HomeOperation.READ)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Consultar estado real")} }
                else -> Unit
            }
        }
        OutlinedTextField(listIds, { listIds = it.take(2048) },
            label = { Text("Entidades autorizadas, separadas por vírgula") }, enabled = !busy, shape = MMBRControlShape)
        OutlinedButton(enabled = !busy && listIds.isNotBlank(), onClick = ::observeAllowlist, shape = MMBRControlShape, colors = MMBRSecondaryColors()) {
            Text("Listar entidades autorizadas")
        }
        MMBROptionGrid(listOf(0,1)) { action ->
            when(action) {
                0 -> { OutlinedButton(enabled=!busy,onClick={ask=HomeOperation.TURN_ON}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Solicitar ligar")} }
                1 -> { OutlinedButton(enabled=!busy,onClick={ask=HomeOperation.TURN_OFF}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Solicitar desligar")} }
                else -> Unit
            }
        }
        ask?.let{op->MagicConfirmDialog(onDismissRequest={ask=null},title={Text("Confirmar comando físico")},text={Text("Enviar uma única solicitação para "+entity+" em "+url+(if(useSaved)" usando a credencial do cofre" else " usando o token temporário")+"? Confirme que é seu equipamento e que a ação é segura.")},confirmButton={Button(onClick={execute(op)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Confirmar")}},dismissButton={TextButton(onClick={ask=null}){Text("Cancelar")}})}
    }
    OutlinedButton(onClick={onStopAll();ask=null;token="";pin="";confirmPin="";message="Sessão cancelada. Um comando já enviado pode ter efeito."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar operação")}
    NoticeText(message,revision=messageNotice.revision,persistent=busy)
}

package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*

@Composable fun LgWakePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val context=LocalContext.current;val credentials=remember(context){TvCredentialVault(context)};val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    var session by remember{mutableStateOf<Int?>(null)}
    var ip by remember{mutableStateOf("")};var fingerprint by remember{mutableStateOf("")};var certificatePem by remember{mutableStateOf("")};var key by remember{mutableStateOf("")}
    var mac by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma operação.") };var status by statusNotice
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){active.set(false);pin="";key="";consent=false}}
    DisposableEffect(Unit){onDispose{active.set(false);authority.revoke(panelGrant.getAndSet(null))}}
    fun execute(mode:Int){
        if(busy||!consent||pin.length!=6)return
        val target=if(mode!=2)NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,ip,fingerprint) else null
        if(mode!=2&&target==null){status="Endereço ou certificado inválido.";return}
        val trust=if(mode in 0..1)PinnedTvTrust.parse(checkNotNull(target),certificatePem)?:run{status="Certificado PEM não corresponde ao SHA-256 conferido.";return} else null
        val pass=pin.toCharArray();val secret=key.toCharArray();val host=ip;val address=mac
        pin="";key="";consent=false;busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;session=generation;active.set(true)
        val access=when(mode){0,1->LgNativeRemote.scope(mode==1);2->ProtectedScope.TV_POWER;else->ProtectedScope.TV_REVOKE}
        val bound=protectedActionTarget("LG_WEBOS",host,target?.fingerprint.orEmpty(),address,mode.toString())
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
            val gate=VersionedOperationGate(authority,issued,security,access,bound){active.get()}
            if(!gate.begin()){status="Autorização recusada.";return@launch}
            val permitted={gate.allowed()}
            val result=withContext(Dispatchers.IO){
                if(!permitted())return@withContext "Autorização recusada."
                if(mode==2){
                    if(TvWake.send(context,host,address,verified,true,permitted,
                        dispatch={send->gate.dispatch(send)}))"Pacote wake aceito para envio; ligação NÃO confirmada." else "Wake bloqueado ou indisponível."
                }else if(mode==3){
                    if(credentials.revoke(checkNotNull(target),verified&&permitted()))"Chave local removida. Remova também a autorização na TV." else "Revogação não confirmada."
                }else{
                    val device=checkNotNull(target);val generation=credentials.generation(device)
                    val saved=if(secret.isEmpty()&&verified)credentials.readWhileAuthorized(device,permitted) else null
                    try{when(LgNativeRemote.run(device,checkNotNull(trust),saved?:secret,mode==1,verified,true,onRegistered={registered->
                        verified&&credentials.saveWithDispatch(device,registered,generation,permitted){
                            publish->gate.dispatch(publish)
                        }
                    },active=permitted,dispatch={enqueue->gate.dispatch(enqueue)},
                        watchRevocation={cancel->gate.watch(cancel)})){
                    LgResult.BLOCKED->"Operação bloqueada."
                    LgResult.NOT_CONFIRMED->"Pareamento, permissão ou estado não confirmado."
                    LgResult.ACTIVE_REPORTED->"TV informa estado ativo."
                    LgResult.OFF_REQUEST_ACKNOWLEDGED->"Solicitação aceita; desligamento físico não confirmado."
                    LgResult.OFF_REQUEST_UNCERTAIN->"Envio incerto; não foi repetido."
                    }}finally{saved?.fill('\u0000')}
                }
            }
            if(active.get()&&authority.generation()==generation)status=result
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Operação não confirmada."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');secret.fill('\u0000');active.set(false);busy=false}}
    }
    AccessibleSectionTitle("LG direto e despertar TV na rede local")
    Text("LG: confirme o aviso de pareamento na própria TV; certificado conferido independentemente. Chave confirmada fica cifrada no Android Keystore e vinculada ao certificado. Sem chave válida, a TV pode pedir novo pareamento. Wake: somente TV própria com suporte previamente habilitado e MAC conferido; nenhum sucesso presumido.")
    MMBRSectionCard("Conexão e credenciais da TV") {
    OutlinedTextField(ip,{ip=it.take(15)},label={Text("IPv4 privado da TV")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado LG")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(certificatePem,{certificatePem=it.take(8192)},label={Text("Certificado público PEM conferido")},enabled=!busy,maxLines=4, shape = MMBRControlShape)
    OutlinedTextField(key,{key=it.take(256)},label={Text("Chave LG existente (opcional; validação na TV)")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    OutlinedTextField(mac,{mac=it.take(17)},label={Text("MAC para wake (xx:xx:xx:xx:xx:xx)")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    }
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma ação em TV própria")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={execute(0)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("LG: parear e consultar")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute(1)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("LG: parear e solicitar desligamento")} }
            2 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6&&WakePacket.build(mac)!=null,onClick={execute(2)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Enviar wake uma vez")} }
            3 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute(3)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar chave LG local")} }
            else -> Unit
        }
    }
    OutlinedButton(onClick={onStopAll();active.set(false);pin="";key="";consent=false;status="Operação interrompida; mensagem já aceita pelo transporte pode ter efeito."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status !in setOf("Endereço ou certificado inválido.","Certificado PEM não corresponde ao SHA-256 conferido.","Autorização recusada."))
}

package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*

internal class AtvOperationGate(private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant?,private val security:SecurityContext?,
    private val scope:ProtectedScope,private val target:String,private val active:()->Boolean){
    private var started=false
    fun begin():Boolean{
        if(started||!active()||!authority.beginOnceForContext(grant,scope,target,security))return false
        started=true
        return true
    }
    fun allowed()=started&&active()&&authority.decisionForContext(grant,scope,target,security)==PolicyDecision.ALLOW
}

@Composable fun AtvNativePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val context=LocalContext.current;val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{java.util.concurrent.atomic.AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    var session by remember{mutableStateOf<Int?>(null)}
    var ip by remember{mutableStateOf("")};var fingerprint by remember{mutableStateOf("")};var certificatePem by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")};var pending by remember{mutableStateOf<CompletableDeferred<String>?>(null)}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma operação.") };var status by statusNotice
    fun cancel(){active.set(false);authority.revoke(panelGrant.getAndSet(null));pending?.cancel();pending=null;code="";pin="";consent=false}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    DisposableEffect(Unit){onDispose{cancel()}}
    fun run(action:AtvAction?,revoke:Boolean=false){
        if(busy||!consent||pin.length!=6)return
        val target=NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,ip,fingerprint)?:run{status="Endereço ou certificado inválido.";return}
        val trust=if(revoke)null else PinnedTvTrust.parse(target,certificatePem)?:run{status="Certificado PEM não corresponde ao SHA-256 conferido.";return}
        val pass=pin.toCharArray();pin="";consent=false;busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;session=generation;active.set(true)
        val access=when{revoke->ProtectedScope.TV_REVOKE;action==null->ProtectedScope.TV_PAIR;action==AtvAction.READ->ProtectedScope.TV_READ;else->ProtectedScope.TV_POWER}
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,if(revoke)"revoke" else action?.name?:"pair")
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
            val gate=AtvOperationGate(authority,issued,security,access,bound){active.get()}
            if(!gate.begin()){status="Autorização central recusada.";return@launch}
            val permitted={gate.allowed()}
            val result=if(revoke){
                if(withContext(Dispatchers.IO){AtvNative.revoke(context,target,verified&&permitted())})"Identidade e pareamento locais removidos. Remova também o aplicativo na TV." else "Revogação não confirmada."
            }else if(action==null){
                val ok=AtvNative.pair(context,target,checkNotNull(trust),verified,permitted){
                    withContext(Dispatchers.Main){
                        check(permitted())
                        val deferred=CompletableDeferred<String>();pending=deferred;status="Digite o código hexadecimal que apareceu na TV."
                        try{withTimeout(90_000){deferred.await()}.also{check(permitted())}}finally{pending=null;code=""}
                    }
                }
                if(ok)"Pareamento aceito; consulte a conexão antes de controlar." else "Pareamento recusado ou não confirmado."
            }else when(withContext(Dispatchers.IO){AtvNative.operate(context,target,checkNotNull(trust),action,verified,permitted)}){
                AtvResult.BLOCKED->"Operação bloqueada ou capacidade ausente."
                AtvResult.UNAVAILABLE->"TV indisponível; estado não confirmado."
                AtvResult.ON->"TV informa ligada."
                AtvResult.OFF->"TV informa desligada."
                AtvResult.REQUEST_UNCONFIRMED->"Pedido enviado sem confirmação de estado; sem repetição."
                AtvResult.STATE_CONFIRMED->"Estado desejado informado pela TV."
            }
            if(active.get()&&authority.generation()==generation)status=result
        }catch(e:TimeoutCancellationException){status="Prazo do pareamento encerrado."}catch(e:CancellationException){throw e}catch(_:Exception){status="Operação não confirmada."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');cancel();busy=false}}
    }
    AccessibleSectionTitle("Android / Google TV direto (Remote v2)")
    Text("Pareamento com código da TV e chave privada Android Keystore; certificado da TV conferido por canal independente. Sem ADB, sem Home Assistant. Wake via protocolo depende de TV acessível e suporte; nunca presume ligação.")
    MMBRSectionCard("Conexão e certificado") {
    OutlinedTextField(ip,{ip=it.take(15)},label={Text("IPv4 privado")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado TV")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(certificatePem,{certificatePem=it.take(8192)},label={Text("Certificado público PEM conferido")},enabled=!busy,maxLines=4, shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    }
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma operação em TV própria")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    MMBROptionGrid(listOf(0,1,2,3,4)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={run(null)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Iniciar pareamento")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.READ)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Consultar estado pareado")} }
            2 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.SLEEP)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Solicitar desligamento")} }
            3 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.WAKE)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Solicitar wake")} }
            4 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(null,true)}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar pareamento local")} }
            else -> Unit
        }
    }
    pending?.let{d->
        OutlinedTextField(code,{code=it.filter{c->c in '0'..'9'||c in 'a'..'f'||c in 'A'..'F'}.take(6)},label={Text("Código de pareamento da TV")}, shape = MMBRControlShape)
        Button(enabled=code.length==6,onClick={d.complete(code);code=""}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Confirmar código")}
    }
    OutlinedButton(onClick={cancel();status="Operação cancelada."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||pending!=null||status !in setOf("Endereço ou certificado inválido.","Certificado PEM não corresponde ao SHA-256 conferido.","Autorização central recusada.","Prazo do pareamento encerrado.","Operação cancelada."))
}

package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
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

@Composable fun AtvNativePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,address:String=""){
    var page by remember{mutableIntStateOf(1)};var checking by remember{mutableStateOf(false)}
    val context=LocalContext.current;val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{java.util.concurrent.atomic.AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    var session by remember{mutableStateOf<Int?>(null)}
    var ip by remember{mutableStateOf(address)};var fingerprint by remember{mutableStateOf("")};var certificatePem by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var code by remember{mutableStateOf("")};var pending by remember{mutableStateOf<CompletableDeferred<String>?>(null)}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma operação.") };var status by statusNotice
    fun cancel(){active.set(false);authority.revoke(panelGrant.getAndSet(null));pending?.cancel();pending=null;code="";pin="";consent=false}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    DisposableEffect(Unit){onDispose{cancel()}}
    fun run(action:AtvAction?,revoke:Boolean=false){
        if(busy||!consent||pin.length!=6)return
        val target=NativeTvEndpoint.parse(NativeTvBrand.ANDROID_TV,ip,fingerprint)?:run{status="Confira o número da TV e o código dela.";return}
        val trust=if(revoke)null else PinnedTvTrust.parse(target,certificatePem)?:run{status="O documento da TV não combinou. Nada foi enviado.";return}
        val pass=pin.toCharArray();pin="";consent=false;busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;session=generation;active.set(true)
        val access=when{revoke->ProtectedScope.TV_REVOKE;action==null->ProtectedScope.TV_PAIR;action==AtvAction.READ->ProtectedScope.TV_READ;else->ProtectedScope.TV_POWER}
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,if(revoke)"revoke" else action?.name?:"pair")
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
            val gate=AtvOperationGate(authority,issued,security,access,bound){active.get()}
            if(!gate.begin()){status="O PIN não foi aceito.";return@launch}
            val permitted={gate.allowed()}
            val result=if(revoke){
                if(withContext(Dispatchers.IO){AtvNative.revoke(context,target,verified&&permitted())})"Esqueci esta TV. Na TV, remova também o aplicativo." else "Não sei se a TV foi esquecida."
            }else if(action==null){
                val ok=AtvNative.pair(context,target,checkNotNull(trust),verified,permitted){
                    withContext(Dispatchers.Main){
                        check(permitted())
                        val deferred=CompletableDeferred<String>();pending=deferred;status="Digite o código que apareceu na TV."
                        try{withTimeout(90_000){deferred.await()}.also{check(permitted())}}finally{pending=null;code=""}
                    }
                }
                if(ok)"Pronto! Agora toque em Ver se está ligada." else "A TV não aceitou. Tente de novo."
            }else when(withContext(Dispatchers.IO){AtvNative.operate(context,target,checkNotNull(trust),action,verified,permitted)}){
                AtvResult.BLOCKED->"Esta TV não aceita esse pedido."
                AtvResult.UNAVAILABLE->"A TV não respondeu."
                AtvResult.ON->"A TV diz que está ligada."
                AtvResult.OFF->"A TV diz que está desligada."
                AtvResult.REQUEST_UNCONFIRMED->"Não sei se funcionou. Olhe a TV."
                AtvResult.STATE_CONFIRMED->"A TV diz que funcionou. Olhe para confirmar."
            }
            if(active.get()&&authority.generation()==generation)status=result
        }catch(e:TimeoutCancellationException){status="O tempo acabou. Tente de novo."}catch(e:CancellationException){throw e}catch(_:Exception){status="A TV não confirmou."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');cancel();busy=false}}
    }
    if(checking){
        NativeTvProbePanel(vault,stopEpoch,onStopAll,authority,NativeTvBrand.ANDROID_TV,ip,fingerprint,certificatePem,3)
        OutlinedButton(onClick={onStopAll();checking=false},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Voltar ao controle da TV")}
        return
    }
    GuidedPages(page,3,{page=it},canGo=!busy&&(page!=1||tvAddressOk(NativeTvBrand.ANDROID_TV,ip))){
    when(page){
    1->TvAddressStep(NativeTvBrand.ANDROID_TV,ip,!busy){ip=it}
    2->TvCertificateStep(NativeTvBrand.ANDROID_TV,ip,fingerprint,certificatePem,!busy,{fingerprint=it},{certificatePem=it})
    else->{
    AccessibleSectionTitle("O que você quer fazer?",large=false)
    MagicGuidance("Na primeira vez, um código aparece na TV.",details="Pareamento com código da TV e chave privada Android Keystore; certificado da TV conferido por canal independente. Sem ADB, sem Home Assistant. Acordar depende de a TV estar acessível e ter suporte; nunca presume que ligou.")
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),keyboardOptions=NumberPin,enabled=!busy, shape = MMBRControlShape)
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma vez: a TV é nossa")}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    MMBROptionGrid(listOf(0,1,2,3,4)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={run(null)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Ligar o aplicativo à TV")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.READ)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Ver se está ligada")} }
            2 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.SLEEP)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Desligar a TV")} }
            3 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(AtvAction.WAKE)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Acordar a TV")} }
            4 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(null,true)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Esquecer esta TV")} }
            else -> Unit
        }
    }
    pending?.let{d->
        OutlinedTextField(code,{code=it.filter{c->c in '0'..'9'||c in 'a'..'f'||c in 'A'..'F'}.take(6)},label={Text("Código que apareceu na TV")},modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        Button(enabled=code.length==6,onClick={d.complete(code);code=""}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Confirmar código")}
    }
    TextButton(onClick={onStopAll();checking=true},modifier=Modifier.heightIn(min=48.dp)){Text("Só conferir a conexão")}
    }}
    }
    if(busy)OutlinedButton(onClick={cancel();status="Cancelado."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||pending!=null)
}

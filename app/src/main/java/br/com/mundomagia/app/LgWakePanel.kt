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
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*

@Composable fun LgWakePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,address:String=""){
    var page by remember{mutableIntStateOf(1)};var checking by remember{mutableStateOf(false)}
    val context=LocalContext.current;val credentials=remember(context){TvCredentialVault(context)};val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    var session by remember{mutableStateOf<Int?>(null)}
    var ip by remember{mutableStateOf(address)};var fingerprint by remember{mutableStateOf("")};var certificatePem by remember{mutableStateOf("")};var key by remember{mutableStateOf("")}
    var mac by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma operação.") };var status by statusNotice
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){active.set(false);pin="";key="";consent=false}}
    DisposableEffect(Unit){onDispose{active.set(false);authority.revoke(panelGrant.getAndSet(null))}}
    fun execute(mode:Int){
        if(busy||!consent||pin.length!=6)return
        val target=if(mode!=2)NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,ip,fingerprint) else null
        if(mode!=2&&target==null){status="Confira o número da TV e o código dela.";return}
        val trust=if(mode in 0..1)PinnedTvTrust.parse(checkNotNull(target),certificatePem)?:run{status="O documento da TV não combinou. Nada foi enviado.";return} else null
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
                        dispatch={send->gate.dispatch(send)}))"Chamei a TV. Olhe se ela acordou." else "Não deu para chamar a TV."
                }else if(mode==3){
                    if(credentials.revoke(checkNotNull(target),verified&&permitted()))"Esqueci esta TV. Na TV, remova também o aplicativo." else "Não sei se a TV foi esquecida."
                }else{
                    val device=checkNotNull(target);val generation=credentials.generation(device)
                    val saved=if(secret.isEmpty()&&verified)credentials.readWhileAuthorized(device,permitted) else null
                    try{when(LgNativeRemote.run(device,checkNotNull(trust),saved?:secret,mode==1,verified,true,onRegistered={registered->
                        verified&&credentials.saveWithDispatch(device,registered,generation,permitted){
                            publish->gate.dispatch(publish)
                        }
                    },active=permitted,dispatch={enqueue->gate.dispatch(enqueue)},
                        watchRevocation={cancel->gate.watch(cancel)})){
                    LgResult.BLOCKED->"O pedido foi bloqueado."
                    LgResult.NOT_CONFIRMED->"A TV não confirmou. Aceite o aviso que aparece nela."
                    LgResult.ACTIVE_REPORTED->"Pronto! A TV diz que está ligada."
                    LgResult.OFF_REQUEST_ACKNOWLEDGED->"A TV aceitou o pedido. Olhe se ela desligou."
                    LgResult.OFF_REQUEST_UNCERTAIN->"Não sei se funcionou. Olhe a TV."
                    }}finally{saved?.fill('\u0000')}
                }
            }
            if(active.get()&&authority.generation()==generation)status=result
        }catch(e:CancellationException){throw e}catch(_:Exception){status="A TV não confirmou."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');secret.fill('\u0000');active.set(false);busy=false}}
    }
    if(checking){
        NativeTvProbePanel(vault,stopEpoch,onStopAll,authority,NativeTvBrand.LG_WEBOS,ip,fingerprint,certificatePem,3)
        OutlinedButton(onClick={onStopAll();checking=false},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Voltar ao controle da TV")}
        return
    }
    GuidedPages(page,3,{page=it},canGo=!busy&&(page!=1||tvAddressOk(NativeTvBrand.LG_WEBOS,ip))){
    when(page){
    1->TvAddressStep(NativeTvBrand.LG_WEBOS,ip,!busy){ip=it}
    2->TvCertificateStep(NativeTvBrand.LG_WEBOS,ip,fingerprint,certificatePem,!busy,{fingerprint=it},{certificatePem=it})
    else->{
    AccessibleSectionTitle("O que você quer fazer?",large=false)
    MagicGuidance("Na primeira vez, aceite o aviso na TV.",details="LG: confirme o aviso de pareamento na própria TV; certificado conferido independentemente. Chave confirmada fica cifrada no Android Keystore e vinculada ao certificado. Sem chave válida, a TV pode pedir novo pareamento. Acordar: somente TV própria com suporte previamente habilitado e MAC conferido; nenhum sucesso presumido.")
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),keyboardOptions=NumberPin,enabled=!busy, shape = MMBRControlShape)
    AdultTools("Dados extras da TV LG"){
    OutlinedTextField(key,{key=it.take(256)},label={Text("Chave LG existente (opcional)")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(mac,{mac=it.take(17)},label={Text("MAC para acordar (xx:xx:xx:xx:xx:xx)")},enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    }
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma vez: a TV é nossa")}, shape = MMBRControlShape, colors = mmbrChoiceColors())
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { Button(enabled=!busy&&consent&&pin.length==6,onClick={execute(0)}, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Ligar o aplicativo à TV")} }
            1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute(1)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Desligar a TV")} }
            2 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6&&WakePacket.build(mac)!=null,onClick={execute(2)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Acordar a TV")} }
            3 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute(3)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Esquecer esta TV")} }
            else -> Unit
        }
    }
    TextButton(onClick={onStopAll();checking=true},modifier=Modifier.heightIn(min=48.dp)){Text("Só conferir a conexão")}
    }}
    }
    if(busy)OutlinedButton(onClick={onStopAll();active.set(false);pin="";key="";consent=false;status="Cancelado. Um pedido já enviado ainda pode acontecer."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

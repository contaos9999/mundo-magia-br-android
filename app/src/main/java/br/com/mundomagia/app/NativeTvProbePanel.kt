package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Composable fun NativeTvProbePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,
    brand:NativeTvBrand=NativeTvBrand.SAMSUNG,address:String="",code:String="",certificate:String="",firstPage:Int=1){
    val scope=rememberCoroutineScope()
    var page by remember{mutableIntStateOf(firstPage)}
    var ip by remember{mutableStateOf(address)};var fingerprint by remember{mutableStateOf(code)};var certificatePem by remember{mutableStateOf(certificate)};var pin by remember{mutableStateOf("")}
    var pairingToken by remember{mutableStateOf("")};var confirmOff by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma consulta direta.") };var status by statusNotice
    val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch){active.set(false);pin="";pairingToken="";confirmOff=false}}
    DisposableEffect(Unit){onDispose{active.set(false);authority.revoke(panelGrant.getAndSet(null))}}
    GuidedPages(page,3,{page=it},canGo=!busy&&(page!=1||tvAddressOk(brand,ip))){
    when(page){
    1->TvAddressStep(brand,ip,!busy){ip=it}
    2->TvCertificateStep(brand,ip,fingerprint,certificatePem,!busy,{fingerprint=it},{certificatePem=it})
    else->{
    AccessibleSectionTitle(if(brand==NativeTvBrand.SAMSUNG)"O que você quer fazer?" else "Conferir a conexão",large=false)
    MagicGuidance("Chame um adulto para o PIN.",details="Conversa direta com a TV, sem Home Assistant. Samsung: leitura de estado e desligamento experimental com chave já autorizada. LG e TV com Google: aqui só a conexão segura é conferida, sem comando.")
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},singleLine=true,modifier=Modifier.fillMaxWidth(),visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),keyboardOptions=NumberPin,enabled=!busy, shape = MMBRControlShape)
    Button(enabled=!busy&&pin.length==6,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),onClick={
        val target=NativeTvEndpoint.parse(brand,ip,fingerprint)?:run{status="Confira o número da TV e o código dela.";return@Button}
                val trust=PinnedTvTrust.parse(target,certificatePem)?:run{status="O documento da TV não combinou. Nada foi enviado.";return@Button}
        val pass=pin.toCharArray();pin="";busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;sessionEpoch=generation;active.set(true)
        val access=ProtectedScope.TV_READ
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,"read")
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
            val result=withContext(Dispatchers.IO){NativeTvProbe.probeAuthorized(target,trust,authority,issued,security){active.get()}}
            if(active.get()&&authority.generation()==generation)status=when(result){NativeTvObservation.ON->"A TV diz que está ligada.";NativeTvObservation.OFF->"A TV diz que está desligada.";NativeTvObservation.STANDBY->"A TV diz que está descansando.";NativeTvObservation.TLS_ONLY->"É a nossa TV. Isto ainda não comprova o controle.";NativeTvObservation.UNKNOWN->"A TV respondeu, mas não disse como está.";NativeTvObservation.UNAVAILABLE->"A TV não respondeu ou o PIN não foi aceito."}
        }catch(e:CancellationException){throw e}catch(_:Exception){status="A TV não confirmou."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');active.set(false);busy=false}}
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text(if(brand==NativeTvBrand.SAMSUNG)"Ver se está ligada" else "Conferir a conexão")}
    if(brand==NativeTvBrand.SAMSUNG){
        MagicGuidance("Para desligar, a TV pede uma chave.",details="Samsung: desligamento direto experimental por token previamente autorizado; não usa alternância de energia. Sem wake ou pareamento neste incremento.")
        OutlinedTextField(pairingToken,{pairingToken=it.filter{c->c in '0'..'9'}.take(64)},label={Text("Chave da TV Samsung (não fica guardada)")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        OutlinedButton(enabled=!busy&&pairingToken.isNotBlank()&&pin.length==6,onClick={confirmOff=true}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Desligar a TV")}
        if(confirmOff)MagicConfirmDialog(onDismissRequest={confirmOff=false},title={Text("Desligar a nossa TV?")},text={Text("Alguém pode estar assistindo. O pedido é enviado uma vez só; olhe a TV para confirmar.")},
            confirmButton={Button(onClick={
                confirmOff=false
                val target=NativeTvEndpoint.parse(brand,ip,fingerprint)?:run{status="Confira o número da TV e o código dela.";return@Button}
                val trust=PinnedTvTrust.parse(target,certificatePem)?:run{status="O documento da TV não combinou. Nada foi enviado.";return@Button}
                val pass=pin.toCharArray();val secret=pairingToken.toCharArray();pin="";pairingToken="";busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;sessionEpoch=generation;active.set(true)
                val access=ProtectedScope.TV_POWER
                val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,"off")
                scope.launch{
                var grant:ProtectedSessionAuthority.Grant?=null
                try{
                    val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                    val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
                    val permitted={active.get()&&authority.decisionForContext(issued,access,bound,security)==PolicyDecision.ALLOW}
                    val result=withContext(Dispatchers.IO){SamsungRemote.off(target,trust,secret,verified,true,permitted,
                        dispatch={send->authority.dispatchForContext(issued,access,bound,security,send)},
                        watchRevocation={cancel->authority.watchForContext(issued,access,bound,security,cancel)})}
                    if(active.get()&&authority.generation()==generation)status=when(result){SamsungCommandResult.BLOCKED->"O pedido foi bloqueado.";SamsungCommandResult.NOT_SENT->"O pedido não foi enviado.";SamsungCommandResult.SENT_UNCONFIRMED->"Não sei se funcionou. Olhe a TV.";SamsungCommandResult.OFF_REPORTED->"A TV diz que desligou. Olhe para confirmar."}
                }catch(e:CancellationException){throw e}catch(_:Exception){status="A TV não confirmou."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');secret.fill('\u0000');active.set(false);busy=false}}
            }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Autorizar uma vez")}},dismissButton={TextButton(onClick={confirmOff=false}){Text("Cancelar")}})
    }
    }}
    }
    if(busy)OutlinedButton(onClick={active.set(false);authority.revoke(panelGrant.getAndSet(null));pairingToken="";pin="";confirmOff=false;status="Cancelado. Um pedido já enviado ainda pode acontecer."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

package br.com.mundomagia.app
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

@Composable fun NativeTvProbePanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope()
    var brand by remember{mutableStateOf(NativeTvBrand.SAMSUNG)}
    var ip by remember{mutableStateOf("")};var fingerprint by remember{mutableStateOf("")};var certificatePem by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var pairingToken by remember{mutableStateOf("")};var confirmOff by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("Nenhuma consulta direta.") };var status by statusNotice
    val active=remember{AtomicBoolean(false)}
    val panelGrant=remember{AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch){active.set(false);pin="";pairingToken="";confirmOff=false}}
    DisposableEffect(Unit){onDispose{active.set(false);authority.revoke(panelGrant.getAndSet(null))}}
    AccessibleSectionTitle("Diagnóstico direto de Smart TV",large=true)
    Text("Sem Home Assistant nesta consulta. Samsung: leitura de estado e desligamento experimental por token já pareado. LG e Android TV: somente confirmação de transporte TLS; pareamento e comandos ainda não disponíveis. O certificado precisa ser conferido por canal independente.")
    MMBROptionGrid((NativeTvBrand.entries).toList()) { v ->
        FilterChip(selected=brand==v,enabled=!busy,onClick={brand=v;fingerprint="";certificatePem="";pairingToken=""},label={Text(when(v){NativeTvBrand.SAMSUNG->"Samsung";NativeTvBrand.LG_WEBOS->"LG webOS";NativeTvBrand.ANDROID_TV->"Android / Google TV"})}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    MMBRSectionCard("Conexão e certificado") {
    OutlinedTextField(ip,{ip=it.take(15)},label={Text("IPv4 privado da TV")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(fingerprint,{fingerprint=it.take(64)},label={Text("SHA-256 certificado conferido")},enabled=!busy, shape = MMBRControlShape)
    OutlinedTextField(certificatePem,{certificatePem=it.take(8192)},label={Text("Certificado público PEM conferido")},enabled=!busy,maxLines=4, shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
    }
    Button(enabled=!busy,onClick={
        val target=NativeTvEndpoint.parse(brand,ip,fingerprint)?:run{status="Endereço ou certificado inválido.";return@Button}
                val trust=PinnedTvTrust.parse(target,certificatePem)?:run{status="Certificado PEM não corresponde ao SHA-256 conferido.";return@Button}
        val pass=pin.toCharArray();pin="";busy=true;onStopAll();val security=authority.securityContext();val generation=security.generation;sessionEpoch=generation;active.set(true)
        val access=ProtectedScope.TV_READ
        val bound=protectedActionTarget(target.brand.name,target.ip,target.fingerprint,"read")
        scope.launch{
        var grant:ProtectedSessionAuthority.Grant?=null
        try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            val issued=authority.issue(generation,access,bound,verified,active.get());grant=issued;panelGrant.set(issued)
            val result=withContext(Dispatchers.IO){NativeTvProbe.probeAuthorized(target,trust,authority,issued,security){active.get()}}
            if(active.get()&&authority.generation()==generation)status=when(result){NativeTvObservation.ON->"API informa ligado.";NativeTvObservation.OFF->"API informa desligado.";NativeTvObservation.STANDBY->"API informa espera.";NativeTvObservation.TLS_ONLY->"TLS com certificado conferido; sem confirmação de controle.";NativeTvObservation.UNKNOWN->"Resposta sem estado confiável.";NativeTvObservation.UNAVAILABLE->"Consulta indisponível ou não autorizada."}
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Consulta não confirmada."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');active.set(false);busy=false}}
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Consultar diretamente, sem comando")}
    if(brand==NativeTvBrand.SAMSUNG){
        Text("Samsung: desligamento direto experimental por token previamente autorizado; não usa alternância de energia. Sem wake ou pareamento neste incremento.")
        OutlinedTextField(pairingToken,{pairingToken=it.filter{c->c in '0'..'9'}.take(64)},label={Text("Token Samsung existente (não salvo)")},visualTransformation=androidx.compose.ui.text.input.PasswordVisualTransformation(),enabled=!busy, shape = MMBRControlShape)
        OutlinedButton(enabled=!busy&&pairingToken.isNotBlank()&&pin.length==6,onClick={confirmOff=true}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Solicitar desligamento direto")}
        if(confirmOff)AlertDialog(onDismissRequest={confirmOff=false},title={Text("Confirmar desligamento da TV própria")},text={Text("Envia no máximo uma tecla de desligamento. O estado pode permanecer incerto.")},
            confirmButton={Button(onClick={
                confirmOff=false
                val target=NativeTvEndpoint.parse(brand,ip,fingerprint)?:run{status="Endereço ou certificado inválido.";return@Button}
                val trust=PinnedTvTrust.parse(target,certificatePem)?:run{status="Certificado PEM não corresponde ao SHA-256 conferido.";return@Button}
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
                    if(active.get()&&authority.generation()==generation)status=when(result){SamsungCommandResult.BLOCKED->"Operação bloqueada.";SamsungCommandResult.NOT_SENT->"Comando não enviado.";SamsungCommandResult.SENT_UNCONFIRMED->"Envio incerto; confira a TV. Sem repetição.";SamsungCommandResult.OFF_REPORTED->"API informa desligado; confira o equipamento."}
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Operação não confirmada."}finally{authority.revoke(grant);panelGrant.compareAndSet(grant,null);pass.fill('\u0000');secret.fill('\u0000');active.set(false);busy=false}}
            }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Autorizar uma vez")}},dismissButton={TextButton(onClick={confirmOff=false}){Text("Cancelar")}})
    }
    OutlinedButton(onClick={active.set(false);authority.revoke(panelGrant.getAndSet(null));pairingToken="";pin="";confirmOff=false;status="Operação interrompida; mensagem já aceita pelo transporte pode ter efeito."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar consulta")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status !in setOf("Endereço ou certificado inválido.","Certificado PEM não corresponde ao SHA-256 conferido.","Operação bloqueada.","Comando não enviado."))
}

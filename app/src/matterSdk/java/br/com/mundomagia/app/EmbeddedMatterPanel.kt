package br.com.mundomagia.app

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.MatterProvisioningInput
import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.protectedActionTarget
import matter.onboardingpayload.OnboardingPayloadParser
import br.com.mundomagia.domain.ProtectedSessionAuthority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun EmbeddedMatterPanel(
    authority: ProtectedSessionAuthority,
    stopEpoch: Int,
    stopAll: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val owner = LocalDeviceOwner.current
    var busy by remember { mutableStateOf(false) }
    val qrText=remember{SecretText()};var qr by qrText
    var consented by remember{mutableStateOf<List<String>?>(null)}
    var pairingMode by remember{mutableStateOf("rede")}
    var wifiSsid by remember{mutableStateOf("")}
    val wifiPasswordText=remember{SecretText()};var wifiPassword by wifiPasswordText
    val datasetText=remember{SecretText()};var datasetHex by datasetText
    // The consent is for exactly what was typed: any edit ends it.
    fun typed()=listOf(qr,wifiSsid,wifiPassword,datasetHex)
    val pairConsent=consented!=null&&consented==typed()
    val statusNotice=remember{NoticeState("Fabric local ainda não aberta nesta sessão.")};var status by statusNotice
    var found by remember { mutableStateOf<List<EmbeddedMatterFabric.Advertisement>>(emptyList()) }
    var scanGeneration by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(stopEpoch){if(scanGeneration!=stopEpoch)found=emptyList()}
    LaunchedEffect(stopEpoch) { qr="";consented=null;wifiSsid="";wifiPassword="";datasetHex="" }
    val blePermissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        consented=null
        status="Confira as permissões e autorize novamente; nenhum pareamento iniciado."
    }

    AccessibleSectionTitle("Matter no Android")
    Button(enabled = !busy, onClick = {
        busy = true
        stopAll()
        val security = authority.securityContext()
        val generation = security.generation
        val access = ProtectedScope.MATTER_FABRIC
        val target = "local-fabric"
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val issued = authority.issue(generation, access, target,explicit = true)
                grant = issued
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val permitted = { gate.allowed() }
                val reference = withContext(Dispatchers.IO) {
                    if(EmbeddedMatterFabric.prepare(context,permitted))EmbeddedMatterFabric.sceneFabricReference(permitted) else null
                }
                if (authority.generation() == generation) {
                    status = if (reference!=null) "Fabric própria aberta. Referência para cenas: "+reference
                    else "Fabric indisponível ou autorização recusada."
                }
            } finally {
                authority.revoke(grant)
                busy = false
            }
        }
    }) { Text("Preparar fabric local") }
    Button(enabled=!busy,onClick={
        busy=true;found=emptyList();stopAll()
        val security=authority.securityContext();val generation=security.generation;scanGeneration=generation
        val access=ProtectedScope.MATTER_DISCOVER
        val target="local-matter-discovery"
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val issued=authority.issue(generation,access,target,true);grant=issued
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val permitted={gate.allowed()}
                val rows=withContext(Dispatchers.IO){EmbeddedMatterFabric.discover(context,permitted)}
                if(authority.generation()==generation){
                    found=rows.orEmpty()
                    status=if(rows==null)"Descoberta indisponível ou revogada. Use Wi-Fi sem VPN."
                        else "Anúncios Matter recebidos: "+rows.size+". Não confirmam identidade nem pareamento."
                }
            }finally{authority.revoke(grant);busy=false}
        }
    }){Text("Buscar dispositivos Matter em modo de pareamento")}
    MMBROptionGrid(found.toList()) { row -> Text("Discriminador "+row.discriminator+" · fabricante "+row.vendor+" · produto "+row.product) }
    SecretField(qrText,"Código QR Matter (MT:...)",256,!busy)
    Button(enabled=!busy&&qr.startsWith("MT:"),onClick={
        val code=qr
        qr="";busy=true;stopAll()
        val security=authority.securityContext();val generation=security.generation
        val access=ProtectedScope.MATTER_TRUST_REVIEW
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val ids=runCatching{
                    val payload=OnboardingPayloadParser().parseQrCode(code)
                    payload.vendorId to payload.productId
                }.getOrNull()
                if(ids==null){status="Código QR inválido.";return@launch}
                val target=protectedActionTarget("matter-trust",ids.first.toString(),ids.second.toString())
                grant=authority.issue(generation,access,target,true)
                val issued=grant
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val allowed={gate.allowed()}
                val evidence=withContext(Dispatchers.IO){MatterProductionTrust.load(context,ids.first,ids.second,allowed)}
                if(allowed())status=if(evidence==null)"Confiança de produção inconclusiva. Nenhum pareamento realizado."
                    else "Cadeias diretas revisadas: "+evidence.chainCount+". Atestação e pareamento nativos ainda não homologados."
            }finally{authority.revoke(grant);busy=false}
        }
    }){Text("Revisar confiança de produção")}
    MagicGuidance("Pareamento experimental: escolha um único transporte. Bluetooth deve estar ativo; Thread exige um Border Router acessível. Não há fallback ou repetição automática.")
    MMBROptionGrid(listOf("rede","wifi","thread")) { mode ->
        Button(enabled=!busy&&pairingMode!=mode,onClick={
            pairingMode=mode;consented=null;wifiSsid="";wifiPassword="";datasetHex=""
        }){Text(when(mode){"rede"->"Dispositivo já na rede";"wifi"->"BLE + Wi-Fi";else->"BLE + Thread"})}
    }
    if(pairingMode=="wifi"){
        OutlinedTextField(wifiSsid,{wifiSsid=it.take(32);consented=null},label={Text("SSID Wi-Fi (ASCII)")},enabled=!busy,singleLine=true)
        SecretField(wifiPasswordText,"Senha Wi-Fi (ASCII; vazia para rede aberta)",63,!busy)
    }else if(pairingMode=="thread"){
        SecretField(datasetText,"Dataset Thread ativo (hexadecimal)",508,!busy)
    }
    if(pairingMode!="rede"&&!NativeMatterBleLink.hasPermissions(context)){
        Button(enabled=!busy,onClick={
            consented=null
            blePermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))
        }){Text("Autorizar Bluetooth")}
    }
    Checkbox(checked=pairConsent,onCheckedChange={consented=if(it)typed() else null},enabled=!busy)
    Text("Autorizo este único pareamento na fabric local e, se escolhido, o envio das credenciais de rede ao equipamento autenticado.")
    Button(enabled=!busy&&pairConsent&&qr.startsWith("MT:"),onClick={
        val code=qr;val mode=pairingMode;val ssid=wifiSsid
        val wifi=wifiPassword.toCharArray()
        val dataset=if(mode=="thread"&&datasetHex.length%2==0&&datasetHex.matches(Regex("[0-9a-fA-F]{2,508}")))
            ByteArray(datasetHex.length/2){i->datasetHex.substring(2*i,2*i+2).toInt(16).toByte()} else ByteArray(0)
        val askedDataset=datasetHex
        qr="";wifiSsid="";wifiPassword="";datasetHex="";consented=null;busy=true
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val answer=owner.confirm("Parear uma lâmpada")
                // Nothing was used yet: what was read and typed stays for the next try.
                if(answer!=DeviceOwnerAnswer.CONFIRMED){qr=code;wifiSsid=ssid;wifiPassword=String(wifi);datasetHex=askedDataset;consented=typed();status=answer.message;return@launch}
                stopAll()
                val security=authority.securityContext();val generation=security.generation
                val access=ProtectedScope.MATTER_PAIR
                val target=protectedActionTarget("matter-pair",code,mode,ssid)
                if((mode=="wifi"&&!MatterProvisioningInput.wifi(ssid,wifi))||
                    (mode=="thread"&&!MatterProvisioningInput.thread(dataset))||
                    (mode!="rede"&&!NativeMatterBleLink.available(context))){
                    status="Credenciais ou Bluetooth indisponíveis; pareamento não iniciado.";return@launch
                }
                grant=authority.issue(generation,access,target,true,deviceVerified=true)
                val issued=grant
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val allowed={gate.allowed()}
                val result=withContext(Dispatchers.IO){
                    when(mode){
                        "wifi"->EmbeddedMatterFabric.pairBleWifi(context,code,ssid,wifi,allowed)
                        "thread"->EmbeddedMatterFabric.pairBleThread(context,code,dataset,allowed)
                        else->EmbeddedMatterFabric.pairOnNetwork(context,code,allowed)
                    }
                }
                if(allowed())status=when(result){
                    EmbeddedMatterFabric.PairOutcome.DENIED->"Pareamento não iniciado; confiança, rede ou autorização indisponível."
                    EmbeddedMatterFabric.PairOutcome.CONFIRMED->"Pareamento confirmado pelo SDK e registro local; valide o equipamento fisicamente."
                    EmbeddedMatterFabric.PairOutcome.REMOTE_STATE_UNCERTAIN->"Estado remoto incerto. Nova tentativa bloqueada; não assuma que o equipamento foi removido."
                }
            }finally{authority.revoke(grant);wifi.fill('\u0000');dataset.fill(0);busy=false}
        }
    }){Text("Parear uma vez (experimental)")}
    var selectedNode by remember{mutableStateOf("")}
    var endpointText by remember{mutableStateOf("1")}
    var levelText by remember{mutableStateOf("127")}
    var listed by remember{mutableStateOf<List<br.com.mundomagia.domain.MatterPairingRegistry.Node>>(emptyList())}
    fun lightOperation(action:NativeMatterLight.Action?){
        val node=selectedNode.toLongOrNull()
        val ep=endpointText.toIntOrNull()
        val desired=if(action==NativeMatterLight.Action.LEVEL)levelText.toIntOrNull() else null
        if(action!=null&&(node==null||ep==null||(action==NativeMatterLight.Action.LEVEL&&desired !in 1..254)))return
        busy=true;stopAll()
        val security=authority.securityContext();val generation=security.generation
        val access=if(action==null||action==NativeMatterLight.Action.READ)ProtectedScope.MATTER_READ else ProtectedScope.MATTER_LIGHT
        val target=protectedActionTarget("native-matter",node?.toString().orEmpty(),ep?.toString().orEmpty(),action?.name.orEmpty(),desired?.toString().orEmpty())
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                grant=authority.issue(generation,access,target,true)
                val issued=grant
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val allowed={gate.allowed()}
                if(action==null){
                    val rows=withContext(Dispatchers.IO){EmbeddedMatterFabric.knownNodes(context,allowed)}
                    if(allowed()){listed=rows.orEmpty();status=if(rows==null)"Registro indisponível." else "Dispositivos registrados: "+rows.size}
                }else{
                    val result=withContext(Dispatchers.IO){EmbeddedMatterFabric.light(context,checkNotNull(node),checkNotNull(ep),action,desired,allowed)}
                    if(allowed())status=when(result.state){
                        NativeMatterLight.State.DENIED->"Operação bloqueada."
                        NativeMatterLight.State.UNAVAILABLE->"Estado indisponível."
                        NativeMatterLight.State.REPORTED->"Estado reportado: "+result.on
                        NativeMatterLight.State.ACKNOWLEDGED->"Comando aceito e estado relido: "+result.on+(result.level?.let{" · nível "+it}?:"")
                        NativeMatterLight.State.UNCERTAIN->"Resultado remoto não confirmado. Não repetir automaticamente."
                    }
                }
            }finally{authority.revoke(grant);busy=false}
        }
    }
    Button(enabled=!busy,onClick={lightOperation(null)}){Text("Listar dispositivos da fabric")}
    MMBROptionGrid(listed.toList()) { node -> Button(enabled=!busy,onClick={selectedNode=node.id.toString()}){Text("Nó "+node.id+" · VID "+node.vendor+" · PID "+node.product)} }
    OutlinedTextField(selectedNode,{selectedNode=it.filter{c->c in '0'..'9'}.take(19)},label={Text("Nó registrado")},enabled=!busy)
    OutlinedTextField(endpointText,{endpointText=it.filter{c->c in '0'..'9'}.take(5)},label={Text("Endpoint de iluminação")},enabled=!busy)
    OutlinedTextField(levelText,{levelText=it.filter{c->c in '0'..'9'}.take(3)},label={Text("Nível (1 a 254)")},enabled=!busy)
    val canControl=!busy&&selectedNode.toLongOrNull()?.let{it>0}==true&&endpointText.toIntOrNull() in 1..65534
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.READ)}){Text("Consultar luz")} }
            1 -> { Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.ON)}){Text("Ligar luz")} }
            2 -> { Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.OFF)}){Text("Desligar luz")} }
            3 -> { Button(enabled=canControl&&levelText.toIntOrNull() in 1..254,onClick={lightOperation(NativeMatterLight.Action.LEVEL)}){Text("Ajustar intensidade")} }
            else -> Unit
        }
    }
    var removalConsent by remember{mutableStateOf(false)}
    LaunchedEffect(stopEpoch){removalConsent=false;listed=emptyList();selectedNode=""}
    Checkbox(checked=removalConsent,onCheckedChange={removalConsent=it},enabled=!busy)
    Text("Autorizo remover somente a fabric Mundo Magia deste nó, inclusive em caso de pareamento pendente.")
    Button(enabled=!busy&&removalConsent&&selectedNode.toLongOrNull()?.let{it>0}==true,onClick={
        val id=checkNotNull(selectedNode.toLongOrNull())
        removalConsent=false;busy=true
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val answer=owner.confirm("Tirar uma lâmpada")
                if(answer!=DeviceOwnerAnswer.CONFIRMED){removalConsent=true;status=answer.message;return@launch}
                stopAll()
                val security=authority.securityContext();val generation=security.generation;val access=ProtectedScope.MATTER_REMOVE
                val target=protectedActionTarget("matter-remove",id.toString())
                grant=authority.issue(generation,access,target,true,deviceVerified=true)
                val issued=grant
                val gate=VersionedOperationGate(authority,issued,security,access,target)
                if(!gate.begin()){status="Autorização recusada.";return@launch}
                val allowed={gate.allowed()}
                val result=withContext(Dispatchers.IO){EmbeddedMatterFabric.remove(context,id,allowed)}
                if(allowed())status=when(result){
                    EmbeddedMatterFabric.PairOutcome.DENIED->"Remoção não autorizada ou nó desconhecido."
                    EmbeddedMatterFabric.PairOutcome.CONFIRMED->"Remoção da fabric confirmada pelo SDK; registro local atualizado."
                    EmbeddedMatterFabric.PairOutcome.REMOTE_STATE_UNCERTAIN->"Remoção não confirmada. Registro bloqueado; não presuma remoção física."
                }
            }finally{authority.revoke(grant);busy=false}
        }
    }){Text("Remover dispositivo da fabric")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

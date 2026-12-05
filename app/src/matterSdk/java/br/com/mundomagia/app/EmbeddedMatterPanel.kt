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
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    vault: ParentPinVault,
    authority: ProtectedSessionAuthority,
    stopEpoch: Int,
    stopAll: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var qr by remember { mutableStateOf("") }
    var pairConsent by remember{mutableStateOf(false)}
    var pairingMode by remember{mutableStateOf("rede")}
    var wifiSsid by remember{mutableStateOf("")}
    var wifiPassword by remember{mutableStateOf("")}
    var datasetHex by remember{mutableStateOf("")}
    var status by remember { mutableStateOf("Fabric local ainda não aberta nesta sessão.") }
    var found by remember { mutableStateOf<List<EmbeddedMatterFabric.Advertisement>>(emptyList()) }
    var scanGeneration by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(stopEpoch){if(scanGeneration!=stopEpoch)found=emptyList()}
    LaunchedEffect(stopEpoch) { pin = "";qr="";pairConsent=false;wifiSsid="";wifiPassword="";datasetHex="" }
    val blePermissions=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){
        pairConsent=false
        status="Confira as permissões e autorize novamente; nenhum pareamento iniciado."
    }

    AccessibleSectionTitle("Matter no Android")
    OutlinedTextField(
        pin, { pin = it.filter { character -> character in '0'..'9' }.take(6) },
        label = { Text("PIN do responsável") },
        enabled = !busy,
        visualTransformation = PasswordVisualTransformation(),
    )
    Button(enabled = !busy && pin.length == 6, onClick = {
        val pass = pin.toCharArray()
        pin = ""
        busy = true
        stopAll()
        val generation = authority.generation()
        val access = ProtectedScope.MATTER_FABRIC
        val target = "local-fabric"
        scope.launch {
            var grant: ProtectedSessionAuthority.Grant? = null
            try {
                val verified = withContext(Dispatchers.IO) { vault.verify(pass) }
                val issued = authority.issue(generation, access, target, verified, explicit = true)
                grant = issued
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val permitted = { authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW }
                val reference = withContext(Dispatchers.IO) {
                    if(EmbeddedMatterFabric.prepare(context,permitted))EmbeddedMatterFabric.sceneFabricReference(permitted) else null
                }
                if (authority.generation() == generation) {
                    status = if (reference!=null) "Fabric própria aberta. Referência para cenas: "+reference
                    else "Fabric indisponível ou autorização recusada."
                }
            } finally {
                authority.revoke(grant)
                pass.fill('\u0000')
                busy = false
            }
        }
    }) { Text("Preparar fabric local") }
    Button(enabled=!busy&&pin.length==6,onClick={
        val pass=pin.toCharArray()
        pin="";busy=true;found=emptyList();stopAll()
        val generation=authority.generation();scanGeneration=generation
        val access=ProtectedScope.MATTER_DISCOVER
        val target="local-matter-discovery"
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                val issued=authority.issue(generation,access,target,verified,true);grant=issued
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val permitted={authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW}
                val rows=withContext(Dispatchers.IO){EmbeddedMatterFabric.discover(context,permitted)}
                if(authority.generation()==generation){
                    found=rows.orEmpty()
                    status=if(rows==null)"Descoberta indisponível ou revogada. Use Wi-Fi sem VPN."
                        else "Anúncios Matter recebidos: "+rows.size+". Não confirmam identidade nem pareamento."
                }
            }finally{authority.revoke(grant);pass.fill('\u0000');busy=false}
        }
    }){Text("Buscar dispositivos Matter em modo de pareamento")}
    for(row in found)Text("Discriminador "+row.discriminator+" · fabricante "+row.vendor+" · produto "+row.product)
    OutlinedTextField(qr,{qr=it.take(256);pairConsent=false},label={Text("Código QR Matter (MT:...)")},enabled=!busy,
        singleLine=true,visualTransformation=PasswordVisualTransformation())
    Button(enabled=!busy&&pin.length==6&&qr.startsWith("MT:"),onClick={
        val code=qr
        val pass=pin.toCharArray()
        qr="";pin="";busy=true;stopAll()
        val generation=authority.generation()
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
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                grant=authority.issue(generation,access,target,verified,true)
                val issued=grant
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val allowed={authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW}
                val evidence=withContext(Dispatchers.IO){MatterProductionTrust.load(context,ids.first,ids.second,allowed)}
                if(allowed())status=if(evidence==null)"Confiança de produção inconclusiva. Nenhum pareamento realizado."
                    else "Cadeias diretas revisadas: "+evidence.chainCount+". Atestação e pareamento nativos ainda não homologados."
            }finally{authority.revoke(grant);pass.fill('\u0000');busy=false}
        }
    }){Text("Revisar confiança de produção")}
    Text("Pareamento experimental: escolha um único transporte. Bluetooth deve estar ativo; Thread exige um Border Router acessível. Não há fallback ou repetição automática.")
    for(mode in listOf("rede","wifi","thread")){
        Button(enabled=!busy&&pairingMode!=mode,onClick={
            pairingMode=mode;pairConsent=false;wifiSsid="";wifiPassword="";datasetHex=""
        }){Text(when(mode){"rede"->"Dispositivo já na rede";"wifi"->"BLE + Wi-Fi";else->"BLE + Thread"})}
    }
    if(pairingMode=="wifi"){
        OutlinedTextField(wifiSsid,{wifiSsid=it.take(32);pairConsent=false},label={Text("SSID Wi-Fi (ASCII)")},enabled=!busy,singleLine=true)
        OutlinedTextField(wifiPassword,{wifiPassword=it.take(63);pairConsent=false},label={Text("Senha Wi-Fi (ASCII; vazia para rede aberta)")},enabled=!busy,
            singleLine=true,visualTransformation=PasswordVisualTransformation())
    }else if(pairingMode=="thread"){
        OutlinedTextField(datasetHex,{datasetHex=it.take(508);pairConsent=false},label={Text("Dataset Thread ativo (hexadecimal)")},enabled=!busy,
            singleLine=true,visualTransformation=PasswordVisualTransformation())
    }
    if(pairingMode!="rede"&&!NativeMatterBleLink.hasPermissions(context)){
        Button(enabled=!busy,onClick={
            pairConsent=false
            blePermissions.launch(arrayOf(Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT))
        }){Text("Autorizar Bluetooth")}
    }
    Checkbox(checked=pairConsent,onCheckedChange={pairConsent=it},enabled=!busy)
    Text("Autorizo este único pareamento na fabric local e, se escolhido, o envio das credenciais de rede ao equipamento autenticado.")
    Button(enabled=!busy&&pairConsent&&pin.length==6&&qr.startsWith("MT:"),onClick={
        val code=qr;val pass=pin.toCharArray();val mode=pairingMode;val ssid=wifiSsid
        val wifi=wifiPassword.toCharArray()
        val dataset=if(mode=="thread"&&datasetHex.length%2==0&&datasetHex.matches(Regex("[0-9a-fA-F]{2,508}")))
            ByteArray(datasetHex.length/2){i->datasetHex.substring(2*i,2*i+2).toInt(16).toByte()} else ByteArray(0)
        qr="";pin="";wifiSsid="";wifiPassword="";datasetHex="";pairConsent=false;busy=true;stopAll()
        val generation=authority.generation()
        val access=ProtectedScope.MATTER_PAIR
        val target=protectedActionTarget("matter-pair",code,mode,ssid)
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                if((mode=="wifi"&&!MatterProvisioningInput.wifi(ssid,wifi))||
                    (mode=="thread"&&!MatterProvisioningInput.thread(dataset))||
                    (mode!="rede"&&!NativeMatterBleLink.available(context))){
                    status="Credenciais ou Bluetooth indisponíveis; pareamento não iniciado.";return@launch
                }
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                grant=authority.issue(generation,access,target,verified,true)
                val issued=grant
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val allowed={authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW}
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
            }finally{authority.revoke(grant);pass.fill('\u0000');wifi.fill('\u0000');dataset.fill(0);busy=false}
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
        val pass=pin.toCharArray();pin="";busy=true;stopAll()
        val generation=authority.generation()
        val access=if(action==null||action==NativeMatterLight.Action.READ)ProtectedScope.MATTER_READ else ProtectedScope.MATTER_LIGHT
        val target=protectedActionTarget("native-matter",node?.toString().orEmpty(),ep?.toString().orEmpty(),action?.name.orEmpty(),desired?.toString().orEmpty())
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                grant=authority.issue(generation,access,target,verified,true)
                val issued=grant
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val allowed={authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW}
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
            }finally{authority.revoke(grant);pass.fill('\u0000');busy=false}
        }
    }
    Button(enabled=!busy&&pin.length==6,onClick={lightOperation(null)}){Text("Listar dispositivos da fabric")}
    for(node in listed)Button(enabled=!busy,onClick={selectedNode=node.id.toString()}){Text("Nó "+node.id+" · VID "+node.vendor+" · PID "+node.product)}
    OutlinedTextField(selectedNode,{selectedNode=it.filter{c->c in '0'..'9'}.take(19)},label={Text("Nó registrado")},enabled=!busy)
    OutlinedTextField(endpointText,{endpointText=it.filter{c->c in '0'..'9'}.take(5)},label={Text("Endpoint de iluminação")},enabled=!busy)
    OutlinedTextField(levelText,{levelText=it.filter{c->c in '0'..'9'}.take(3)},label={Text("Nível (1 a 254)")},enabled=!busy)
    val canControl=!busy&&pin.length==6&&selectedNode.toLongOrNull()?.let{it>0}==true&&endpointText.toIntOrNull() in 1..65534
    Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.READ)}){Text("Consultar luz")}
    Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.ON)}){Text("Ligar luz")}
    Button(enabled=canControl,onClick={lightOperation(NativeMatterLight.Action.OFF)}){Text("Desligar luz")}
    Button(enabled=canControl&&levelText.toIntOrNull() in 1..254,onClick={lightOperation(NativeMatterLight.Action.LEVEL)}){Text("Ajustar intensidade")}
    var removalConsent by remember{mutableStateOf(false)}
    LaunchedEffect(stopEpoch){removalConsent=false;listed=emptyList();selectedNode=""}
    Checkbox(checked=removalConsent,onCheckedChange={removalConsent=it},enabled=!busy)
    Text("Autorizo remover somente a fabric Mundo Magia deste nó, inclusive em caso de pareamento pendente.")
    Button(enabled=!busy&&removalConsent&&pin.length==6&&selectedNode.toLongOrNull()?.let{it>0}==true,onClick={
        val id=checkNotNull(selectedNode.toLongOrNull())
        val pass=pin.toCharArray()
        pin="";removalConsent=false;busy=true;stopAll()
        val generation=authority.generation();val access=ProtectedScope.MATTER_REMOVE
        val target=protectedActionTarget("matter-remove",id.toString())
        scope.launch{
            var grant:ProtectedSessionAuthority.Grant?=null
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                grant=authority.issue(generation,access,target,verified,true)
                val issued=grant
                val security=authority.securityContext()
                if(!authority.beginOnceForContext(issued,access,target,security)){status="Autorização recusada.";return@launch}
                val allowed={authority.decisionForContext(issued,access,target,security)==br.com.mundomagia.domain.PolicyDecision.ALLOW}
                val result=withContext(Dispatchers.IO){EmbeddedMatterFabric.remove(context,id,allowed)}
                if(allowed())status=when(result){
                    EmbeddedMatterFabric.PairOutcome.DENIED->"Remoção não autorizada ou nó desconhecido."
                    EmbeddedMatterFabric.PairOutcome.CONFIRMED->"Remoção da fabric confirmada pelo SDK; registro local atualizado."
                    EmbeddedMatterFabric.PairOutcome.REMOTE_STATE_UNCERTAIN->"Remoção não confirmada. Registro bloqueado; não presuma remoção física."
                }
            }finally{authority.revoke(grant);pass.fill('\u0000');busy=false}
        }
    }){Text("Remover dispositivo da fabric")}
    Text(status)
}

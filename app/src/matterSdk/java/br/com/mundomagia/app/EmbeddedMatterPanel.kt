package br.com.mundomagia.app

import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    var status by remember { mutableStateOf("Fabric local ainda não aberta nesta sessão.") }
    var found by remember { mutableStateOf<List<EmbeddedMatterFabric.Advertisement>>(emptyList()) }
    var scanGeneration by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(stopEpoch){if(scanGeneration!=stopEpoch)found=emptyList()}
    LaunchedEffect(stopEpoch) { pin = "";qr="" }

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
                val permitted = { authority.allows(issued, access, target) }
                val ready = withContext(Dispatchers.IO) { EmbeddedMatterFabric.prepare(context, permitted) }
                if (authority.generation() == generation) {
                    status = if (ready) "Fabric própria aberta. Pareamento ainda indisponível."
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
                val permitted={authority.allows(issued,access,target)}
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
    OutlinedTextField(qr,{qr=it.take(256)},label={Text("Código QR Matter (MT:...)")},enabled=!busy,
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
                if(!authority.beginOnce(issued,access,target)){status="Autorização recusada.";return@launch}
                val allowed={authority.allows(issued,access,target)}
                val evidence=withContext(Dispatchers.IO){MatterProductionTrust.load(context,ids.first,ids.second,allowed)}
                if(allowed())status=if(evidence==null)"Confiança de produção inconclusiva. Nenhum pareamento realizado."
                    else "Cadeias diretas revisadas: "+evidence.chainCount+". Atestação e pareamento nativos ainda não homologados."
            }finally{authority.revoke(grant);pass.fill('\u0000');busy=false}
        }
    }){Text("Revisar confiança de produção")}
    Text(status)
}

package br.com.mundomagia.app
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.Proxy
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.*
import br.com.mundomagia.domain.*

internal fun matterOperationTarget(origin:String,id:String?,op:String,action:String?,level:Int?):String =
    protectedActionTarget(checkNotNull(PrivateRoomClient.endpoint(origin)).toString(),id.orEmpty(),op,action.orEmpty(),level?.toString().orEmpty())

/** The independent Matter controller receives only the operation and endpoint authorized
 * by the original context. A scene uses its separately bound scene gate. */
internal class IndependentMatterGate(
    authority:ProtectedSessionAuthority,grant:ProtectedSessionAuthority.Grant,
    private val origin:String,private val id:String?,private val op:String,
    private val action:String?,private val level:Int?,security:SecurityContext?,
):RequestGate{
    private val scope=if(op=="set")ProtectedScope.MATTER_LIGHT else ProtectedScope.MATTER_READ
    private val target=matterOperationTarget(origin,id,op,action,level)
    private val gate=HomeRequestGate(authority,grant,scope,target,security)
    override fun allowed()=gate.allowed()
    override fun watch(cancel:()->Unit)=gate.watch(cancel)
    override fun dispatch(enqueue:()->Boolean)=gate.dispatch(enqueue)
    @Synchronized fun permits(endpoint:String,method:String,body:JSONObject):Boolean{
        if(!allowed()||PrivateRoomClient.endpoint(endpoint)!=PrivateRoomClient.endpoint(origin))return false
        return when(op){
            "list"->method=="list"&&body.length()==0
            "read"->method=="read"&&body.optString("id")==id
            "set"->method in setOf("prepare","set")&&body.optString("id")==id&&body.optString("action")==action&&
                (if(level==null)body.isNull("level") else body.optInt("level",-1)==level)
            else->false
        }
    }
}
internal object IndependentMatterClient{
    private val transport=IndependentMatterTransport(OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(120,TimeUnit.SECONDS).build())
    fun discover(origin:String,token:String,active:()->Boolean,gate:RequestGate)=transport.discover(origin,token,active,gate)
    fun read(origin:String,token:String,id:String,active:()->Boolean,gate:RequestGate)=transport.read(origin,token,id,active,gate)
    fun dispatch(origin:String,token:String,id:String,action:String,level:Int?,active:()->Boolean,gate:RequestGate)=transport.dispatch(origin,token,id,action,level,active,gate)
}
internal class IndependentMatterTransport(private val client:OkHttpClient){
    private fun request(origin:String,token:String,op:String,data:JSONObject,active:()->Boolean,gate:RequestGate):JSONObject{
        val base=PrivateRoomClient.endpoint(origin)?:error("Invalid HTTPS origin")
        require(PrivateRoomClient.validSecret(token)&&op in setOf("list","read","prepare","set")&&active())
        if(gate is IndependentMatterGate)check(gate.permits(origin,op,data))
        val request=Request.Builder().url(base.newBuilder().addPathSegments("v1/"+op).build())
            .header("Authorization","Bearer "+token).post(data.toString().toRequestBody("application/json".toMediaType())).build()
        val response=GatedJsonCall.execute(client,request,active,gate,8192)
        require(active()&&gate.allowed()&&response.code==200)
        return JSONObject(response.body)
    }
    fun discover(origin: String, token: String, active: () -> Boolean, gate:RequestGate): List<Pair<String, Boolean>> {
        val reply = request(origin, token, "list", JSONObject(), active,gate)
        require(reply.keys().asSequence().toSet() == setOf("lights"))
        val lights = reply.getJSONArray("lights")
        require(lights.length() <= 32)
        return (0 until lights.length()).map { index ->
            val row = lights.getJSONObject(index)
            require(row.keys().asSequence().toSet() == setOf("id", "dimming"))
            val id = row.get("id") as? String ?: error("Invalid light identity")
            require(IndependentMatterEndpoint.valid(origin.trim().removeSuffix("/"), id))
            id to (row.get("dimming") as? Boolean ?: error("Invalid capability"))
        }.also { rows -> require(rows.map { it.first }.distinct().size == rows.size) }
    }

    fun read(origin: String, token: String, id: String, active: () -> Boolean, gate:RequestGate): MatterLightReport {
        require(IndependentMatterEndpoint.valid(origin.trim().removeSuffix("/"), id))
        val report = MatterLightReport.parse(request(origin, token, "read", JSONObject().put("id", id), active,gate), id)
        require(report.confirmed)
        return report
    }

    fun dispatch(
        origin: String, token: String, id: String, action: String, level: Int?, active: () -> Boolean, gate:RequestGate,
    ): MatterLightReport {
        require(IndependentMatterEndpoint.valid(origin.trim().removeSuffix("/"), id))
        require((action == "level" && level in 1..254) || (action in setOf("on", "off") && level == null))
        val requestId = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it.toInt() and 255) }
        val body = JSONObject().put("id", id).put("action", action).put("request", requestId).put("level", level ?: JSONObject.NULL)
        val prepared = request(origin, token, "prepare", body, active,gate)
        require(prepared.keys().asSequence().toSet() == setOf("lease", "expiresInSeconds"))
        val lease = prepared.get("lease") as? String ?: error("Invalid permission")
        require(PrivateRoomClient.validSecret(lease) && prepared.get("expiresInSeconds") == 5 && active())
        body.put("lease", lease)
        val report = MatterLightReport.parse(request(origin, token, "set", body, active,gate), id)
        return report.confirmDispatch(action, level)
    }
}

internal data class MatterLightReport(val on: Boolean, val level: Int?, val confirmed: Boolean) {
    fun confirmDispatch(action: String, requested: Int?): MatterLightReport = copy(
        confirmed = confirmed && when (action) {
            "on" -> on
            "off" -> !on
            "level" -> on && level != null && level == requested
            else -> false
        },
    )

    companion object {
        fun parse(reply: JSONObject, expectedId: String): MatterLightReport {
            require(reply.keys().asSequence().toSet() == setOf("id", "on", "level", "confirmed"))
            require(reply.get("id") == expectedId)
            val on = reply.get("on") as? Boolean ?: error("Invalid light state")
            val level = if (reply.isNull("level")) null else reply.get("level") as? Int ?: error("Invalid level")
            require(level == null || (on && level in 1..254))
            val confirmed = reply.get("confirmed") as? Boolean ?: error("Invalid confirmation")
            return MatterLightReport(on, level, confirmed)
        }
    }
}
@Composable fun IndependentMatterPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    var session by remember{mutableStateOf<Int?>(null)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var origin by remember{mutableStateOf("")};var token by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var devices by remember{mutableStateOf<List<Pair<String,Boolean>>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var level by remember{mutableIntStateOf(127)}
    val statusNotice=remember{NoticeState("Controlador local não configurado.") };var status by statusNotice
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){authority.revoke(grant);grant=null;active.set(false);token="";pin="";consent=false;devices=emptyList();selected=null}}
    DisposableEffect(Unit){onDispose{authority.revoke(grant);active.set(false)}}
    fun execute(op:String,action:String?=null){
        if(busy||!consent||pin.length!=6||!PrivateRoomClient.validSecret(token))return
        val host=origin;val key=token;val id=selected;val requested=level
        if(op!="list"&&id==null)return
        val pass = pin.toCharArray()
        val accessScope=if(op=="set")ProtectedScope.MATTER_LIGHT else ProtectedScope.MATTER_READ
        val operationId=id.takeUnless{op=="list"}
        val operationLevel=requested.takeIf{action=="level"}
        val target=runCatching{matterOperationTarget(host,operationId,op,action,operationLevel)}.getOrElse{status="Origem HTTPS inválida.";pass.fill('\u0000');return}
        onStopAll();val expected=authority.generation();session=expected;active.set(true);token="";pin="";consent=false;busy=true
        scope.launch{try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            check(active.get()&&verified)
            val issued=checkNotNull(authority.issue(expected,accessScope,target,verified,true))
            grant=issued
            check(authority.beginOnce(issued,accessScope,target))
            val security=authority.securityContext()
            val gate=IndependentMatterGate(authority,issued,host,operationId,op,action,operationLevel,security)
            val stillAuthorized = { active.get()&&gate.allowed() }
            if (op == "list") {
                val found = withContext(Dispatchers.IO) {
                    check(stillAuthorized())
                    IndependentMatterClient.discover(host, key, stillAuthorized,gate)
                }
                if (stillAuthorized()) {
                    devices = found
                    selected = null
                    status = "Luzes respondendo: " + devices.size
                }
            } else {
                val report = withContext(Dispatchers.IO) {
                    check(stillAuthorized())
                    val target = checkNotNull(id)
                    if (op == "read") IndependentMatterClient.read(host, key, target, stillAuthorized,gate)
                    else IndependentMatterClient.dispatch(
                        host, key, target, checkNotNull(action), requested.takeIf { action == "level" }, stillAuthorized,gate,
                    )
                }
                if (stillAuthorized()) {
                    status = (if (report.confirmed) "Estado reportado pelo controlador: " else "Comando não confirmado: ") +
                        (if (report.on) "ligada" else "desligada") +
                        (report.level?.let { " · nível " + it } ?: "") + ". Confira fisicamente."
                }
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Controlador indisponível ou comando não confirmado. Não repetir automaticamente."}finally{pass.fill('\u0000');authority.revoke(grant);grant=null;active.set(false);busy=false}}
    }
    AccessibleSectionTitle("Matter independente (controlador CHIP Linux)")
    MagicGuidance("Acenda a sua lâmpada com a ajuda de um adulto.",details="Experimental: fabric própria no host autorizado, sem Google ou Home Assistant. Somente lâmpadas verificadas; nenhum comando automático. Comissionamento físico fora deste painel.")
    MMBRSectionCard("Controlador e autorização") {
    OutlinedTextField(origin,{origin=it.take(200);devices=emptyList();selected=null},label={Text("Origem HTTPS do controlador")},enabled=!busy,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(token,{token=it.take(64)},label={Text("Chave autorizada de operação")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma operação de iluminação")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    Button(enabled=!busy&&consent&&pin.length==6,onClick={execute("list")}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Consultar luzes Matter autorizadas")}
    MMBROptionGrid((devices).toList()) { (id,_) ->
        FilterChip(selected=selected==id,enabled=!busy,onClick={selected=id},label={Text(id)}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    if(selected!=null){
        MMBROptionGrid(listOf(0,1,2)) { action ->
            when(action) {
                0 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("read")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ler estado")} }
                1 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","on")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ligar")} }
                2 -> { OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","off")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Desligar")} }
                else -> Unit
            }
        }
        if(devices.any{it.first==selected&&it.second}){
            Text("Nível "+level+" / 254")
            Slider(level.toFloat(),{level=it.toInt().coerceIn(1,254)},valueRange=1f..254f,enabled=!busy)
            OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","level")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Ajustar nível com luz ligada")}
        }
    }
    OutlinedButton(onClick={authority.revoke(grant);grant=null;active.set(false);token="";pin="";consent=false;status="Cancelado localmente. Revogue a autorização também no controlador."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Cancelar operação")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
}

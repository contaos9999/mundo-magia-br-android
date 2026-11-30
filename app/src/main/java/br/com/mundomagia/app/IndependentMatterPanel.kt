package br.com.mundomagia.app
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

internal object IndependentMatterClient{
    private val client=OkHttpClient.Builder().proxy(Proxy.NO_PROXY).followRedirects(false).followSslRedirects(false)
        .retryOnConnectionFailure(false).callTimeout(120,TimeUnit.SECONDS).build()
    fun request(origin:String,token:String,op:String,data:JSONObject,active:()->Boolean):JSONObject{
        val base=PrivateRoomClient.endpoint(origin)?:error("Invalid HTTPS origin")
        require(PrivateRoomClient.validSecret(token)&&op in setOf("list","read","prepare","set")&&active())
        val call=client.newCall(Request.Builder().url(base.newBuilder().addPathSegments("v1/"+op).build())
            .header("Authorization","Bearer "+token).post(data.toString().toRequestBody("application/json".toMediaType())).build())
        check(active());call.execute().use{r->
            require(active()&&r.code==200)
            val source=checkNotNull(r.body).source();require(!source.request(8193))
            return JSONObject(source.readUtf8())
        }
    }
    fun requestId()=ByteArray(32).also{SecureRandom().nextBytes(it)}.joinToString(""){"%02x".format(it.toInt() and 255)}
}
@Composable fun IndependentMatterPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    val scope=rememberCoroutineScope();val active=remember{AtomicBoolean(false)}
    var session by remember{mutableStateOf<Int?>(null)}
    var origin by remember{mutableStateOf("")};var token by remember{mutableStateOf("")};var pin by remember{mutableStateOf("")}
    var consent by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var devices by remember{mutableStateOf<List<Pair<String,Boolean>>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var level by remember{mutableIntStateOf(127)}
    var status by remember{mutableStateOf("Controlador local não configurado.")}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){active.set(false);token="";pin="";consent=false;devices=emptyList();selected=null}}
    DisposableEffect(Unit){onDispose{active.set(false)}}
    fun execute(op:String,action:String?=null){
        if(busy||!consent||pin.length!=6||!PrivateRoomClient.validSecret(token))return
        val host=origin;val key=token;val id=selected;val requested=level
        if(op!="list"&&id==null)return
        val pass=pin.toCharArray()
        val body=JSONObject()
        if(op!="list"){if(id==null)return;body.put("id",id)}
        if(op=="set"){body.put("action",action).put("request",IndependentMatterClient.requestId()).put("level",if(action=="level")requested else JSONObject.NULL)}
        onStopAll();session=stopEpoch+1;active.set(true);token="";pin="";consent=false;busy=true
        scope.launch{try{
            val result=withContext(Dispatchers.IO){
                check(vault.verify(pass)&&active.get())
                if(op=="set"){
                    val prepared=IndependentMatterClient.request(host,key,"prepare",body){active.get()}
                    val lease=prepared.getString("lease")
                    require(PrivateRoomClient.validSecret(lease)&&prepared.getInt("expiresInSeconds")==5&&active.get())
                    body.put("lease",lease)
                }
                IndependentMatterClient.request(host,key,op,body){active.get()}
            }
            if(active.get()){
                if(op=="list"){
                    val array=result.getJSONArray("lights");require(array.length()<=32)
                    devices=(0 until array.length()).map{i->val item=array.getJSONObject(i);val keyId=item.getString("id");require(keyId.matches(Regex("[a-z0-9_-]{1,32}")));keyId to item.getBoolean("dimming")}
                    require(devices.map{it.first}.distinct().size==devices.size);selected=null;status="Luzes respondendo: "+devices.size
                }else{
                    require(result.getString("id")==id)
                    val on=result.getBoolean("on");val observed=if(result.isNull("level"))null else result.getInt("level").also{require(it in 1..254)}
                    status=(if(result.getBoolean("confirmed"))"Estado reportado pelo controlador: " else "Comando não confirmado: ")+(if(on)"ligada" else "desligada")+(observed?.let{" · nível "+it}?:"")+". Confira fisicamente."
                }
            }
        }catch(e:CancellationException){throw e}catch(_:Exception){status="Controlador indisponível ou comando não confirmado. Não repetir automaticamente."}finally{pass.fill('\u0000');active.set(false);busy=false}}
    }
    AccessibleSectionTitle("Matter independente (controlador CHIP Linux)")
    Text("Experimental: fabric própria no host autorizado, sem Google ou Home Assistant. Somente lâmpadas verificadas; nenhum comando automático. Comissionamento físico fora deste painel.")
    OutlinedTextField(origin,{origin=it.take(200);devices=emptyList();selected=null},label={Text("Origem HTTPS do controlador")},enabled=!busy)
    OutlinedTextField(token,{token=it.take(64)},label={Text("Chave autorizada de operação")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma operação de iluminação")})
    Button(enabled=!busy&&consent&&pin.length==6,onClick={execute("list")}){Text("Consultar luzes Matter autorizadas")}
    for((id,_) in devices)FilterChip(selected=selected==id,enabled=!busy,onClick={selected=id},label={Text(id)})
    if(selected!=null){
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("read")}){Text("Ler estado")}
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","on")}){Text("Ligar")}
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","off")}){Text("Desligar")}
        if(devices.any{it.first==selected&&it.second}){
            Text("Nível "+level+" / 254")
            Slider(level.toFloat(),{level=it.toInt().coerceIn(1,254)},valueRange=1f..254f,enabled=!busy)
            OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={execute("set","level")}){Text("Ajustar nível com luz ligada")}
        }
    }
    OutlinedButton(onClick={active.set(false);token="";pin="";consent=false;status="Cancelado localmente. Revogue a autorização também no controlador."}){Text("Cancelar operação")}
    Text(status)
}

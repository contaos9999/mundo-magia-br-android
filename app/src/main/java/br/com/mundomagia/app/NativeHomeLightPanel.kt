package br.com.mundomagia.app

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

data class NativeHomeLight(val id:String,val name:String)
interface NativeHomeLightAccess:NativeLightPort{
    suspend fun requestAccess():Boolean
    suspend fun discover():List<NativeHomeLight>
}
@Composable fun NativeHomeLightPanel(access:NativeHomeLightAccess?,vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    AccessibleSectionTitle("Controle de iluminação pelo SDK Google Home")
    if(access==null){Text("SDK completo não configurado neste APK. Comissionamento Android e demais funções continuam disponíveis.");return}
    Text("Acesso autorizado ao ecossistema Google Home, sem Home Assistant. O SDK pode usar hub ou serviços Google; não comprova fabric própria ou transporte Matter para cada dispositivo.")
    val scope=rememberCoroutineScope()
    val epoch by rememberUpdatedState(stopEpoch)
    var session by remember{mutableStateOf<Int?>(null)}
    var devices by remember{mutableStateOf<List<NativeHomeLight>>(emptyList())}
    var selected by remember{mutableStateOf<String?>(null)}
    var pin by remember{mutableStateOf("")};var consent by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)};var status by remember{mutableStateOf("Aguardando autorização.")}
    var level by remember{mutableIntStateOf(127)}
    var operation by remember{mutableStateOf<Job?>(null)}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){operation?.cancel();pin="";consent=false;devices=emptyList();selected=null}}
    DisposableEffect(Unit){onDispose{operation?.cancel()}}
    fun run(command:NativeLightCommand?,authorize:Boolean=false){
        if(busy||!consent||pin.length!=6)return
        val pass=pin.toCharArray();val target=selected;val desired=level
        pin="";consent=false;busy=true;onStopAll();session=stopEpoch+1
        operation=scope.launch{
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                if(!verified||session!=epoch){status="Autorização recusada.";return@launch}
                if(authorize){
                    status=if(access.requestAccess())"Permissão recebida; atualize a lista com novo PIN." else "Permissão não confirmada."
                }else if(command==null){
                    devices=withTimeout(15000){access.discover()};selected=null;status="Luzes acessíveis: "+devices.size
                }else if(target!=null){
                    val result=withTimeout(15000){NativeLightPolicy.execute(access,target,command,if(command==NativeLightCommand.LEVEL)desired else null,true,true){session==epoch&&operation?.isActive==true}}
                    status=when(result.first){
                        NativeLightResult.BLOCKED->"Operação bloqueada ou capacidade ausente."
                        NativeLightResult.UNAVAILABLE->"Estado indisponível."
                        NativeLightResult.STATE_REPORTED->"Estado reportado: "+result.second
                        NativeLightResult.COMMAND_ACKNOWLEDGED->"Comando aceito pelo SDK; estado reportado: "+result.second+". Confira fisicamente."
                        NativeLightResult.REQUEST_UNCONFIRMED->"Solicitação não confirmada; sem repetição."
                    }
                }
            }catch(e:TimeoutCancellationException){status="Prazo encerrado; não repetir automaticamente."}catch(e:CancellationException){throw e}catch(_:Exception){status="SDK indisponível ou acesso revogado."}finally{pass.fill('\u0000');busy=false}
        }
    }
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo uma operação em iluminação própria")})
    Button(enabled=!busy&&consent&&pin.length==6,onClick={run(null,true)}){Text("Autorizar dispositivos no Google Home")}
    OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(null)}){Text("Consultar luzes autorizadas")}
    devices.forEach{device->FilterChip(selected=selected==device.id,enabled=!busy,onClick={selected=device.id},label={Text(device.name)})}
    if(selected!=null){
        for(command in listOf(NativeLightCommand.READ,NativeLightCommand.ON,NativeLightCommand.OFF))OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(command)}){Text(when(command){NativeLightCommand.READ->"Consultar estado";NativeLightCommand.ON->"Ligar";else->"Desligar"})}
        Text("Nível solicitado: "+level+" de 254")
        Slider(value=level.toFloat(),onValueChange={level=it.toInt().coerceIn(1,254)},valueRange=1f..254f,enabled=!busy)
        OutlinedButton(enabled=!busy&&consent&&pin.length==6,onClick={run(NativeLightCommand.LEVEL)}){Text("Ajustar nível com luz ligada")}
    }
    OutlinedButton(onClick={operation?.cancel();pin="";consent=false;devices=emptyList();selected=null;status="Sessão local cancelada; remova a autorização no Google Home para revogação de conta."}){Text("Cancelar sessão local")}
    Text(status)
}

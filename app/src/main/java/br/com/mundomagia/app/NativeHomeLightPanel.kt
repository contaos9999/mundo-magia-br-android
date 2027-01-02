package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.concurrent.atomic.AtomicReference

data class NativeHomeLight(val id:String,val name:String)
interface NativeHomeLightAccess:NativeLightPort{
    suspend fun requestAccess():Boolean
    suspend fun discover():List<NativeHomeLight>
}
/** One button: the phone asks the permission when it is missing and the lamps appear. Then each lamp is one tap. */
@Composable fun NativeHomeLightPanel(access:NativeHomeLightAccess?,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    AccessibleSectionTitle("Suas lâmpadas",large=false)
    if(access==null){MagicGuidance("Este aplicativo veio sem o Google Home.",details="O controle pelo Google Home só existe no aplicativo completo. As outras lâmpadas e as cenas continuam funcionando.");return}
    val scope=rememberCoroutineScope()
    var session by remember{mutableStateOf<Int?>(null)}
    var devices by remember{mutableStateOf<List<NativeHomeLight>>(emptyList())}
    var selected by remember{mutableStateOf<NativeHomeLight?>(null)}
    var asked by remember{mutableStateOf<NativeHomeLight?>(null)}
    var busy by remember{mutableStateOf(false)};val statusNotice=remember{NoticeState("") };var status by statusNotice
    var level by remember{mutableIntStateOf(127)}
    var asking by remember{mutableStateOf(false)};var away by remember{mutableStateOf(false)}
    var operation by remember{mutableStateOf<Job?>(null)}
    val currentGrant=remember(authority){AtomicReference<ProtectedSessionAuthority.Grant?>(null)}
    fun cancelOperation(){authority.revoke(currentGrant.getAndSet(null));operation?.cancel()}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch){cancelOperation();asked=null}}
    DisposableEffect(Unit){onDispose{cancelOperation()}}
    /** One permission, one request. Null when it was stopped on the way. */
    suspend fun <T> once(steps:RequestSteps,access:ProtectedScope,bound:String,limit:Long,begin:Boolean=true,work:suspend (ProtectedSessionAuthority.Grant)->T):T?{
        val issued=steps.issue(access,bound)?:return null
        currentGrant.set(issued)
        val job=checkNotNull(currentCoroutineContext()[Job])
        val watch=authority.watchRevocation(issued,access,bound){job.cancel()}
        try{
            if(watch==null||begin&&!authority.beginOnce(issued,access,bound))return null
            val result=withTimeout(limit){work(issued)}
            return result.takeIf{authority.allows(issued,access,bound)}
        }finally{watch?.close();steps.finish(issued);currentGrant.compareAndSet(issued,null)}
    }
    fun start(work:suspend (RequestSteps)->Unit){
        if(busy)return
        busy=true;status="";onStopAll()
        session=authority.generation();val steps=RequestSteps(authority)
        operation=scope.launch{
            try{work(steps)}
            catch(_:TimeoutCancellationException){status="Demorou demais. Olhe a lâmpada antes de tentar de novo."}
            catch(e:CancellationException){if(asking)status="";throw e}
            catch(_:Exception){status="O Google Home não respondeu ou perdeu a permissão."}
            finally{busy=false;asking=false}
        }
    }
    fun show(mayAsk:Boolean=true)=start{steps->
        suspend fun look()=once(steps,ProtectedScope.GOOGLE_HOME_DISCOVER,protectedActionTarget("GOOGLE_HOME","DISCOVER"),15_000){access.discover()}
        var found=look()
        if(mayAsk&&found!=null&&found.isEmpty()){
            asking=true
            status="O Google vai perguntar. Um adulto escolhe a casa e permite."
            val allowed=once(steps,ProtectedScope.GOOGLE_HOME_ACCESS,protectedActionTarget("GOOGLE_HOME","ACCESS"),120_000){access.requestAccess()}
            asking=false
            if(allowed!=true){status="O Google Home não confirmou a permissão.";return@start}
            found=look()
        }
        devices=found.orEmpty();selected=null
        status=when{found==null->"O pedido foi parado.";found.isEmpty()->"Não achei lâmpadas. Confira no aplicativo Google Home.";else->"Pronto! Toque em uma lâmpada."}
    }
    fun run(device:NativeHomeLight,command:NativeLightCommand)=start{steps->
        val desired=if(command==NativeLightCommand.LEVEL)level else null
        val result=once(steps,NativeLightPolicy.scope(command),NativeLightPolicy.target(device.id,command,desired),15_000,begin=false){grant->
            NativeLightPolicy.execute(access,device.id,command,desired,authority,grant){delay(LateReport.WAIT_MS)}
        }
        status=when(result?.first){
            null->"O pedido foi parado."
            NativeLightResult.BLOCKED->"Esta lâmpada não aceita esse pedido."
            NativeLightResult.UNAVAILABLE->"A lâmpada não respondeu."
            NativeLightResult.STATE_REPORTED,NativeLightResult.COMMAND_ACKNOWLEDGED->if(command==NativeLightCommand.OFF)device.name+" apagou." else device.name+" está acesa!"
            NativeLightResult.REQUEST_UNCONFIRMED->"Não sei se funcionou. Olhe a lâmpada antes de tentar de novo."
        }
    }
    // The Google screen sends this one to the background, which stops everything. Back here, look once without asking again.
    val lookAgain by rememberUpdatedState{away=false;show(mayAsk=false)}
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->
            if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP&&asking)away=true
            if(event==androidx.lifecycle.Lifecycle.Event.ON_RESUME&&away){if(operation?.isActive==true)away=false else lookAgain()}
        }
        lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}
    }
    if(devices.isEmpty())MagicGuidance("Um toque e as lâmpadas aparecem.",details="Na primeira vez, o Google pergunta qual casa pode ser usada. As lâmpadas precisam já funcionar no aplicativo Google Home deste celular. O pedido pode passar pelos serviços do Google.")
    PictureGrid(devices){device->PictureCard(device.name,{selected=device;asked=device},!busy,highlighted=selected==device){HomePicture(HomeDrawing.LAMP)}}
    selected?.let{device->
        MMBRSectionCard("Força da luz de "+device.name){
            Text((level*100/254).toString()+"%")
            MagicSlider(level.toFloat(),{level=it.toInt().coerceIn(1,254)},1f..254f,enabled=!busy)
            OutlinedButton(enabled=!busy,onClick={run(device,NativeLightCommand.LEVEL)},shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Mudar a força da luz")}
        }
    }
    Button(enabled=!busy,onClick={show()},modifier=Modifier.fillMaxWidth().heightIn(min=64.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text(if(devices.isEmpty())"Mostrar minhas lâmpadas" else "Procurar de novo")}
    if(busy)OutlinedButton(onClick={cancelOperation();status="Cancelado. Um pedido já enviado ainda pode acontecer."},shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy)
    asked?.let{device->LampQuestion(device.name,{asked=null}){on->asked=null;run(device,if(on)NativeLightCommand.ON else NativeLightCommand.OFF)}}
}

package br.com.mundomagia.app
import android.content.Context
import com.google.android.gms.cast.framework.*
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import org.json.JSONObject
import java.util.UUID

private const val NAMESPACE="urn:x-cast:br.com.mundomagia.duel.v1"
/** Selection permission is never a grant to send frames to arbitrary receivers. */
internal fun castDeviceTarget(appId:String,deviceId:String):String=protectedActionTarget("cast-device",appId,deviceId)
internal class CastDisplayGate(private val authority:ProtectedSessionAuthority,private val grant:ProtectedSessionAuthority.Grant?,
    private val context:SecurityContext?,private val appId:String,private val deviceId:String){
    fun allowed(currentDevice:String?)=currentDevice==deviceId&&
        authority.decisionForContext(grant,ProtectedScope.CAST_DISPLAY,castDeviceTarget(appId,deviceId),context)==PolicyDecision.ALLOW
    fun dispatch(currentDevice:String?,send:()->Boolean)=currentDevice==deviceId&&
        authority.dispatchForContext(grant,ProtectedScope.CAST_DISPLAY,castDeviceTarget(appId,deviceId),context,send)

    fun dispatchFrame(currentDevice: String?, session: String, sequence: Long, frame: TvFrame, send: (String) -> Boolean): Boolean =
        dispatch(currentDevice) {
            send(JSONObject().put("v", 1).put("session", session).put("seq", sequence)
                .put("life1", frame.life1).put("life2", frame.life2).put("turn", frame.turn).put("result", frame.result).toString())
        }
}
class MundoCastOptions:OptionsProvider{
    override fun getCastOptions(context:Context):CastOptions=CastOptions.Builder()
        .setReceiverApplicationId(BuildConfig.CAST_RECEIVER_ID)
        .setSupportedNamespaces(listOf(NAMESPACE))
        .setEnableReconnectionService(false).setResumeSavedSession(false)
        .setStopReceiverApplicationWhenEndingSession(true).build()
    override fun getAdditionalSessionProviders(context:Context):List<SessionProvider>?=null
}
@Composable fun OptionalCastPanel(state:DuelState?,stopEpoch:Int,activity:ComponentActivity,authority:ProtectedSessionAuthority){
    Text("Google Cast",style=MaterialTheme.typography.titleMedium)
    if(BuildConfig.CAST_RECEIVER_ID.isBlank()){
        MagicGuidance("Esta forma de usar a TV ainda não está pronta.",details="Receptor ainda não registrado. Use Android TV LAN ou tela externa. Nenhum serviço será iniciado.")
        return
    }
    val scope=rememberCoroutineScope()
    val target=remember{protectedActionTarget("cast-selection",BuildConfig.CAST_RECEIVER_ID)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    
    var busy by remember{mutableStateOf(false)}
    var attempt by remember{mutableIntStateOf(0)}
    var security by remember{mutableStateOf<SecurityContext?>(null)}
    var displayGate by remember{mutableStateOf<CastDisplayGate?>(null)}
    var cast by remember{mutableStateOf<CastContext?>(null)}
    fun deviceId()=runCatching{cast?.sessionManager?.currentCastSession?.castDevice?.deviceId}.getOrNull()
    fun allowed()=displayGate?.let{gate->gate.allowed(deviceId())}?: (authority.decisionForContext(grant,ProtectedScope.CAST_DISPLAY,target,security)==PolicyDecision.ALLOW)
    var requested by remember{mutableStateOf(false)}
    var connected by remember{mutableStateOf(false)}
    val messageNotice=remember{NoticeState("Escolha a TV e chame um adulto.")};var message by messageNotice
    var armed by remember{mutableStateOf(false)}
    val latest by rememberUpdatedState(state)
    fun stop(){attempt++;
        armed=false;requested=false;connected=false;
        val old=grant;grant=null;security=null;displayGate=null
        runCatching{cast?.sessionManager?.endCurrentSession(true)};cast=null
        authority.revoke(old)
    }
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,e->if(e==androidx.lifecycle.Lifecycle.Event.ON_STOP)stop()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);stop()}
    }
    LaunchedEffect(stopEpoch){if(requested||busy)stop()}
    LaunchedEffect(state==null){if(state==null&&(requested||busy))stop()}
    if(!requested){
        Button(enabled=!busy&&state!=null,onClick={
            busy=true;val expected=authority.generation();val ticket=++attempt
            scope.launch{try{
                if(ticket!=attempt||latest==null)return@launch
                val issued=authority.issue(expected,ProtectedScope.CAST_DISPLAY,target,true)
                if(issued==null){message="Não deu certo. Tente de novo.";return@launch}
                grant=issued;security=authority.securityContext();requested=true
                CastContext.getSharedInstance(activity,activity.mainExecutor).addOnSuccessListener{if(grant===issued&&allowed())cast=it}.addOnFailureListener{if(grant===issued){stop();message="O Google Cast não abriu."}}
            }catch(e:CancellationException){throw e}catch(_:Exception){stop();message="O Google Cast não abriu."}finally{busy=false}}
        }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Procurar a TV")}
    }
    LaunchedEffect(requested){while(requested){if(!allowed()){stop();message="A exibição foi parada.";break};delay(50)}}
    if(cast!=null&&allowed()){
        AndroidView(factory={ctx->MediaRouteButton(ctx).apply{
            contentDescription="Escolher a TV do Google Cast"
            CastButtonFactory.setUpMediaRouteButton(activity,activity.mainExecutor,this)
        }})
        LaunchedEffect(cast){while(true){val wasConnected=connected;connected=runCatching{cast?.sessionManager?.currentCastSession?.isConnected==true}.getOrDefault(false);if(wasConnected&&!connected){stop();message="A TV saiu. O duelo continua no celular.";break};delay(300)}}
        if(connected&&!armed){
            Button(enabled=!busy&&allowed(),onClick={
                val selected=cast?.sessionManager?.currentCastSession?:return@Button
                val receiver=deviceId()?.takeIf{it.isNotBlank()}?:return@Button
                val prior=grant?:return@Button
                busy=true;val ticket=attempt
                scope.launch{
                    try{
                        if(ticket!=attempt||grant!==prior||!allowed()||deviceId()!=receiver||cast?.sessionManager?.currentCastSession!==selected)return@launch
                        authority.revoke(prior)
                        val issued=authority.issue(authority.generation(),ProtectedScope.CAST_DISPLAY,castDeviceTarget(BuildConfig.CAST_RECEIVER_ID,receiver),true)
                        if(issued==null){stop();message="Não deu certo. Tente de novo.";return@launch}
                        grant=issued;security=authority.securityContext()
                        displayGate=CastDisplayGate(authority,issued,security,BuildConfig.CAST_RECEIVER_ID,receiver)
                        armed=true;message="Pedido enviado. Olhe para a TV."
                    }catch(e:CancellationException){throw e}catch(_:Exception){stop();message="Não deu para usar esta TV."}
                    finally{busy=false}
                }
            }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Mostrar o duelo na TV")}
        }
        LaunchedEffect(armed){
            if(!armed)return@LaunchedEffect
            val session=cast?.sessionManager?.currentCastSession?:run{armed=false;return@LaunchedEffect}
            val activeGrant=grant?:run{armed=false;return@LaunchedEffect}
            val gate=displayGate?:run{armed=false;return@LaunchedEffect}
            val id=UUID.randomUUID().toString();var seq=0L;val start=SystemClock.elapsedRealtime()
            while(armed&&latest!=null&&allowed()&&session.isConnected&&cast?.sessionManager?.currentCastSession===session&&SystemClock.elapsedRealtime()-start<TV_SHOW_MS){
                val f=TvFrame.from(latest)
                val sent=gate.dispatchFrame(deviceId(), id, seq++, f) { payload ->
                    if(!session.isConnected||cast?.sessionManager?.currentCastSession!==session)false else{
                        session.sendMessage(NAMESPACE,payload).setResultCallback{r->if(!r.isSuccess&&armed&&grant===activeGrant){stop();message="A TV parou de receber. O duelo continua no celular."}};true
                    }
                }
                if(!sent){stop();message="Não deu certo. Tente de novo.";break}
                delay(500)
            }
            if(armed){stop();message="Parou por aqui."}
        }
        OutlinedButton(onClick={stop();message="Exibição encerrada."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Parar de mostrar na TV")}
    }
    NoticeText(message,revision=messageNotice.revision,persistent=busy)
}

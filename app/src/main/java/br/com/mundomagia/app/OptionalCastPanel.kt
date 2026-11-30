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
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.util.UUID

private const val NAMESPACE="urn:x-cast:br.com.mundomagia.duel.v1"
class MundoCastOptions:OptionsProvider{
    override fun getCastOptions(context:Context):CastOptions=CastOptions.Builder()
        .setReceiverApplicationId(BuildConfig.CAST_RECEIVER_ID)
        .setSupportedNamespaces(listOf(NAMESPACE))
        .setEnableReconnectionService(false).setResumeSavedSession(false)
        .setStopReceiverApplicationWhenEndingSession(true).build()
    override fun getAdditionalSessionProviders(context:Context):List<SessionProvider>?=null
}
@Composable fun OptionalCastPanel(state:DuelState?,stopEpoch:Int,activity:ComponentActivity){
    Text("Google Cast — receptor Web opcional",style=MaterialTheme.typography.titleMedium)
    if(BuildConfig.CAST_RECEIVER_ID.isBlank()){
        Text("Receptor ainda não registrado. Use Android TV LAN ou tela externa. Nenhum serviço será iniciado.")
        return
    }
    var cast by remember{mutableStateOf<CastContext?>(null)}
    var requested by remember{mutableStateOf(false)}
    var connected by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Selecione o receptor e autorize a exibição.")}
    var armed by remember{mutableStateOf(false)}
    val latest by rememberUpdatedState(state)
    fun stop(){
        armed=false
        runCatching{cast?.sessionManager?.endCurrentSession(true)}
    }
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,e->if(e==androidx.lifecycle.Lifecycle.Event.ON_STOP)stop()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);stop()}
    }
    LaunchedEffect(stopEpoch){if(requested)stop()}
    if(!requested)Button(onClick={
        requested=true
        try{CastContext.getSharedInstance(activity,activity.mainExecutor).addOnSuccessListener{cast=it}.addOnFailureListener{message="Cast indisponível."}}catch(_:Exception){message="Cast indisponível."}
    }){Text("Habilitar seletor Cast")}
    if(cast!=null){
        AndroidView(factory={ctx->MediaRouteButton(ctx).apply{
            contentDescription="Selecionar receptor Google Cast"
            CastButtonFactory.setUpMediaRouteButton(activity,activity.mainExecutor,this)
        }})
        LaunchedEffect(cast){while(true){connected=runCatching{cast?.sessionManager?.currentCastSession?.isConnected==true}.getOrDefault(false);if(!connected)armed=false;delay(300)}}
        Button(enabled=connected&&!armed,onClick={armed=true;message="Exibição solicitada; verifique o receptor."}){Text("Autorizar exibição do duelo")}
        LaunchedEffect(armed){
            if(!armed)return@LaunchedEffect
            val session=cast?.sessionManager?.currentCastSession?:run{armed=false;return@LaunchedEffect}
            val id=UUID.randomUUID().toString();var seq=0L;val start=SystemClock.elapsedRealtime()
            while(armed&&session.isConnected&&cast?.sessionManager?.currentCastSession===session&&SystemClock.elapsedRealtime()-start<300000){
                val f=TvFrame.from(latest)
                val json=JSONObject().put("v",1).put("session",id).put("seq",seq++).put("life1",f.life1).put("life2",f.life2).put("turn",f.turn).put("result",f.result)
                session.sendMessage(NAMESPACE,json.toString()).setResultCallback{r->if(!r.isSuccess&&armed){armed=false;message="Falha de envio; jogo local preservado."}}
                delay(500)
            }
            if(armed){stop();message="Sessão encerrada."}
        }
        OutlinedButton(onClick={stop();message="Exibição encerrada."}){Text("Encerrar Google Cast")}
    }
    Text(message)
}

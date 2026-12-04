package br.com.mundomagia.app

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.widget.TextView
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

private class DuelPresentation(context:Context,display:Display):Presentation(context,display){
    private var view:TextView?=null
    private var current="Arena virtual"
    override fun onCreate(state:Bundle?){super.onCreate(state);view=TextView(context).apply{text=current;textSize=32f;setPadding(48,48,48,48);setTextColor(android.graphics.Color.WHITE);setBackgroundColor(0xff17182c.toInt())};setContentView(view!!)}
    fun update(value:String){current=value;view?.text=value}
}
@Composable fun DuelExternalDisplay(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity,authority:ProtectedSessionAuthority,vault:ParentPinVault){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(DisplayManager::class.java)}
    var displays by remember{mutableStateOf<List<Display>>(emptyList())}
    var screen by remember{mutableStateOf<DuelPresentation?>(null)}
    var message by remember{mutableStateOf("Nenhuma tela externa selecionada.")}
    val scope=rememberCoroutineScope()
    var pin by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var attempt by remember{mutableIntStateOf(0)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var target by remember{mutableStateOf<String?>(null)}
    val latest by rememberUpdatedState(state)
    fun allowed()=target?.let{authority.allows(grant,ProtectedScope.TV_EXTERNAL_DISPLAY,it)}==true
    fun close(){attempt++;val p=screen;screen=null;val old=grant;grant=null;target=null;pin="";p?.dismiss();authority.revoke(old)}
    DisposableEffect(manager){
        val listener=object:DisplayManager.DisplayListener{
            override fun onDisplayAdded(id:Int){displays=manager?.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)?.toList().orEmpty()}
            override fun onDisplayChanged(id:Int){onDisplayAdded(id)}
            override fun onDisplayRemoved(id:Int){if(screen?.display?.displayId==id){close();message="Tela desconectada; duelo continua no celular."};onDisplayAdded(id)}
        }
        manager?.registerDisplayListener(listener,Handler(Looper.getMainLooper()));listener.onDisplayAdded(0)
        onDispose{manager?.unregisterDisplayListener(listener);close()}
    }
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP)close()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);close()}
    }
    LaunchedEffect(stopEpoch){close()}
    LaunchedEffect(state,screen){val s=state;if(s==null||!allowed()){if(screen!=null||busy&&s==null)close();return@LaunchedEffect};screen?.update( "Jogador 1: "+s.first.life+"   |   Jogador 2: "+s.second.life+"\nTurno: "+s.turn+"\n"+(when(s.outcome){br.com.mundomagia.domain.DuelOutcome.FIRST_WINS->"Jogador 1 venceu";br.com.mundomagia.domain.DuelOutcome.SECOND_WINS->"Jogador 2 venceu";br.com.mundomagia.domain.DuelOutcome.DRAW->"Empate";null->"Duelo em andamento"}))}
    Text("Tela externa Android",style=MaterialTheme.typography.titleMedium)
    Text("Conecte primeiro uma tela compatível pelo sistema. A saída é somente leitura e não envia nomes, perfis ou credenciais. Não é um receptor universal de Smart TV.")
    if(displays.isEmpty())Text("Nenhuma tela de apresentação disponível.")
    LaunchedEffect(screen){while(screen!=null){if(!allowed()){close();break};delay(50)}}
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável para tela externa")},enabled=!busy&&screen==null,visualTransformation=PasswordVisualTransformation())
    for((i,display) in displays.withIndex())OutlinedButton(enabled=!busy&&screen==null&&state!=null&&pin.length==6,onClick={
        val pass=pin.toCharArray();pin="";busy=true;val ticket=++attempt;val expected=authority.generation();val destination=protectedActionTarget("external-display",display.displayId.toString())
        scope.launch{try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            if(ticket!=attempt||latest==null||!display.isValid)return@launch
            val issued=authority.issue(expected,ProtectedScope.TV_EXTERNAL_DISPLAY,destination,verified,true)?:run{message="Autorização central recusada.";return@launch}
            grant=issued;target=destination
            val p=DuelPresentation(context,display);screen=p;p.setOnDismissListener{if(screen===p)close()}
            if(!authority.dispatch(issued,ProtectedScope.TV_EXTERNAL_DISPLAY,destination){p.show();true}){close();return@launch}
            message="Saída aberta na tela externa."
        }catch(e:CancellationException){throw e}catch(_:Exception){close();message="Não foi possível abrir a tela externa."}finally{pass.fill('\u0000');busy=false}}
    }){Text("Transmitir para tela "+(i+1))}
    OutlinedButton(onClick={close();message="Saída encerrada; jogo permanece no celular."}){Text("Encerrar transmissão")}
    Text(message)
}

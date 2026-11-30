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
import br.com.mundomagia.domain.DuelState

private class DuelPresentation(context:Context,display:Display):Presentation(context,display){
    private var view:TextView?=null
    private var current="Arena virtual"
    override fun onCreate(state:Bundle?){super.onCreate(state);view=TextView(context).apply{text=current;textSize=32f;setPadding(48,48,48,48);setTextColor(android.graphics.Color.WHITE);setBackgroundColor(0xff17182c.toInt())};setContentView(view!!)}
    fun update(value:String){current=value;view?.text=value}
}
@Composable fun DuelExternalDisplay(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(DisplayManager::class.java)}
    var displays by remember{mutableStateOf<List<Display>>(emptyList())}
    var screen by remember{mutableStateOf<DuelPresentation?>(null)}
    var message by remember{mutableStateOf("Nenhuma tela externa selecionada.")}
    fun close(){screen?.dismiss();screen=null}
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
    LaunchedEffect(state,screen){val s=state;screen?.update(if(s==null)"Arena virtual" else "Jogador 1: "+s.first.life+"   |   Jogador 2: "+s.second.life+"\nTurno: "+s.turn+"\n"+(when(s.outcome){br.com.mundomagia.domain.DuelOutcome.FIRST_WINS->"Jogador 1 venceu";br.com.mundomagia.domain.DuelOutcome.SECOND_WINS->"Jogador 2 venceu";br.com.mundomagia.domain.DuelOutcome.DRAW->"Empate";null->"Duelo em andamento"}))}
    Text("Tela externa Android",style=MaterialTheme.typography.titleMedium)
    Text("Conecte primeiro uma tela compatível pelo sistema. A saída é somente leitura e não envia nomes, perfis ou credenciais. Não é um receptor universal de Smart TV.")
    if(displays.isEmpty())Text("Nenhuma tela de apresentação disponível.")
    for((i,display) in displays.withIndex())OutlinedButton(onClick={
        close()
        try{val p=DuelPresentation(context,display);p.setOnDismissListener{if(screen===p)screen=null};p.show();screen=p;message="Saída aberta na tela externa."}catch(_:Exception){close();message="Não foi possível abrir a tela externa."}
    }){Text("Transmitir para tela "+(i+1))}
    OutlinedButton(onClick={close();message="Saída encerrada; jogo permanece no celular."}){Text("Encerrar transmissão")}
    Text(message)
}

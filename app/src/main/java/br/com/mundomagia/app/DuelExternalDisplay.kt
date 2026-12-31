package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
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

internal class ExternalDisplayPolicyGate(private val authority:ProtectedSessionAuthority,
    private val grant:ProtectedSessionAuthority.Grant?,private val security:SecurityContext?,
    private val displayId:Int){
    private val target=protectedActionTarget("external-display",displayId.toString())
    private var opened=false
    fun allowed(currentId:Int?,valid:Boolean)=currentId==displayId&&valid&&
        authority.decisionForContext(grant,ProtectedScope.TV_EXTERNAL_DISPLAY,target,security)==PolicyDecision.ALLOW
    fun open(currentId:Int?,valid:Boolean,show:()->Boolean):Boolean{
        if(opened||!allowed(currentId,valid)||!authority.beginOnceForContext(grant,ProtectedScope.TV_EXTERNAL_DISPLAY,target,security))return false
        opened=authority.dispatchForContext(grant,ProtectedScope.TV_EXTERNAL_DISPLAY,target,security,show)
        return opened
    }
    fun update(currentId:Int?,valid:Boolean,render:()->Boolean)=opened&&allowed(currentId,valid)&&
        authority.dispatchForContext(grant,ProtectedScope.TV_EXTERNAL_DISPLAY,target,security,render)
}

private class DuelPresentation(context:Context,display:Display):Presentation(context,display){
    private var firstLabel:TextView?=null
    private var secondLabel:TextView?=null
    private var firstMeter:android.widget.ProgressBar?=null
    private var secondMeter:android.widget.ProgressBar?=null
    private var resultLabel:TextView?=null
    private data class Score(val life1:Int,val life2:Int,val shield1:Boolean,val shield2:Boolean,val turn:Int,val outcome:DuelOutcome?)
    private var score:Score?=null
    override fun onCreate(state:Bundle?){
        super.onCreate(state)
        val layout=android.widget.LinearLayout(context).apply{
            orientation=android.widget.LinearLayout.VERTICAL
            gravity=android.view.Gravity.CENTER
            setPadding(MagicNativeVisuals.dp(context,24),MagicNativeVisuals.dp(context,24),MagicNativeVisuals.dp(context,24),MagicNativeVisuals.dp(context,24))
            background=MagicNativeVisuals.panel(context)
        }
        layout.addView(TextView(context).apply{MagicNativeVisuals.label(this,26f);gravity=android.view.Gravity.CENTER;setText(R.string.tv_arena_title)})
        fun label()=TextView(context).apply{MagicNativeVisuals.label(this,24f);gravity=android.view.Gravity.CENTER}
        fun bar(color:Int)=android.widget.ProgressBar(context,null,android.R.attr.progressBarStyleHorizontal).apply{
            max=100;isIndeterminate=false
            progressTintList=android.content.res.ColorStateList.valueOf(color)
        }
        firstLabel=label();secondLabel=label();resultLabel=label()
        firstMeter=bar(android.graphics.Color.rgb(226,193,127));secondMeter=bar(android.graphics.Color.rgb(169,214,250))
        layout.addView(firstLabel,android.widget.LinearLayout.LayoutParams(-1,-2))
        layout.addView(firstMeter,android.widget.LinearLayout.LayoutParams(-1,MagicNativeVisuals.dp(context,14)))
        layout.addView(secondLabel,android.widget.LinearLayout.LayoutParams(-1,-2))
        layout.addView(secondMeter,android.widget.LinearLayout.LayoutParams(-1,MagicNativeVisuals.dp(context,14)))
        layout.addView(resultLabel,android.widget.LinearLayout.LayoutParams(-1,-2))
        setContentView(android.widget.ScrollView(context).apply{isFillViewport=true;addView(layout)})
        resultLabel?.setText(R.string.tv_arena_waiting)
        render()
    }
    fun update(life1:Int,life2:Int,shield1:Boolean,shield2:Boolean,turn:Int,outcome:DuelOutcome?){
        score=Score(life1,life2,shield1,shield2,turn,outcome);render()
    }
    private fun shield(on:Boolean)=context.getString(if(on)R.string.tv_shield_on else R.string.tv_shield_off)
    private fun render(){
        val s=score?:return
        firstLabel?.text=context.getString(R.string.tv_player_one,s.life1,shield(s.shield1))
        secondLabel?.text=context.getString(R.string.tv_player_two,s.life2,shield(s.shield2))
        firstMeter?.progress=s.life1;secondMeter?.progress=s.life2
        resultLabel?.text=magicDuelOutcome(s.outcome)?:context.getString(R.string.tv_turn,s.turn)
    }
}
@Composable fun DuelExternalDisplay(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity,authority:ProtectedSessionAuthority,vault:ParentPinVault){
    val context=LocalContext.current
    val manager=remember(context){context.getSystemService(DisplayManager::class.java)}
    var displays by remember{mutableStateOf<List<Display>>(emptyList())}
    var screen by remember{mutableStateOf<DuelPresentation?>(null)}
    val messageNotice=remember{NoticeState("Nenhuma tela externa selecionada.")};var message by messageNotice
    val scope=rememberCoroutineScope()
    var pin by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var attempt by remember{mutableIntStateOf(0)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var displayGate by remember{mutableStateOf<ExternalDisplayPolicyGate?>(null)}
    val latest by rememberUpdatedState(state)
    fun allowed()=screen?.display?.let{displayGate?.allowed(it.displayId,it.isValid)==true}==true
    fun close(){attempt++;val p=screen;screen=null;val old=grant;grant=null;displayGate=null;pin="";p?.dismiss();authority.revoke(old)}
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
    LaunchedEffect(state,screen){val s=state;if(s==null||!allowed()){if(screen!=null||busy&&s==null)close();return@LaunchedEffect};val p=screen?:return@LaunchedEffect;val gate=displayGate?:run{close();return@LaunchedEffect};if(!gate.update(p.display.displayId,p.display.isValid){p.update(s.first.life,s.second.life,s.first.shield,s.second.shield,s.turn,s.outcome);true})close()}
    Text("Tela externa Android",style=MaterialTheme.typography.titleMedium)
    MagicGuidance("Veja o duelo em uma tela grande.",details="Conecte primeiro uma tela compatível pelo sistema. A saída é somente leitura e não envia nomes, perfis ou credenciais. Não é um receptor universal de Smart TV.")
    if(displays.isEmpty())MagicGuidance("Não achei outra tela. Peça ajuda a um adulto para ligar uma.",details="Nenhuma tela compatível encontrada. Conecte uma tela pelo Android e volte a esta arena.")
    LaunchedEffect(screen){while(screen!=null){if(!allowed()){close();break};delay(50)}}
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável para a tela")},enabled=!busy&&screen==null,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape,modifier=androidx.compose.ui.Modifier.fillMaxWidth())
    MMBROptionGrid(displays.withIndex().toList()) { (i,display) -> OutlinedButton(enabled=!busy&&screen==null&&state!=null&&pin.length==6,onClick={
        val pass=pin.toCharArray();pin="";busy=true;val ticket=++attempt;val security=authority.securityContext();val expected=security.generation;val destination=protectedActionTarget("external-display",display.displayId.toString())
        scope.launch{try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            if(ticket!=attempt||latest==null||!display.isValid||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY)return@launch
            val issued=authority.issue(expected,ProtectedScope.TV_EXTERNAL_DISPLAY,destination,verified,true)?:run{message="Não deu certo. Confira o PIN.";return@launch}
            grant=issued;val gate=ExternalDisplayPolicyGate(authority,issued,security,display.displayId);displayGate=gate
            val p=DuelPresentation(context,display);screen=p;p.setOnDismissListener{if(screen===p)close()}
            if(!gate.open(display.displayId,display.isValid){p.show();true}){close();return@launch}
            message="Saída aberta na tela externa."
        }catch(e:CancellationException){throw e}catch(_:Exception){close();message="Não foi possível abrir a tela externa."}finally{pass.fill('\u0000');busy=false}}
    }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Transmitir para tela "+(i+1))}
    }
    OutlinedButton(onClick={close();message="Saída encerrada; jogo permanece no celular."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Encerrar transmissão")}
    NoticeText(message,revision=messageNotice.revision,persistent=busy)
}

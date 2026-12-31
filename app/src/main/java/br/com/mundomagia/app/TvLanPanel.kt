package br.com.mundomagia.app
import androidx.compose.foundation.layout.fillMaxWidth
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*

import kotlinx.coroutines.*

@Composable fun TvLanPanel(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope()
    var showing by remember{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var attempt by remember{mutableIntStateOf(0)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var ip by remember{mutableStateOf("")}
    var link by remember{mutableStateOf<TvLanSender?>(null)}
    val messageNotice=remember{NoticeState("Nenhuma transmissão LAN iniciada.")};var message by messageNotice
    val main=remember{Handler(Looper.getMainLooper())}
    val latest by rememberUpdatedState(state)
    fun stop(){attempt++;val old=grant;grant=null;link?.stop();link=null;authority.revoke(old)}
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,e->if(e==androidx.lifecycle.Lifecycle.Event.ON_STOP)stop()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);stop()}
    }
    LaunchedEffect(stopEpoch){stop()}
    LaunchedEffect(state,link){if(state==null){if(link!=null||busy)stop()}else link?.update(TvFrame.from(state))}
    Text("Duelo na TV pelo Wi-Fi",style=MaterialTheme.typography.titleMedium)
    MagicGuidance("Leve o duelo para a TV com a ajuda de um adulto.",details="Instale o mesmo APK no Android TV compatível e abra Receptor Mundo Magia. Use o IP privado desta rede e a chave temporária. Sem envio de nomes, sem controle remoto, sem Cast universal.")
    OutlinedButton(onClick={
        val wifi=LanWifiScope.current(activity)
        if(wifi!=null)ip=wifi.local
        message=if(wifi==null)"Ligue o Wi-Fi da casa." else "IP desta rede: "+wifi.local
    },enabled=link==null, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Ver o número deste celular")}
    MMBRSectionCard("Um adulto autoriza") {
    OutlinedTextField(value=ip,onValueChange={ip=it.take(15)},label={Text("Número deste celular no Wi-Fi")},enabled=link==null, shape = MMBRControlShape,modifier=androidx.compose.ui.Modifier.fillMaxWidth())
    }
    Button(enabled=!busy&&link==null&&state!=null&&TvWire.privateIp(ip)!=null,onClick={
        val wifi=LanWifiScope.current(activity)
        if(wifi==null||wifi.local!=ip){message="Este número não é do Wi-Fi de agora. Toque em Ver o número.";return@Button}
        val address=ip;busy=true;val expected=authority.generation();val ticket=++attempt
        scope.launch{try{
            if(ticket!=attempt||latest==null||!wifi.active())return@launch
            val issued=authority.issue(expected,ProtectedScope.TV_LAN_DISPLAY,protectedActionTarget("tv-lan-send",address),true)
            if(issued==null){message="Não deu certo. Tente de novo.";return@launch}
            grant=issued
            var sender:TvLanSender?=null
            val created=TvLanSender(address,authority,issued,authority.securityContext(),wifi.tvGate()){m->main.post{if(link===sender){message=tvStatus(m);if(m.startsWith("Receptor autenticado"))showing=true;if(m.startsWith("Sessão")&&!m.startsWith("Sessão autenticada")||m.startsWith("Receptor indisponível"))stop()}}}
            sender=created;showing=false;link=created;created.update(TvFrame.from(latest));created.start()
        }catch(e:CancellationException){throw e}catch(_:Exception){stop();message="Não deu para mostrar na TV."}finally{busy=false}}
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Criar a chave para a TV")}
    link?.takeIf{!showing}?.let{Text("Chave de uso único: "+it.code.chunked(4).joinToString(" "));Text("Vale por 3 minutos e uma vez só. Na TV, os espaços não fazem falta. Mostre só a quem está em casa.")}
    OutlinedButton(onClick={stop();message="A TV parou de mostrar."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Parar de mostrar na TV")}
    NoticeText(message,revision=messageNotice.revision,persistent=busy)
}

/** The link keeps its exact record; both screens say the same in plain words. An unknown record is shown as it is. */
internal fun tvStatus(message:String)=when{
    message.startsWith("Aguardando receptor")->"Agora digite a chave na TV. Ela vale por 3 minutos."
    message.startsWith("Receptor autenticado")||message.startsWith("Sessão autenticada")->"Pronto! O duelo aparece na TV."
    message.startsWith("Receptor indisponível")||message.startsWith("Transmissão encerrada")->"A TV e o celular não se encontraram. O duelo continua no celular."
    "recusad" in message->"Não deu certo. Confira a chave."
    "rede" in message->"O Wi-Fi mudou e a TV parou de mostrar."
    message.startsWith("Sessão")->"A TV parou de mostrar."
    else->message
}

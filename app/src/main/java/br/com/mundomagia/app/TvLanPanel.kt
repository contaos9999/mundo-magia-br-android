package br.com.mundomagia.app
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.net.NetworkInterface
import androidx.compose.ui.text.input.PasswordVisualTransformation
import kotlinx.coroutines.*

@Composable fun TvLanPanel(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity,authority:ProtectedSessionAuthority,vault:ParentPinVault){
    val scope=rememberCoroutineScope()
    var pin by remember{mutableStateOf("")}
    var busy by remember{mutableStateOf(false)}
    var attempt by remember{mutableIntStateOf(0)}
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var ip by remember{mutableStateOf("")}
    var link by remember{mutableStateOf<TvLanSender?>(null)}
    var message by remember{mutableStateOf("Nenhuma transmissão LAN iniciada.")}
    val main=remember{Handler(Looper.getMainLooper())}
    val latest by rememberUpdatedState(state)
    fun stop(){attempt++;val old=grant;grant=null;link?.stop();link=null;authority.revoke(old);pin=""}
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,e->if(e==androidx.lifecycle.Lifecycle.Event.ON_STOP)stop()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);stop()}
    }
    LaunchedEffect(stopEpoch){stop()}
    LaunchedEffect(state,link){if(state==null){if(link!=null||busy)stop()}else link?.update(TvFrame.from(state))}
    Text("Receptor Android TV em rede local",style=MaterialTheme.typography.titleMedium)
    Text("Instale o mesmo APK no Android TV compatível e abra Receptor Mundo Magia. Use o IP privado desta rede e a chave temporária. Sem envio de nomes, sem controle remoto, sem Cast universal.")
    OutlinedButton(onClick={
        val ips=runCatching{NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}.mapNotNull{TvWire.privateIp(it.hostAddress.orEmpty())}.distinct()}.getOrDefault(emptyList())
        if(ips.size==1)ip=ips.single()
        message=if(ips.isEmpty())"Nenhum IP privado disponível." else "IPs locais: "+ips.joinToString(", ")
    },enabled=link==null){Text("Consultar IPs locais")}
    OutlinedTextField(value=ip,onValueChange={ip=it.take(15)},label={Text("IP privado do celular")},enabled=link==null)
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável para transmissão")},visualTransformation=PasswordVisualTransformation(),enabled=!busy&&link==null)
    Button(enabled=!busy&&link==null&&state!=null&&TvWire.privateIp(ip)!=null&&pin.length==6,onClick={
        val address=ip;val pass=pin.toCharArray();pin="";busy=true;val expected=authority.generation();val ticket=++attempt
        scope.launch{try{
            val verified=withContext(Dispatchers.IO){vault.verify(pass)}
            if(ticket!=attempt||latest==null)return@launch
            val issued=authority.issue(expected,ProtectedScope.TV_LAN_DISPLAY,protectedActionTarget("tv-lan-send",address),verified,true)
            if(issued==null){message="Autorização central recusada.";return@launch}
            grant=issued
            var sender:TvLanSender?=null
            val created=TvLanSender(address,authority,issued,authority.securityContext()){m->main.post{if(link===sender){message=m;if(m.startsWith("Sessão")&&!m.startsWith("Sessão autenticada")||m.startsWith("Receptor indisponível"))stop()}}}
            sender=created;link=created;created.update(TvFrame.from(latest));created.start()
        }catch(e:CancellationException){throw e}catch(_:Exception){stop();message="Transmissão indisponível."}finally{pass.fill('\u0000');busy=false}}
    }){Text("Abrir sessão de pareamento")}
    link?.let{Text("Chave de uso único: "+it.code);Text("Expira após uma conexão ou 20 segundos. Não compartilhe fora da rede.")}
    OutlinedButton(onClick={stop();message="Transmissão encerrada."}){Text("Fechar sessão LAN")}
    Text(message)
}

package br.com.mundomagia.app
import android.os.Handler
import android.os.Looper
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.net.NetworkInterface

@Composable fun TvLanPanel(state:DuelState?,stopEpoch:Int,activity:androidx.activity.ComponentActivity){
    var ip by remember{mutableStateOf("")}
    var link by remember{mutableStateOf<TvLanSender?>(null)}
    var message by remember{mutableStateOf("Nenhuma transmissão LAN iniciada.")}
    val main=remember{Handler(Looper.getMainLooper())}
    fun stop(){link?.stop();link=null}
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,e->if(e==androidx.lifecycle.Lifecycle.Event.ON_STOP)stop()}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer);stop()}
    }
    LaunchedEffect(stopEpoch){stop()}
    LaunchedEffect(state,link){link?.update(TvFrame.from(state))}
    Text("Receptor Android TV em rede local",style=MaterialTheme.typography.titleMedium)
    Text("Instale o mesmo APK no Android TV compatível e abra Receptor Mundo Magia. Use o IP privado desta rede e a chave temporária. Sem envio de nomes, sem controle remoto, sem Cast universal.")
    OutlinedButton(onClick={
        val ips=runCatching{NetworkInterface.getNetworkInterfaces().toList().flatMap{it.inetAddresses.toList()}.mapNotNull{TvWire.privateIp(it.hostAddress.orEmpty())}.distinct()}.getOrDefault(emptyList())
        if(ips.size==1)ip=ips.single()
        message=if(ips.isEmpty())"Nenhum IP privado disponível." else "IPs locais: "+ips.joinToString(", ")
    },enabled=link==null){Text("Consultar IPs locais")}
    OutlinedTextField(value=ip,onValueChange={ip=it.take(15)},label={Text("IP privado do celular")},enabled=link==null)
    Button(enabled=link==null&&TvWire.privateIp(ip)!=null,onClick={
        var sender:TvLanSender?=null
        val created=TvLanSender(ip){m->main.post{if(link===sender){message=m;if(m.startsWith("Sessão de transmissão encerrada")||m.startsWith("Receptor indisponível"))link=null}}}
        sender=created;link=created;created.update(TvFrame.from(state));created.start()
    }){Text("Abrir sessão de pareamento")}
    link?.let{Text("Chave de uso único: "+it.code);Text("Expira após uma conexão ou 20 segundos. Não compartilhe fora da rede.")}
    OutlinedButton(onClick={stop();message="Transmissão encerrada."}){Text("Fechar sessão LAN")}
    Text(message)
}

package br.com.mundomagia.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import java.net.InetAddress
import java.net.Socket
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private class LanWifiScope(private val manager:ConnectivityManager,val network:Network,val local:String,val prefix:Int){
    fun active():Boolean=runCatching{
        val caps=manager.getNetworkCapabilities(network)?:return false
        manager.activeNetwork==network&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)&&
            manager.getLinkProperties(network)?.linkAddresses?.any{it.address.hostAddress==local&&it.prefixLength==prefix}==true
    }.getOrDefault(false)
    fun peer(address:InetAddress):Boolean=active()&&TvWire.privateIp(address.hostAddress.orEmpty())!=null&&
        WakePacket.broadcast(InetAddress.getByName(local).address,address.address,prefix)!=null
    fun bind(socket:Socket){check(active());network.bindSocket(socket)}
    companion object{
        fun current(context:Context):LanWifiScope?=runCatching{
            val manager=context.getSystemService(ConnectivityManager::class.java)?:return null
            val network=manager.activeNetwork?:return null
            val links=manager.getLinkProperties(network)?:return null
            val local=links.linkAddresses.singleOrNull{TvWire.privateIp(it.address.hostAddress.orEmpty())!=null&&it.prefixLength in 16..30}?:return null
            LanWifiScope(manager,network,checkNotNull(local.address.hostAddress),local.prefixLength).takeIf{it.active()}
        }.getOrNull()
    }
}

@Composable internal fun LanDuelPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    val main=remember{Handler(Looper.getMainLooper())}
    var link by remember{mutableStateOf<LanDuelLink?>(null)}
    var invitation by remember{mutableStateOf("")}
    var entered by remember{mutableStateOf("")}
    var pin by remember{mutableStateOf("")}
    var state by remember{mutableStateOf<DuelState?>(null)}
    var role by remember{mutableIntStateOf(-1)}
    var session by remember{mutableStateOf<Int?>(null)}
    var busy by remember{mutableStateOf(false)}
    var sentTurn by remember{mutableIntStateOf(-1)}
    var status by remember{mutableStateOf("Nenhuma partida Wi-Fi iniciada.")}
    val epoch by rememberUpdatedState(stopEpoch)
    fun clear(){link?.stop();link=null;invitation="";entered="";pin="";state=null;role=-1;session=null;sentTurn=-1}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)clear()}
    DisposableEffect(Unit){onDispose{link?.stop()}}
    LaunchedEffect(link){
        val current=link?:return@LaunchedEffect
        while(link===current){delay(500);if(!current.networkAvailable()){clear();status="Rede Wi-Fi alterada; partida encerrada.";break}}
    }
    fun begin(host:Boolean){
        val wifi=LanWifiScope.current(context)?:run{status="Rede Wi-Fi privada única indisponível; use a arena no mesmo aparelho.";return}
        val invite=if(host)null else LanDuelInvite.parse(entered)
        if(!host&&(invite==null||!wifi.peer(InetAddress.getByName(invite.host)))){invite?.secret?.fill(0);status="Convite inválido ou fora da mesma rede.";return}
        val pass=pin.toCharArray();entered="";pin="";state=null;invitation="";busy=true;onStopAll();val expected=stopEpoch+1;session=expected
        scope.launch{
            try{
                val authorized=withContext(Dispatchers.IO){vault.verify(pass)}
                if(authorized&&epoch==expected-1)withTimeoutOrNull(1000){snapshotFlow{epoch}.first{it!=expected-1}}
                if(!authorized||session!=expected||epoch!=expected||!wifi.active()){status="Autorização ou rede indisponível.";return@launch}
                role=if(host)0 else 1;sentTurn=-1
                var created:LanDuelLink?=null
                val next=LanDuelLink(role,{wifi.active()},{s->main.post{if(link===created){state=s;invitation=""}}},{message->main.post{
                    if(link===created){status=message;if(message.startsWith("Partida encerrada")||message.startsWith("Duelo concluído")){link=null;invitation=""}}
                }})
                created=next;link=next
                if(host)next.host(wifi.local,peerAllowed=wifi::peer,onInvite={code->main.post{if(link===created)invitation=code}})
                else next.guest(checkNotNull(invite),wifi::bind)
            }catch(e:CancellationException){throw e}
            catch(_:Exception){status="Falha ao iniciar partida local.";clear()}
            finally{pass.fill('\u0000');if(link==null)invite?.secret?.fill(0);busy=false}
        }
    }
    AccessibleSectionTitle("Duelo privado entre dois celulares")
    Text("Mesma rede Wi-Fi privada, sem internet ou servidor externo. O anfitrião cria um convite temporário que contém o certificado público e uma chave secreta. Transfira-o pessoalmente ao convidado; não publique o convite. Cada aparelho exige seu PIN. Sem identidade física de varinha ou ranking entre aparelhos.")
    if(link==null){
        OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável local")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
        Button(enabled=!busy&&pin.length==6,onClick={begin(true)}){Text("Criar partida Wi-Fi")}
        OutlinedTextField(entered,{entered=it.take(4096)},label={Text("Convite completo do anfitrião")},enabled=!busy,visualTransformation=PasswordVisualTransformation(),maxLines=3)
        OutlinedButton(enabled=!busy&&pin.length==6&&entered.isNotBlank(),onClick={begin(false)}){Text("Entrar na partida Wi-Fi")}
    }
    if(invitation.isNotEmpty())SelectionContainer{Text(invitation)}
    state?.let{s->
        Text("Jogador 1: "+s.first.life+" · Jogador 2: "+s.second.life+" · Turno "+s.turn)
        Text(when(s.outcome){DuelOutcome.FIRST_WINS->"Jogador 1 venceu";DuelOutcome.SECOND_WINS->"Jogador 2 venceu";DuelOutcome.DRAW->"Empate";null->if(s.turn%2==role)"Seu turno" else "Turno do outro jogador"})
        for(move in DuelMove.entries)OutlinedButton(enabled=link!=null&&s.outcome==null&&s.turn%2==role&&sentTurn!=s.turn,onClick={
            if(session==epoch&&link?.submit(move)==true)sentTurn=s.turn
        }){Text(when(move){DuelMove.ATTACK->"Ataque virtual";DuelMove.DEFEND->"Defender";DuelMove.REST->"Recuperar energia"})}
    }
    OutlinedButton(onClick={clear();status="Partida local encerrada."}){Text("Encerrar partida Wi-Fi")}
    Text(status)
}

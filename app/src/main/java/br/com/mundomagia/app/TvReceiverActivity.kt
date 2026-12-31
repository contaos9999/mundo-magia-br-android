package br.com.mundomagia.app
import androidx.compose.foundation.layout.fillMaxWidth
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*

class TvReceiverActivity:ComponentActivity(){
    private val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
    private var grant:ProtectedSessionAuthority.Grant?=null
    private var link:TvLanReceiver?=null
    private var frame by mutableStateOf<TvFrame?>(null)
    private val messageNotice=NoticeState("Aguardando conexão.")
    private var message by messageNotice
    private var connected by mutableStateOf(false)
    private val resultNotice=NoticeState("")
    private var resultMessage by resultNotice
    private var announcedResult:Pair<Int,Int>?=null
    private val emergencyNotice=NoticeState("")
    private var emergencyMessage by emergencyNotice
    private fun stopFromUI(){close();emergencyMessage="Transmissão encerrada. Nenhum novo quadro será aceito."}
    private fun renderFrame(value:TvFrame){
        frame=value
        val terminal=magicTvOutcome(value.result)
        val key=value.turn to value.result
        if(terminal==null){if(announcedResult!=null){announcedResult=null;resultMessage=""}}
        else if(announcedResult!=key){announcedResult=key;resultMessage=terminal}
    }
    private val main=Handler(Looper.getMainLooper())
    private fun close(){grant=null;authority.revokeAll();link?.stop();link=null;frame=null;connected=false;announcedResult=null;resultMessage=""}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        setContent{MaterialTheme(colorScheme=essentialColorScheme(),typography=essentialTypography()){Surface(Modifier.fillMaxSize()){
            MagicNoticeScope("tv-receiver",onEmergency=::stopFromUI){
            MagicNoticeViewport(Modifier.fillMaxSize()){
            var ip by remember{mutableStateOf("")};var code by remember{mutableStateOf("")}
            var pin by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
            val vault=remember{ParentPinVault(this@TvReceiverActivity)};val scope=rememberCoroutineScope()
            Column(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
                MagicHomeHeader(::stopFromUI)
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(12.dp)){
                AccessibleSectionTitle("Duelo na TV")
                MMBRSectionCard("Ligar ao celular") {
                OutlinedTextField(value=ip,onValueChange={ip=it.take(15)},label={Text("IP do celular")},enabled=!connected,modifier=androidx.compose.ui.Modifier.fillMaxWidth())
                OutlinedTextField(value=code,onValueChange={code=it.take(32)},label={Text("Chave que aparece no celular")},enabled=!connected,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth())
                OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável nesta TV")},enabled=!connected&&!busy,visualTransformation=PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth())
                }
                Button(enabled=!busy&&!connected&&TvWire.privateIp(ip)!=null&&code.length==32&&pin.length==6,onClick={
                    val wifi=LanWifiScope.current(this@TvReceiverActivity)
                    if(wifi==null||!wifi.peer(java.net.InetAddress.getByName(ip))){message="O celular não está neste Wi-Fi.";return@Button}
                    val secret=TvWire.parseKey(code)?:return@Button;code="";val pass=pin.toCharArray();pin="";val address=ip;close();busy=true;val expected=authority.generation()
                    scope.launch{var handedOff=false;try{
                        val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                        val target=protectedActionTarget("tv-lan-receive",address)
                        val issued=authority.issue(expected,ProtectedScope.TV_LAN_DISPLAY,target,verified,true)
                        if(issued==null){message="Autorização central recusada. Configure o PIN no aplicativo.";return@launch}
                        grant=issued;connected=true
                        var receiver:TvLanReceiver?=null
                        val security=authority.securityContext()
                        val created=TvLanReceiver(address,secret,authority,issued,security,wifi.tvGate(),{f->main.post{if(link===receiver&&authority.decisionForContext(issued,ProtectedScope.TV_LAN_DISPLAY,target,security)==PolicyDecision.ALLOW&&wifi.active())renderFrame(f)}},{m->main.post{if(link===receiver){message=tvStatus(m);if(!m.startsWith("Sessão autenticada"))close()}}})
                        receiver=created;link=created;handedOff=true;created.start()
                    }catch(e:CancellationException){throw e}catch(_:Exception){close();message="Conexão indisponível."}finally{if(!handedOff)secret.fill(0);pass.fill('\u0000');busy=false}}
                }){Text("Conectar")}
                frame?.let{f->
                    MagicArenaBoard("Jogador 1",f.life1,null,"Jogador 2",f.life2,null,f.turn,magicTvOutcome(f.result),"Em andamento")
                }
                NoticeText(message,revision=messageNotice.revision,persistent=busy||(!connected&&message=="Aguardando conexão."))
                NoticeText(resultMessage,revision=resultNotice.revision)
                NoticeText(emergencyMessage,revision=emergencyNotice.revision,critical=true,onAcknowledged={emergencyMessage=""})
                OutlinedButton(onClick={close();message="Desconectado."}){Text("Desconectar")}
                OutlinedButton(onClick={finish()}){Text("Sair")}
                }
            }
        }}}}}
    }
    override fun onStop(){close();super.onStop()}
}

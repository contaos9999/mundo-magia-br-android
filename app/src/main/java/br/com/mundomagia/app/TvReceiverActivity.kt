package br.com.mundomagia.app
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

class TvReceiverActivity:ComponentActivity(){
    private var link:TvLanReceiver?=null
    private var frame by mutableStateOf<TvFrame?>(null)
    private var message by mutableStateOf("Aguardando conexão.")
    private var connected by mutableStateOf(false)
    private val main=Handler(Looper.getMainLooper())
    private fun close(){link?.stop();link=null;frame=null;connected=false}
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState)
        setContent{MaterialTheme(colorScheme=darkColorScheme()){Surface(Modifier.fillMaxSize()){
            var ip by remember{mutableStateOf("")};var code by remember{mutableStateOf("")}
            Column(Modifier.safeDrawingPadding().padding(32.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp)){
                Text("Mundo Magia — Receptor TV",style=MaterialTheme.typography.headlineMedium)
                OutlinedTextField(value=ip,onValueChange={ip=it.take(15)},label={Text("IP do celular")},enabled=!connected)
                OutlinedTextField(value=code,onValueChange={code=it.take(32)},label={Text("Chave de sessão")},enabled=!connected,visualTransformation=PasswordVisualTransformation())
                Button(enabled=!connected&&TvWire.privateIp(ip)!=null&&code.length==32,onClick={
                    val secret=TvWire.parseKey(code)?:return@Button;code="";close();connected=true
                    var receiver:TvLanReceiver?=null
                    val created=TvLanReceiver(ip,secret,{f->main.post{if(link===receiver)frame=f}},{m->main.post{if(link===receiver){message=m;if(!m.startsWith("Sessão autenticada"))close()}}})
                    receiver=created;link=created;created.start()
                }){Text("Conectar")}
                frame?.let{f->
                    Text("Jogador 1: "+f.life1,style=MaterialTheme.typography.headlineMedium);LinearProgressIndicator(progress={f.life1/100f},modifier=Modifier.fillMaxWidth())
                    Text("Jogador 2: "+f.life2,style=MaterialTheme.typography.headlineMedium);LinearProgressIndicator(progress={f.life2/100f},modifier=Modifier.fillMaxWidth())
                    Text("Turno "+f.turn+" · "+when(f.result){1->"Jogador 1 venceu";2->"Jogador 2 venceu";3->"Empate";else->"Em andamento"})
                }
                Text(message)
                OutlinedButton(onClick={close();message="Desconectado."}){Text("Desconectar")}
                OutlinedButton(onClick={finish()}){Text("Sair")}
            }
        }}}
    }
    override fun onStop(){close();super.onStop()}
}

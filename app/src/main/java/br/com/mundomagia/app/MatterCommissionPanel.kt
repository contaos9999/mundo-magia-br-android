package br.com.mundomagia.app

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.mundomagia.domain.CommissioningGate
import com.google.android.gms.home.matter.Matter
import com.google.android.gms.home.matter.commissioning.CommissioningRequest
import kotlinx.coroutines.*

@Composable fun MatterCommissionPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit){
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    val gate=remember{CommissioningGate()}
    var pin by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
    var consent by remember{mutableStateOf(false)};var external by remember{mutableStateOf(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    val epoch by rememberUpdatedState(stopEpoch)
    var status by remember{mutableStateOf("Nenhum comissionamento iniciado.")}
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        external=false;busy=false;gate.revoke()
        status=if(result.resultCode==Activity.RESULT_OK)"Android retornou RESULT_OK para comissionamento. Controle pelo app não comprovado."
        else "Comissionamento cancelado ou não confirmado."
    }
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch&&!external){gate.revoke();consent=false;pin=""}}
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP&&!external){gate.revoke();consent=false;pin=""}}
        owner.lifecycle.addObserver(observer)
        onDispose{gate.revoke();owner.lifecycle.removeObserver(observer)}
    }
    Text("Matter — comissionamento Android",style=MaterialTheme.typography.titleLarge)
    Text("Fluxo do Google Play Services para a fabric local Android, sem Home Assistant. Pode usar serviços Google. Não cria fabric própria nem habilita controle, níveis, cenas ou descoberta no app. Confirme apenas dispositivo próprio; hub/Thread podem ser necessários.")
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo configurar equipamento próprio")})
    Button(enabled=!busy&&consent&&pin.length==6,onClick={
        val pass=pin.toCharArray();pin="";consent=false;busy=true;onStopAll();sessionEpoch=stopEpoch+1
        scope.launch{
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                if(sessionEpoch!=epoch||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)||!gate.arm(verified,true,SystemClock.elapsedRealtime())){
                    busy=false;status="Autorização recusada.";return@launch
                }
                status="Solicitando tela de configuração do Android."
                Matter.getCommissioningClient(context).commissionDevice(CommissioningRequest.builder().build())
                    .addOnSuccessListener{sender->
                        if(sessionEpoch==epoch&&owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)&&gate.consume(SystemClock.elapsedRealtime())){
                            try{external=true;launcher.launch(IntentSenderRequest.Builder(sender).build())}
                            catch(_:Exception){external=false;busy=false;status="Tela de comissionamento indisponível."}
                        }else{gate.revoke();busy=false;status="Autorização expirada ou cancelada."}
                    }
                    .addOnFailureListener{gate.revoke();busy=false;status="Serviço Matter indisponível ou solicitação recusada."}
            }catch(e:CancellationException){throw e}catch(_:Exception){gate.revoke();busy=false;status="Não foi possível iniciar comissionamento."}finally{pass.fill('\u0000')}
        }
    }){Text("Abrir configuração Matter")}
    OutlinedButton(enabled=!external,onClick={gate.revoke();sessionEpoch=null;pin="";consent=false;status="Autorização local revogada."}){Text("Revogar autorização local")}
    Text(status)
}

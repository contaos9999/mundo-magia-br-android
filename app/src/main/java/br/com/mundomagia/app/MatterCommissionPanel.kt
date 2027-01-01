package br.com.mundomagia.app

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import br.com.mundomagia.domain.*
import com.google.android.gms.home.matter.Matter
import com.google.android.gms.home.matter.commissioning.CommissioningRequest
import kotlinx.coroutines.*

@Composable fun MatterCommissionPanel(stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority,onJoined:()->Unit={}){
    var joined by remember{mutableStateOf(false)}
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val device=LocalDeviceOwner.current
    val scope=rememberCoroutineScope()
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var security by remember{mutableStateOf<SecurityContext?>(null)}
    var busy by remember{mutableStateOf(false)}
    var external by remember{mutableStateOf(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    fun cancel(){val old=grant;grant=null;security=null;sessionEpoch=null;authority.revoke(old)}
    val statusNotice=remember{NoticeState("Nenhuma lâmpada juntada ainda.") };var status by statusNotice
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        external=false;busy=false;cancel()
        joined=result.resultCode==Activity.RESULT_OK
        status=if(result.resultCode==Activity.RESULT_OK)"O celular guardou a lâmpada!"
        else "A lâmpada não foi guardada. Você pode tentar de novo."
    }
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch&&!external){cancel();busy=false}}
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP&&!external){cancel();busy=false}}
        owner.lifecycle.addObserver(observer)
        onDispose{cancel();owner.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(grant){
        val issued=grant?:return@LaunchedEffect
        val access=ProtectedScope.MATTER_PLATFORM_COMMISSION
        val bound=protectedActionTarget("google-platform","launch-commissioning")
        val captured=security
        while(grant===issued&&!external&&authority.decisionForContext(issued,access,bound,captured)==PolicyDecision.ALLOW)delay(100)
        if(grant===issued&&!external){cancel();busy=false;status="O tempo acabou. Um adulto pode começar de novo."}
    }
    AccessibleSectionTitle("Juntar uma lâmpada nova",large=false)
    MagicStepGuide("new_lamp",newLampSteps)
    MagicGuidance("Chame um adulto. O celular abre a câmera para ler o código.",details="A lâmpada precisa ser da sua casa. Depois do código, escolha o Google Home na tela do celular: é por ele que ela acende aqui. Fluxo do Google Play Services para a fabric local Android, sem Home Assistant. Pode usar serviços Google. Não cria fabric própria nem habilita controle, níveis, cenas ou descoberta no app. Confirme apenas dispositivo próprio; hub/Thread podem ser necessários.")
    Button(enabled=!busy,modifier=Modifier.fillMaxWidth().heightIn(min=64.dp),onClick={
        busy=true
        scope.launch{
            var expected:Int?=null
            try{
                val answer=device.confirm("Juntar uma lâmpada nova")
                if(answer!=DeviceOwnerAnswer.CONFIRMED){busy=false;status=answer.message;return@launch}
                onStopAll();val current=authority.generation();expected=current;sessionEpoch=current
                val access=ProtectedScope.MATTER_PLATFORM_COMMISSION
                val bound=protectedActionTarget("google-platform","launch-commissioning")
                val issued=authority.issue(current,access,bound,true,deviceVerified=true)
                val captured=authority.securityContext()
                grant=issued;security=captured
                if(issued==null||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)||
                    !authority.beginOnceForContext(issued,access,bound,captured)){
                    cancel();busy=false;status="Autorização recusada.";return@launch
                }
                status="Abrindo a tela do celular..."
                val started=authority.dispatchForContext(issued,access,bound,captured){
                    Matter.getCommissioningClient(context).commissionDevice(CommissioningRequest.builder().build())
                        .addOnSuccessListener{sender->
                            if(grant===issued){
                                try{
                                    val launched=authority.dispatchForContext(issued,access,bound,captured){
                                        if(!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))false
                                        else{external=true;launcher.launch(IntentSenderRequest.Builder(sender).build());true}
                                    }
                                    if(!launched){cancel();busy=false;status="O tempo acabou. Um adulto pode começar de novo."}
                                }catch(_:Exception){external=false;cancel();busy=false;status="A tela do celular não abriu. Tente de novo."}
                            }
                        }
                        .addOnFailureListener{if(grant===issued){cancel();busy=false;status="Este celular não abriu o serviço Matter. Um adulto pode atualizar o Google Play Services."}}
                    true
                }
                if(!started){cancel();busy=false;status="O pedido foi parado."}
            }catch(e:CancellationException){throw e}catch(_:Exception){if(sessionEpoch==expected){cancel();busy=false;status="Não deu para começar. Tente de novo."}}
        }
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Ler o código da lâmpada")}
    if(joined)Button(onClick=onJoined,modifier=Modifier.fillMaxWidth().heightIn(min=64.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Ver a lâmpada no Google Home")}
    if(busy||external)OutlinedButton(enabled=!external,onClick={cancel();busy=false;sessionEpoch=null;status="Cancelado. Se a tela do celular já abriu, feche também por lá."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||external)
}

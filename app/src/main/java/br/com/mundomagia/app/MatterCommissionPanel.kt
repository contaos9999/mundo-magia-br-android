package br.com.mundomagia.app

import android.app.Activity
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
import br.com.mundomagia.domain.*
import com.google.android.gms.home.matter.Matter
import com.google.android.gms.home.matter.commissioning.CommissioningRequest
import kotlinx.coroutines.*

@Composable fun MatterCommissionPanel(vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,authority:ProtectedSessionAuthority){
    val context=LocalContext.current
    val owner=LocalLifecycleOwner.current
    val scope=rememberCoroutineScope()
    var grant by remember{mutableStateOf<ProtectedSessionAuthority.Grant?>(null)}
    var security by remember{mutableStateOf<SecurityContext?>(null)}
    var pin by remember{mutableStateOf("")};var busy by remember{mutableStateOf(false)}
    var consent by remember{mutableStateOf(false)};var external by remember{mutableStateOf(false)}
    var sessionEpoch by remember{mutableStateOf<Int?>(null)}
    fun cancel(){val old=grant;grant=null;security=null;sessionEpoch=null;authority.revoke(old)}
    val statusNotice=remember{NoticeState("Nenhum comissionamento iniciado.") };var status by statusNotice
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){result->
        external=false;busy=false;cancel()
        status=if(result.resultCode==Activity.RESULT_OK)"Android retornou RESULT_OK para comissionamento. Controle pelo app não comprovado."
        else "Comissionamento cancelado ou não confirmado."
    }
    LaunchedEffect(stopEpoch){if(sessionEpoch!=stopEpoch&&!external){cancel();busy=false;consent=false;pin=""}}
    DisposableEffect(owner){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP&&!external){cancel();busy=false;consent=false;pin=""}}
        owner.lifecycle.addObserver(observer)
        onDispose{cancel();owner.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(grant){
        val issued=grant?:return@LaunchedEffect
        val access=ProtectedScope.MATTER_PLATFORM_COMMISSION
        val bound=protectedActionTarget("google-platform","launch-commissioning")
        val captured=security
        while(grant===issued&&!external&&authority.decisionForContext(issued,access,bound,captured)==PolicyDecision.ALLOW)delay(100)
        if(grant===issued&&!external){cancel();busy=false;status="Autorização local expirada ou revogada."}
    }
    AccessibleSectionTitle("Matter — comissionamento Android",large=true)
    Text("Fluxo do Google Play Services para a fabric local Android, sem Home Assistant. Pode usar serviços Google. Não cria fabric própria nem habilita controle, níveis, cenas ou descoberta no app. Confirme apenas dispositivo próprio; hub/Thread podem ser necessários.")
    MMBRSectionCard("Autorizar pareamento") {
    OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation(), shape = MMBRControlShape)
    FilterChip(selected=consent,enabled=!busy,onClick={consent=!consent},label={Text("Autorizo configurar equipamento próprio")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    Button(enabled=!busy&&consent&&pin.length==6,onClick={
        val pass=pin.toCharArray();pin="";consent=false;busy=true;onStopAll();val expected=authority.generation();sessionEpoch=expected
        scope.launch{
            try{
                val verified=withContext(Dispatchers.IO){vault.verify(pass)}
                if(sessionEpoch!=expected)return@launch
                val access=ProtectedScope.MATTER_PLATFORM_COMMISSION
                val bound=protectedActionTarget("google-platform","launch-commissioning")
                val issued=authority.issue(expected,access,bound,verified&&sessionEpoch==expected,true)
                val captured=authority.securityContext()
                grant=issued;security=captured
                if(issued==null||!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)||
                    !authority.beginOnceForContext(issued,access,bound,captured)){
                    cancel();busy=false;status="Autorização recusada.";return@launch
                }
                status="Solicitando tela de configuração do Android."
                val started=authority.dispatchForContext(issued,access,bound,captured){
                    Matter.getCommissioningClient(context).commissionDevice(CommissioningRequest.builder().build())
                        .addOnSuccessListener{sender->
                            if(grant===issued){
                                try{
                                    val launched=authority.dispatchForContext(issued,access,bound,captured){
                                        if(!owner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))false
                                        else{external=true;launcher.launch(IntentSenderRequest.Builder(sender).build());true}
                                    }
                                    if(!launched){cancel();busy=false;status="Autorização expirada ou cancelada."}
                                }catch(_:Exception){external=false;cancel();busy=false;status="Tela de comissionamento indisponível."}
                            }
                        }
                        .addOnFailureListener{if(grant===issued){cancel();busy=false;status="Serviço Matter indisponível ou solicitação recusada."}}
                    true
                }
                if(!started){cancel();busy=false;status="Autorização revogada."}
            }catch(e:CancellationException){throw e}catch(_:Exception){if(sessionEpoch==expected){cancel();busy=false;status="Não foi possível iniciar comissionamento."}}finally{pass.fill('\u0000')}
        }
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Abrir configuração Matter")}
    OutlinedButton(enabled=!external,onClick={cancel();busy=false;sessionEpoch=null;pin="";consent=false;status="Autorização local revogada; solicitação já encaminhada pode prosseguir fora do app."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Revogar autorização local")}
    NoticeText(status,revision=statusNotice.revision,persistent=busy||external||status !in setOf("Autorização local expirada ou revogada.","Autorização recusada.","Autorização expirada ou cancelada.","Tela de comissionamento indisponível.","Serviço Matter indisponível ou solicitação recusada.","Autorização revogada.","Não foi possível iniciar comissionamento."))
}

package br.com.mundomagia.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay

@Composable fun CameraEffectsPanel(activity:ComponentActivity,stopEpoch:Int,onStart:()->Unit,authority:ProtectedSessionAuthority,motionAllowed:Boolean){
    var requestedContext by remember{mutableStateOf<SecurityContext?>(null)}
    val currentMotion by rememberUpdatedState(motionAllowed)
    fun allowed(security:SecurityContext?)=authority.cameraAccessAllowed(security,currentMotion,
        activity.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED,
        activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    val opened=requestedContext!=null&&allowed(requestedContext)
    val messageNotice=remember{NoticeState("Câmera desligada.") };var message by messageNotice
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->message=if(ok)"Permissão concedida. Toque novamente para abrir a câmera." else "Câmera recusada; modo 2D permanece disponível."}
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE)requestedContext=null}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(stopEpoch,requestedContext){
        val security=requestedContext?:return@LaunchedEffect
        while(requestedContext==security){
            if(!allowed(security)){requestedContext=null;message="Contexto ou câmera indisponível; modo 2D disponível.";break}
            delay(50)
        }
    }
    Text("Efeitos sobre a câmera — prévia",style=MaterialTheme.typography.titleLarge)
    MagicGuidance("Veja a magia na câmera. Fique parado, sem andar olhando para a tela.",details="Sobreposição 2D na imagem ao vivo, sem gravação, foto ou rastreamento espacial. Não caminhe olhando pela tela.")
    MMBROptionGrid(listOf(0,1)) { action ->
        when(action) {
            0 -> { Button(enabled=!opened,onClick={onStart();val security=authority.securityContext();if(!currentMotion||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY||!activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){message="Contexto de câmera indisponível.";return@Button};if(allowed(security))requestedContext=security else if(activity.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.CAMERA)}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Abrir câmera local")} }
            1 -> { OutlinedButton(enabled=opened,onClick={requestedContext=null;message="Câmera encerrada."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Fechar câmera")} }
            else -> Unit
        }
    }
    if(opened){
        val controller=remember{LifecycleCameraController(activity).apply{setEnabledUseCases(0)}}
        DisposableEffect(controller){
            try{check(allowed(requestedContext));controller.bindToLifecycle(activity);message="Prévia solicitada; verifique a imagem."}catch(_:Exception){requestedContext=null;message="Câmera indisponível; utilize o modo 2D."}
            onDispose{controller.unbind()}
        }
        val color=MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxWidth().height(240.dp)){
            AndroidView(factory={ctx->PreviewView(ctx).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE;this.controller=controller}},modifier=Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()){val r=size.minDimension*0.28f;drawCircle(color.copy(alpha=.35f),r,center);drawCircle(color,r,center,style=Stroke(4.dp.toPx()));drawCircle(color,r*.55f,center,style=Stroke(2.dp.toPx()))}
        }
    }
    NoticeText(message,revision=messageNotice.revision,persistent=false)
}

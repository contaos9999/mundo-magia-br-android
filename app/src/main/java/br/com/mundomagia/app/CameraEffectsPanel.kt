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

@Composable fun CameraEffectsPanel(activity:ComponentActivity,stopEpoch:Int,onStart:()->Unit){
    var opened by remember{mutableStateOf(false)}
    var message by remember{mutableStateOf("Câmera desligada.")}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->message=if(ok)"Permissão concedida. Toque novamente para abrir a câmera." else "Câmera recusada; modo 2D permanece disponível."}
    LaunchedEffect(stopEpoch){opened=false}
    Text("Efeitos sobre a câmera — prévia",style=MaterialTheme.typography.titleLarge)
    Text("Sobreposição 2D na imagem ao vivo, sem gravação, foto ou rastreamento espacial. Não caminhe olhando pela tela.")
    Button(enabled=!opened,onClick={onStart();if(activity.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED)opened=true else permission.launch(Manifest.permission.CAMERA)}){Text("Abrir câmera local")}
    OutlinedButton(enabled=opened,onClick={opened=false;message="Câmera encerrada."}){Text("Fechar câmera")}
    if(opened){
        val controller=remember{LifecycleCameraController(activity).apply{setEnabledUseCases(0)}}
        DisposableEffect(controller){
            try{controller.bindToLifecycle(activity);message="Prévia solicitada; verifique a imagem."}catch(_:Exception){message="Câmera indisponível; utilize o modo 2D."}
            onDispose{controller.unbind()}
        }
        val color=MaterialTheme.colorScheme.primary
        Box(Modifier.fillMaxWidth().height(240.dp)){
            AndroidView(factory={ctx->PreviewView(ctx).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE;this.controller=controller}},modifier=Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()){val r=size.minDimension*0.28f;drawCircle(color.copy(alpha=.35f),r,center);drawCircle(color,r,center,style=Stroke(4.dp.toPx()));drawCircle(color,r*.55f,center,style=Stroke(2.dp.toPx()))}
        }
    }
    Text(message)
}

package br.com.mundomagia.app
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import android.content.pm.PackageManager

@Composable fun LocalSpeechPanel(lab:LocalSpeechLab,onStart:()->Unit,minConfidence:Double=.85){
    val context=LocalContext.current
    var permissionStatus by remember{mutableStateOf("")}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->permissionStatus=if(ok)"Permissão concedida. Toque novamente para iniciar a escuta." else "Microfone não autorizado."}
    AccessibleSectionTitle("Treino de voz local — experimental",large=true)
    Text("Uma escuta de até 10 segundos, sem guardar áudio ou transcrição. Nenhum comando físico.")
    Button(enabled=!lab.listening&&!lab.speaking,onClick={
        onStart()
        if(context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)==PackageManager.PERMISSION_GRANTED)lab.listenWithThreshold(minConfidence) else permission.launch(Manifest.permission.RECORD_AUDIO)
    }){Text("Ouvir um feitiço")}
    OutlinedButton(onClick={lab.stop()}){Text("Parar áudio e microfone")}
    Text(lab.status);if(permissionStatus.isNotBlank())Text(permissionStatus)
}

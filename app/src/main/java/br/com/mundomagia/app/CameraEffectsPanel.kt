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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay

private const val CRYSTALS="CRYSTALS"
/** Android stops asking after some refusals; then only the settings of the phone can turn the camera on. */
internal const val CAMERA_BLOCKED="A câmera está desligada para este aplicativo. Um adulto pode ligar nas configurações do celular, em Permissões."
internal fun cameraRefusal(activity:android.app.Activity?)=if(activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA)==false)CAMERA_BLOCKED else CAMERA_OFF
internal const val CAMERA_OFF="A câmera ficou desligada. A caça aos símbolos funciona sem ela."

/** How to hold the phone, shown before any camera opens. */
internal val holdPhoneSteps=listOf(
    MagicStep("Fique parado em um lugar livre."){phase->
        drawOval(Color(0xFF3A6B50),Offset(size.width*.2f,size.height*.8f),androidx.compose.ui.geometry.Size(size.width*.6f,size.height*.14f))
        val p=Pen(this,Offset(center.x,center.y+4),size.height/110f)
        p.shape(Color(0xFF7DB8FF),0f,-14f,20f,34f,-20f,34f);p.dot(Color(0xFFF1D3B3),0f,-24f,12f)
        p.line(Color(0xFFF1D3B3),-8f,0f,16f,-8f,5f);p.box(Color(0xFFB89A58),14f,-18f,9f,16f)
        repeat(3){i->p.ring(Color(0xFFFFD27E).copy(alpha=(1f-(phase+i/3f)%1f)*.6f),0f,34f,6f+12f*((phase+i/3f)%1f),1.5f)}
    },
    MagicStep("Segure o celular com as duas mãos."){phase->heldPhone(0f,phase)},
    MagicStep("Mexa devagar e procure a magia."){phase->heldPhone(kotlin.math.sin(phase*2*Math.PI.toFloat())*22f,phase)},
)
private fun DrawScope.heldPhone(move:Float,phase:Float){
    val p=Pen(this,Offset(center.x+move*size.height/110f,center.y),size.height/110f)
    val skin=Color(0xFFF1D3B3)
    p.box(Color(0xFFB89A58),-42f,-27f,84f,54f);p.box(Color(0xFF12305A),-37f,-22f,74f,44f)
    effectDrawing(LocalVisualEffect.LIGHT,p.at(0f,0f),size.height*.15f,phase)
    p.oval(skin,-45f,6f,20f,34f);p.oval(skin,45f,6f,20f,34f);p.line(skin,-42f,-6f,-30f,-10f,7f);p.line(skin,42f,-6f,30f,-10f,7f)
}

/** The crystals mission is its own window because ARCore owns the camera there. */
@Composable internal fun SpatialMissionEntry(onStart:()->Unit,authority:ProtectedSessionAuthority){
    val context=androidx.compose.ui.platform.LocalContext.current
    val activity=remember(context){generateSequence(context){(it as? android.content.ContextWrapper)?.baseContext}.filterIsInstance<android.app.Activity>().firstOrNull()}
    var complete by rememberSaveable{mutableStateOf(false)}
    var requesting by remember{mutableStateOf(false)}
    val notice=remember{NoticeState("")};var message by notice
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        requesting=false;message=if(granted)"Pronto! Toque de novo em Procurar cristais." else cameraRefusal(activity)}
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()){
        if(it.resultCode==android.app.Activity.RESULT_OK){complete=true;message="Nova conquista: missão dos cristais concluída!"}
        else message=it.data?.getStringExtra("mmbr.ar.fallback")?.take(500)?:""
    }
    Button(enabled=!requesting,onClick={
        onStart()
        if(authority.decisionForLocalContext(authority.securityContext())!=PolicyDecision.LOCAL_ONLY)message="Não deu para abrir. Tente de novo."
        else if(context.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED){
            requesting=true
            try{permission.launch(Manifest.permission.CAMERA)}catch(_:Exception){requesting=false;message=CAMERA_OFF}
        }else{message="";launcher.launch(android.content.Intent(context,SpatialArActivity::class.java))}
    },modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Procurar cristais")}
    if(complete)MMBRSectionCard("Missão dos cristais concluída."){MagicAchievementSeal(true)}
    NoticeText(message,revision=notice.revision)
}

@Composable fun CameraEffectsPanel(activity:ComponentActivity,stopEpoch:Int,onStart:()->Unit,authority:ProtectedSessionAuthority,motionAllowed:Boolean){
    var requestedContext by remember{mutableStateOf<SecurityContext?>(null)}
    val currentMotion by rememberUpdatedState(motionAllowed)
    fun allowed(security:SecurityContext?)=authority.cameraAccessAllowed(security,currentMotion,
        activity.checkSelfPermission(Manifest.permission.CAMERA)==PackageManager.PERMISSION_GRANTED,
        activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))
    val opened=requestedContext!=null&&allowed(requestedContext)
    val messageNotice=remember{NoticeState("") };var message by messageNotice
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->message=if(ok)"Pronto! Toque de novo em Abrir a câmera." else cameraRefusal(activity)}
    DisposableEffect(activity){
        val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_PAUSE)requestedContext=null}
        activity.lifecycle.addObserver(observer);onDispose{activity.lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(stopEpoch,requestedContext){
        val security=requestedContext?:return@LaunchedEffect
        while(requestedContext==security){
            if(!allowed(security)){requestedContext=null;message="A câmera fechou.";break}
            delay(50)
        }
    }
    var choice by rememberSaveable{mutableStateOf<String?>(null)}
    val effect=LocalVisualEffect.entries.firstOrNull{it.name==choice}
    val wide=Modifier.fillMaxWidth().heightIn(min=56.dp)
    if(choice==null){
        AccessibleSectionTitle("Qual magia você quer ver?",large=false)
        MagicGuidance("Ela aparece na câmera.",details="As três primeiras aparecem sobre a imagem da câmera, sem gravar nem tirar foto. A missão dos cristais usa o ARCore e fixa objetos no lugar, só neste celular.")
        PictureGrid(LocalVisualEffect.entries.map{it.name}+CRYSTALS){id->
            val picture=LocalVisualEffect.entries.firstOrNull{it.name==id}
            PictureCard(picture?.let(::effectName)?:"Cristais na sala",{choice=id;message=""}){
                if(picture!=null)EffectPicture(picture,Modifier.size(92.dp)) else PictureTile(AdventurePicture.STAR,Modifier.size(92.dp))
            }
        }
        NoticeText(message,revision=messageNotice.revision)
        return
    }
    if(!opened){
        MagicStepGuide("camera_magic",holdPhoneSteps)
        if(effect==null)SpatialMissionEntry(onStart,authority)
        else Button(onClick={onStart();val security=authority.securityContext();if(!currentMotion||authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY||!activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){message="A câmera não abriu. Tente de novo.";return@Button};if(allowed(security))requestedContext=security else if(activity.checkSelfPermission(Manifest.permission.CAMERA)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.CAMERA)},
            modifier=wide,shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Abrir a câmera")}
    }
    if(effect!=null)if(opened){
        val controller=remember{LifecycleCameraController(activity).apply{setEnabledUseCases(0)}}
        DisposableEffect(controller){
            try{check(allowed(requestedContext));controller.bindToLifecycle(activity);message=""}catch(_:Exception){requestedContext=null;message=CAMERA_OFF}
            onDispose{controller.unbind()}
        }
        val phase=scenePhase(motionAllowed,3_600)
        MagicGuidance("Fique parado e olhe a magia.")
        Box(Modifier.fillMaxWidth().height(400.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))){
            AndroidView(factory={ctx->PreviewView(ctx).apply{implementationMode=PreviewView.ImplementationMode.COMPATIBLE;this.controller=controller}},modifier=Modifier.fillMaxSize())
            Canvas(Modifier.fillMaxSize()){effectDrawing(effect,center,size.minDimension*.34f,phase.value)}
        }
        Button(onClick={requestedContext=null},modifier=wide,shape=MMBRControlShape,colors=mmbrPrimaryColors()){Text("Fechar a câmera")}
    }
    OutlinedButton(onClick={requestedContext=null;message="";choice=null},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=MMBRControlShape,colors=mmbrSecondaryColors()){Text("Escolher outra magia")}
    NoticeText(message,revision=messageNotice.revision,persistent=false)
}

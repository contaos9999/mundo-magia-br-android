package br.com.mundomagia.app
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay

@Composable internal fun VirtualSpellInputPanel(profile:String,step:String,options:Set<String>,enabled:Boolean,speech:LocalSpeechLab,stopEpoch:Int,onStopAll:()->Unit,minimum:Double,onAnswer:(String)->Unit){
    if(options.isEmpty())return
    val ctx=LocalContext.current
    var gate by remember(profile,step){mutableStateOf<VirtualSpellInput?>(null)}
    var session by remember(profile,step){mutableStateOf<Int?>(null)}
    var status by remember(profile,step){mutableStateOf("Resposta por voz local opcional.")}
    val currentEpoch by rememberUpdatedState(stopEpoch)
    val currentStep by rememberUpdatedState(step)
    val currentProfile by rememberUpdatedState(profile)
    val currentEnabled by rememberUpdatedState(enabled)
    val answer by rememberUpdatedState(onAnswer)
    fun close(){gate?.close();gate=null;session=null}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){status=if(it)"Permissão concedida. Inicie a escuta novamente." else "Microfone recusado; use os botões."}
    LaunchedEffect(stopEpoch,enabled){if(gate!=null&&(session!=stopEpoch||!enabled)){close();status="Escuta encerrada."}}
    LaunchedEffect(gate){val pending=gate;if(pending!=null){delay(12000);if(gate===pending){if(session==currentEpoch)speech.stop();close();status="Sem resposta confirmada; tente novamente."}}}
    DisposableEffect(profile,step){onDispose{if(gate!=null&&session==currentEpoch)speech.stop();gate?.close()}}
    OutlinedButton(enabled=enabled&&gate==null&&!speech.speaking&&!speech.listening,onClick={
        if(ctx.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.RECORD_AUDIO);return@OutlinedButton}
        onStopAll();session=stopEpoch+1
        val pending=VirtualSpellInput(profile,step,options,SystemClock.elapsedRealtime(),minimum)
        gate=pending;status="Diga uma das opções. Apenas jogo virtual."
        speech.listenWithThreshold(minimum){spell,score->
            val accepted=if(gate===pending)pending.accept(spell.id,score.toDouble(),SystemClock.elapsedRealtime(),currentProfile,currentStep,currentEnabled&&session==currentEpoch)else null
            close()
            if(accepted!=null){status="Resposta de jogo reconhecida.";answer(accepted)}else status="Resposta não confirmada; nenhuma penalidade."
        }
    }){Text("Responder com voz local")}
    if(gate!=null)TextButton(onClick={if(session==currentEpoch)speech.stop();close();status="Escuta cancelada."}){Text("Cancelar escuta do jogo")}
    Text(status)
}

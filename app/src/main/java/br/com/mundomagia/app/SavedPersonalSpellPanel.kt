package br.com.mundomagia.app
import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable fun SavedPersonalSpellPanel(profile:String,spells:List<PersonalSpell>,speech:LocalSpeechLab,stopEpoch:Int,onStopAll:()->Unit){
    if(spells.isEmpty())return
    val context=LocalContext.current
    var enabled by remember(profile){mutableStateOf(true)}
    var selected by remember(profile){mutableStateOf(spells.first().id)}
    var mode by remember(profile){mutableStateOf(PersonalMode.TOUCH)}
    var run by remember(profile){mutableStateOf<PersonalRecognition?>(null)}
    var session by remember(profile){mutableStateOf<Int?>(null)}
    var count by remember(profile){mutableIntStateOf(0)}
    var effect by remember(profile){mutableStateOf<PersonalVirtualConfirmation?>(null)}
    var status by remember(profile){mutableStateOf("Escolha um feitiço salvo para praticar.")}
    val epoch by rememberUpdatedState(stopEpoch)
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){ok->status=if(ok)"Permissão concedida. Inicie novamente." else "Microfone recusado. Use o toque."}
    fun clear(){run?.cancel();run=null;session=null;count=0;effect=null}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)clear()}
    LaunchedEffect(spells){clear();if(spells.none{it.id==selected})selected=spells.first().id}
    DisposableEffect(profile){onDispose{run?.cancel();speech.stop()}}
    LaunchedEffect(session){
        if(session!=null){delay(30000);if(run!=null){clear();speech.stop();status="Tempo de treino encerrado."}}
    }
    fun accept(result:PersonalVirtualConfirmation?){
        if(result!=null&&session==epoch){effect=result;run=null;status="Feitiço pessoal reconhecido. Somente efeito virtual."}
    }
    AccessibleSectionTitle("Praticar feitiços pessoais salvos")
    Text("Treino por toque, voz local ou ambos. O vocabulário residencial não é utilizado e nenhum comando físico é produzido.")
    FilterChip(selected=enabled,onClick={enabled=!enabled;clear();speech.stop()},label={Text("Reconhecimento personalizado habilitado")})
    for(s in spells)FilterChip(selected=selected==s.id,enabled=enabled&&run==null,onClick={selected=s.id;effect=null},label={Text(s.name)})
    for(m in PersonalMode.entries)FilterChip(selected=m==mode,enabled=enabled&&run==null,onClick={mode=m;effect=null},label={Text(when(m){PersonalMode.TOUCH->"Toque";PersonalMode.VOICE->"Voz";PersonalMode.BOTH->"Voz e toque"})})
    Button(enabled=enabled&&run==null&&!speech.speaking&&!speech.listening,onClick={
        val current=PersonalModelPort.open(enabled,profile,spells,selected,mode,SystemClock.elapsedRealtime())?:run{status="Modelo pessoal indisponível.";return@Button}
        if(mode!=PersonalMode.TOUCH&&context.checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){permission.launch(Manifest.permission.RECORD_AUDIO);return@Button}
        onStopAll();session=stopEpoch+1;count=0;effect=null
        run=current
        status="Sessão virtual iniciada."
    }){Text("Iniciar prática pessoal")}
    val current=run
    if(enabled&&current!=null&&session==epoch){
        if(mode!=PersonalMode.TOUCH)OutlinedButton(enabled=!speech.listening&&!speech.speaking,onClick={
            speech.listenPersonal(enabled,profile,spells){recognized,_->
                if(session==epoch&&run===current){
                    val result=current.voice(recognized,SystemClock.elapsedRealtime(),profile,speech.speaking)
                    if(recognized.id!=selected){clear();status="Nome diferente; reinicie o treino."}
                    else{accept(result);if(result==null)status="Voz aceita; conclua os gestos."}
                }
            }
        }){Text("Ouvir nome pessoal")}
        if(mode!=PersonalMode.VOICE&&count<2)key(count){
            TouchTrainingPad(current.expected,!speech.listening&&!speech.speaking,onStart={},onComplete={points->
                if(session==epoch&&run===current){
                    val now=SystemClock.elapsedRealtime()
                    val cal=MotionCalibrator.calibrate(profile,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                    val c=TrajectoryRecognizer.recognize(GestureTrace(profile,Source.SIMULATED,points,true),cal,now,.90)
                    val before=current.gestures
                    val result=current.touch(c,Source.SIMULATED,now,profile,speech.speaking)
                    count=current.gestures
                    if(count<=before){clear();status="Traçado recusado. Reinicie o treino."}else{accept(result);if(result==null)status="Gesto aceito; continue o treino."}
                }
            })
        }
        Text(speech.status)
        OutlinedButton(onClick={clear();speech.stop();status="Prática encerrada."}){Text("Cancelar prática")}
    }
    effect?.let{result->
        val color=MaterialTheme.colorScheme.primary
        val desc=when(result.effect){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"}
        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics{contentDescription=desc}){
            val radius=size.minDimension*.32f
            when(result.effect){
                PersonalEffect.STAR->{val path=Path();for(i in 0..9){val a=i*PI/5-PI/2;val rr=if(i%2==0)radius else radius*.42f;val x=center.x+(cos(a)*rr).toFloat();val y=center.y+(sin(a)*rr).toFloat();if(i==0)path.moveTo(x,y)else path.lineTo(x,y)};path.close();drawPath(path,color)}
                PersonalEffect.SHIELD->{drawCircle(color.copy(alpha=.25f),radius,center);drawCircle(color,radius,center,style=Stroke(4.dp.toPx()))}
                PersonalEffect.FLOWER->{for(i in 0..5){val a=i*PI/3;drawCircle(color,radius*.45f,Offset(center.x+(cos(a)*radius*.7).toFloat(),center.y+(sin(a)*radius*.7).toFloat()))};drawCircle(color.copy(alpha=.7f),radius*.25f,center)}
            }
        }
        Text(desc)
    }
    Text(status)
}

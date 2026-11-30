package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import java.util.UUID

@Composable fun PersonalSpellPanel(db:LocalDatabase,profile:ProfileRow,vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,speech:LocalSpeechLab){
    val scope=rememberCoroutineScope()
    val epoch by rememberUpdatedState(stopEpoch)
    var rows by remember{mutableStateOf<List<PersonalSpell>>(emptyList())}
    var ready by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var name by remember{mutableStateOf("")};var first by remember{mutableStateOf(LabGesture.UP)};var second by remember{mutableStateOf(LabGesture.CIRCLE)}
    var effect by remember{mutableStateOf(PersonalEffect.STAR)};var pin by remember{mutableStateOf("")}
    var practice by remember{mutableStateOf<PersonalEnrollment?>(null)}
    var expected by remember{mutableStateOf(LabGesture.UP)}
    var count by remember{mutableIntStateOf(0)}
    var draft by remember{mutableStateOf<PersonalSpell?>(null)}
    var session by remember{mutableStateOf<Int?>(null)}
    var status by remember{mutableStateOf("Carregando feitiços pessoais.")}
    suspend fun reload(){
        val data=db.dao().personalSpells(profile.id)
        require(PersonalSpellStore.validRows(data));rows=data.map(PersonalSpellStore::checked);ready=true
    }
    fun cancel(){practice?.cancel();practice=null;draft=null;count=0;session=null;pin=""}
    LaunchedEffect(db,profile.id){try{reload();status="Crie um feitiço de treino."}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;status="Dados incompatíveis; nenhum dado alterado."}}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    AccessibleSectionTitle("Feitiços personalizados de treino")
    Text("Crie nome, sequência de dois gestos e efeito virtual. Demonstre a sequência duas vezes. Após salvar, pratique por toque ou voz local, somente virtual. Não habilita varinha ou automação.")
    OutlinedTextField(name,{name=it.take(40);cancel()},label={Text("Nome do feitiço")},enabled=ready&&!busy&&practice==null)
    Text("Primeiro gesto")
    for(g in LabGesture.entries)FilterChip(selected=first==g,enabled=ready&&!busy&&practice==null,onClick={first=g},label={Text(g.ptName())})
    Text("Segundo gesto")
    for(g in LabGesture.entries)FilterChip(selected=second==g,enabled=ready&&!busy&&practice==null,onClick={second=g},label={Text(g.ptName())})
    for(e in PersonalEffect.entries)FilterChip(selected=effect==e,enabled=ready&&!busy&&practice==null,onClick={effect=e},label={Text(when(e){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"})})
    Button(enabled=ready&&!busy&&practice==null,onClick={
        val value=PersonalSpell(UUID.randomUUID().toString(),profile.id,name.trim(),first,second,effect)
        if(!PersonalSpellRules.valid(value,rows)){status="Nome ou combinação conflitante/inválida. Escolha outro nome e dois gestos distintos.";return@Button}
        onStopAll();session=stopEpoch+1;draft=value
        practice=PersonalEnrollment(value,SystemClock.elapsedRealtime());expected=first;count=0;status="Trace o primeiro gesto."
    }){Text("Validar nome e iniciar treino")}
    val current=practice
    if(current!=null&&session==epoch){
        Text("Gestos aceitos: "+count+"/4")
        if(!current.complete){
            key(expected,count){TouchTrainingPad(expected,!busy,onStart={},onComplete={points->
                if(session==epoch){
                    val now=SystemClock.elapsedRealtime()
                    val calibration=MotionCalibrator.calibrate(profile.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                    val candidate=TrajectoryRecognizer.recognize(GestureTrace(profile.id,Source.SIMULATED,points,true),calibration,now,0.85)
                    val ok=current.submit(candidate,Source.SIMULATED,now,profile.id);count=current.accepted;expected=current.expected
                    status=if(!ok)"Sequência não reconhecida; recomece com o primeiro gesto." else if(current.complete)"Treino concluído. Autorize o registro com PIN." else "Gesto aceito. Siga a próxima guia."
                }
            })}
        }else{
            val e=draft?.effect
            Text(when(e){PersonalEffect.STAR->"Efeito demonstrado em texto: estrela virtual.";PersonalEffect.SHIELD->"Efeito demonstrado em texto: escudo virtual.";else->"Efeito demonstrado em texto: flor virtual."})
            OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
            Button(enabled=!busy&&pin.length==6,onClick={
                val value=draft?:return@Button
                val pass=pin.toCharArray();pin="";busy=true
                scope.launch{try{
                    val saved=PersonalSpellStore.enroll(db,current,profile.id,vault,pass,SystemClock::elapsedRealtime){session==epoch&&practice===current}
                    if(saved){reload();cancel();name="";status="Feitiço salvo neste perfil, com identificador estável."}else status="Registro recusado. Confira o PIN e os conflitos."
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Registro recusado; dados anteriores preservados."}finally{pass.fill('\u0000');busy=false}}
            }){Text("Autorizar e salvar feitiço")}
        }
        OutlinedButton(enabled=!busy,onClick={cancel();status="Treino cancelado."}){Text("Cancelar treino")}
    }
    for(spell in rows){Text(spell.name+" · "+spell.first.ptName()+" + "+spell.second.ptName()+" · somente virtual")}
    if(ready&&practice==null)SavedPersonalSpellPanel(profile.id,rows,speech,stopEpoch,onStopAll)
    Text(status)
}

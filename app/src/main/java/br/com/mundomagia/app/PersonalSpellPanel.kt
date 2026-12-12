package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import br.com.mundomagia.domain.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.UUID

@Composable fun PersonalSpellPanel(db:LocalDatabase,profile:ProfileRow,vault:ParentPinVault,stopEpoch:Int,onStopAll:()->Unit,speech:LocalSpeechLab,authority:ProtectedSessionAuthority){
    val scope=rememberCoroutineScope()
    val epoch by rememberUpdatedState(stopEpoch)
    var rows by remember{mutableStateOf<List<PersonalSpell>>(emptyList())}
    var ready by remember{mutableStateOf(false)};var busy by remember{mutableStateOf(false)}
    var name by remember{mutableStateOf("")};var first by remember{mutableStateOf(LabGesture.UP)};var second by remember{mutableStateOf(LabGesture.CIRCLE)}
    var effect by remember{mutableStateOf(PersonalEffect.STAR)};var pin by remember{mutableStateOf("")}
    var practice by remember{mutableStateOf<PersonalEnrollment?>(null)}
    var expected by remember{mutableStateOf(LabGesture.UP)}
    var count by remember{mutableIntStateOf(0)}
    var editing by remember { mutableStateOf<PersonalSpell?>(null) }
    var removal by remember { mutableStateOf<PersonalSpell?>(null) }
    var session by remember{mutableStateOf<Int?>(null)}
    var enrollmentContext by remember{mutableStateOf<SecurityContext?>(null)}
    var status by remember{mutableStateOf("Carregando feitiços pessoais.")}
    suspend fun reload(){
        rows=checkNotNull(PersonalCatalogueSource.observe(db,profile.id,true,activeOnly=false).first());ready=true
    }
    fun cancel(){practice?.cancel();practice=null;removal=null;count=0;session=null;enrollmentContext=null;pin=""}
    LaunchedEffect(db,profile.id){try{reload();status="Crie um feitiço de treino."}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;status="Dados incompatíveis; nenhum dado alterado."}}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    AccessibleSectionTitle("Feitiços personalizados de treino")
    Text("Crie nome, sequência de dois gestos e efeito virtual. Demonstre a sequência duas vezes. Após salvar, pratique os movimentos na tela. O laboratório da varinha pode identificar a sequência no perfil vinculado.")
    OutlinedTextField(name,{name=it.take(40);cancel()},label={Text("Nome do feitiço")},enabled=ready&&!busy&&practice==null)
    Text("Primeiro gesto")
    for(g in LabGesture.entries)FilterChip(selected=first==g,enabled=ready&&!busy&&practice==null,onClick={first=g},label={Text(g.ptName())})
    Text("Segundo gesto")
    for(g in LabGesture.entries)FilterChip(selected=second==g,enabled=ready&&!busy&&practice==null,onClick={second=g},label={Text(g.ptName())})
    for(e in PersonalEffect.entries)FilterChip(selected=effect==e,enabled=ready&&!busy&&practice==null,onClick={effect=e},label={Text(when(e){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"})})
    Button(enabled=ready&&!busy&&practice==null,onClick={
        val value = PersonalSpell(editing?.id ?: UUID.randomUUID().toString(), profile.id, name.trim(), first, second, effect)
        if(!PersonalSpellRules.valid(value,rows)){status="Nome ou combinação conflitante/inválida. Escolha outro nome e dois gestos distintos.";return@Button}
        onStopAll()
        val original=authority.securityContext()
        if(original.profileId!=profile.id||authority.decisionForLocalContext(original)!=PolicyDecision.LOCAL_ONLY){status="Perfil ou contexto indisponível.";return@Button}
        session=original.generation;enrollmentContext=original
        practice=PersonalEnrollment(value,SystemClock.elapsedRealtime(),editing);expected=first;count=0;status="Trace o primeiro gesto."
    }){Text("Validar nome e iniciar treino")}
    val current=practice
    if(current!=null&&session==epoch){
        Text("Gestos aceitos: "+count+"/4")
        if(!current.complete){
            key(expected,count){TouchTrainingPad(expected,!busy,onStart={},onComplete={points->
                if(session==epoch&&authority.decisionForLocalContext(enrollmentContext)==PolicyDecision.LOCAL_ONLY){
                    val now=SystemClock.elapsedRealtime()
                    val calibration=MotionCalibrator.calibrate(profile.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                    val candidate=TrajectoryRecognizer.recognize(GestureTrace(profile.id,Source.SIMULATED,points,true),calibration,now,0.85)
                    val ok=current.submit(candidate,Source.SIMULATED,now,profile.id);count=current.accepted;expected=current.expected
                    status=if(!ok)"Sequência não reconhecida; recomece com o primeiro gesto." else if(current.complete)"Treino concluído. Autorize o registro com PIN." else "Gesto aceito. Siga a próxima guia."
                }
            })}
        }else{
            val e=current.spell.effect
            Text(when(e){PersonalEffect.STAR->"Efeito demonstrado em texto: estrela virtual.";PersonalEffect.SHIELD->"Efeito demonstrado em texto: escudo virtual.";else->"Efeito demonstrado em texto: flor virtual."})
            OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
            Button(enabled=!busy&&pin.length==6,onClick={
                val pass=pin.toCharArray();pin="";busy=true
                scope.launch{try{
                    val saved=PersonalSpellStore.enroll(db,current,profile.id,vault,pass,SystemClock::elapsedRealtime){session==epoch&&practice===current&&authority.decisionForLocalContext(enrollmentContext)==PolicyDecision.LOCAL_ONLY}
                    if(saved){reload();cancel();editing=null;name="";status="Feitiço salvo neste perfil, com identificador estável."}else status="Registro recusado. Confira o PIN e os conflitos."
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Registro recusado; dados anteriores preservados."}finally{pass.fill('\u0000');busy=false}}
            }){Text("Autorizar e salvar feitiço")}
        }
        OutlinedButton(enabled=!busy,onClick={cancel();status="Treino cancelado."}){Text("Cancelar treino")}
    }
    if (editing != null && practice == null) {
        OutlinedButton(enabled = !busy, onClick = { editing = null; name = ""; cancel() }) {
            Text("Cancelar edição")
        }
    }
    for (spell in rows) {
        Text(spell.name + " · " + spell.first.ptName() + " + " + spell.second.ptName())
        if(!PersonalSpellRules.valid(spell,rows))Text("Registro preservado, inativo por conflito com o catálogo. Edite com autorização do responsável.")
        TextButton(enabled = ready && !busy && practice == null, onClick = {
            cancel()
            editing = spell
            name = spell.name
            first = spell.first
            second = spell.second
            effect = spell.effect
            status = "Demonstre a sequência e autorize a alteração com o PIN."
        }) { Text("Editar " + spell.name) }
        TextButton(enabled = ready && !busy && practice == null, onClick = {
            cancel()
            removal = spell
        }) { Text("Excluir " + spell.name) }
    }
    removal?.let { target ->
        AlertDialog(
            onDismissRequest = { if (!busy) cancel() },
            title = { Text("Excluir " + target.name) },
            text = {
                OutlinedTextField(pin, { pin = it.filter { c -> c in '0'..'9' }.take(6) },
                    label = { Text("PIN responsável") }, enabled = !busy,
                    visualTransformation = PasswordVisualTransformation())
            },
            confirmButton = {
                TextButton(enabled = !busy && pin.length == 6, onClick = {
                    val pass = pin.toCharArray()
                    pin = ""
                    busy = true
                    onStopAll()
                    val expectedEpoch = stopEpoch + 1
                    session = expectedEpoch
                    scope.launch {
                        try {
                            withTimeout(1000) { snapshotFlow { epoch }.first { it >= expectedEpoch } }
                            val removed = PersonalSpellStore.revoke(db, target, profile.id, vault, pass) {
                                session == expectedEpoch && epoch == expectedEpoch && removal == target
                            }
                            if (removed) {
                                reload()
                                if (editing == target) { editing = null; name = "" }
                                cancel()
                                status = "Feitiço removido deste perfil."
                            } else status = "Exclusão recusada. Confira o PIN e a versão do feitiço."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            status = "Exclusão não confirmada."
                        } finally {
                            pass.fill('\u0000')
                            busy = false
                        }
                    }
                }) { Text("Confirmar exclusão") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { cancel() }) { Text("Cancelar") } },
        )
    }
    if (ready && practice == null && editing == null && removal == null) {
        SavedPersonalSpellPanel(profile.id, rows.filter{PersonalSpellRules.valid(it,rows)}, speech, stopEpoch, onStopAll, authority)
    }
    Text(status)
}

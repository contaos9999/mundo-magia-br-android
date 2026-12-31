package br.com.mundomagia.app

import androidx.compose.foundation.layout.fillMaxWidth
import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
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
    var name by remember{mutableStateOf("")};var first by remember{mutableStateOf<LabGesture?>(null)};var second by remember{mutableStateOf<LabGesture?>(null)}
    var effect by remember{mutableStateOf<PersonalEffect?>(null)};var pin by remember{mutableStateOf("")}
    var practice by remember{mutableStateOf<PersonalEnrollment?>(null)}
    var expected by remember{mutableStateOf(LabGesture.UP)}
    var count by remember{mutableIntStateOf(0)}
    var hint by remember{mutableStateOf<String?>(null)};var tries by remember{mutableIntStateOf(0)}
    var editing by remember { mutableStateOf<PersonalSpell?>(null) }
    var removal by remember { mutableStateOf<PersonalSpell?>(null) }
    var session by remember{mutableStateOf<Int?>(null)}
    var enrollmentContext by remember{mutableStateOf<SecurityContext?>(null)}
    var step by remember(profile.id){mutableIntStateOf(0)}
    var page by remember(profile.id){mutableStateOf("menu")}
    var selectedId by remember(profile.id){mutableStateOf<String?>(null)}
    val statusNotice=remember{NoticeState("Carregando feitiços pessoais.") };var status by statusNotice
    suspend fun reload(){
        rows=checkNotNull(PersonalCatalogueSource.observe(db,profile.id,true,activeOnly=false).first());ready=true
    }
    fun cancel(){practice?.cancel();practice=null;hint=null;tries=0;removal=null;count=0;session=null;enrollmentContext=null;pin=""}
    LaunchedEffect(db,profile.id){try{reload();status=""}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;status="Dados incompatíveis; nenhum dado alterado."}}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    DisposableEffect(profile.id){onDispose{practice?.cancel()}}
    val selectedSpell=rows.firstOrNull{it.id==selectedId}
    fun navigate(next:String){
        if(busy)return
        onStopAll();cancel();editing=null;name="";step=0;page=next
    }
    if(page!="menu") OutlinedButton(enabled=!busy,onClick={
        navigate(if(page=="practice"||page=="edit") "detail" else "menu")
    }){Text("Voltar aos meus feitiços")}
    if(page=="menu"){
        MagicStepGuide("workshop",workshopSteps)
        Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=ready&&!busy,onClick={navigate("create");first=null;second=null;effect=null}){Text("Criar feitiço")}
        if(ready&&rows.isEmpty())MagicGuidance("Seu livro está vazio. Vamos criar o primeiro feitiço?")
        if(ready)PictureGrid(rows){spell->
            PictureCard(spell.name,{selectedId=spell.id;navigate("detail")},!busy,note=if(PersonalSpellRules.valid(spell,rows))null else "Precisa de conserto"){PersonalSpellPicture(spell)}
        }
    }
    if(page=="detail"&&selectedSpell!=null){
        AccessibleSectionTitle(selectedSpell.name)
        SpellWorkbench(selectedSpell.first,selectedSpell.second,selectedSpell.effect,1f)
        Text(selectedSpell.first.ptName()+" + "+selectedSpell.second.ptName()+" = "+personalEffectLabel(selectedSpell.effect),Modifier.fillMaxWidth(),textAlign=TextAlign.Center)
        val valid=PersonalSpellRules.valid(selectedSpell,rows)
        if(!valid)MagicGuidance("Este feitiço precisa de conserto. Chame um adulto.",details="Registro inativo por conflito com o catálogo. Edite com autorização do responsável.")
        val idle=!busy&&removal==null
        if(valid)Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=idle,onClick={navigate("practice")}){Text("Praticar feitiço")}
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=idle,onClick={navigate("edit");editing=selectedSpell;name=selectedSpell.name;first=selectedSpell.first;second=selectedSpell.second;effect=selectedSpell.effect;status="Demonstre a sequência e autorize a alteração com o PIN."}){Text("Editar feitiço",textAlign=TextAlign.Center)}
            OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=idle,onClick={cancel();removal=selectedSpell}){Text("Excluir feitiço",textAlign=TextAlign.Center)}
        }
    }
    if(page=="create"||page=="edit"){
    AccessibleSectionTitle(if(page=="create") "Criar feitiço" else "Editar feitiço")
    val one=first;val two=second;val result=effect
    val own=editing?.id
    SpellWorkbench(one,two,result,if(step<4)0f else .15f+.85f*count/4f)
    MagicProgressTrack("Passo ${step+1} de 5",step+1,5)
    val pairNote=pairProblem(one,two,own,rows)
    val nameNote=remember(name,own,rows){nameProblem(name,own,rows)}
    if(step==0){
        MagicGuidance("Escolha o primeiro movimento.")
        PersonalGestureGrid(one,ready&&!busy){first=it;if(second==it)second=null}
    }
    if(step==1){
        MagicGuidance("Escolha mais um movimento.")
        PersonalGestureGrid(two,ready&&!busy,LabGesture.entries.filter{it!=one}){second=it}
        GestureHint(pairNote)
    }
    if(step==2){
        MagicGuidance("Que magia vai sair daqui?")
        val choice:@Composable (PersonalEffect)->Unit={e->
            PictureCard(personalEffectLabel(e),{effect=e},!busy,highlighted=result==e,chosen=result==e){PersonalEffectPicture(e,Modifier.fillMaxWidth().height(92.dp))}
        }
        // The three side by side keep the cauldron in sight.
        if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.35f)PictureGrid(PersonalEffect.entries){choice(it)}
        else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){PersonalEffect.entries.forEach{e->Box(Modifier.weight(1f)){choice(e)}}}
    }
    if(step==3){
        MagicGuidance("Que nome ele vai ter?")
        OutlinedTextField(name,{name=it.take(40);cancel()},label={Text("Nome do feitiço")},enabled=ready&&!busy,modifier=Modifier.fillMaxWidth(),singleLine=true)
        GestureHint(nameNote)
    }
    if(step<4)Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
        if(step>0)OutlinedButton(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=!busy,onClick={step--}){Text("Voltar um passo")}
        Button(modifier=Modifier.weight(1f).heightIn(min=48.dp),enabled=ready&&!busy&&when(step){0->one!=null;1->two!=null&&pairNote==null;2->result!=null;else->name.isNotBlank()&&nameNote==null},onClick={step++}){Text("Continuar")}
    }
    if(step==4&&one!=null&&two!=null&&result!=null){
    AccessibleSectionTitle(name.trim())
    if(practice==null)MagicGuidance("Desenhe os dois movimentos, duas vezes cada. Seu feitiço vai nascer!")
    if(practice==null)Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=ready&&!busy,onClick={
        val value = PersonalSpell(own ?: UUID.randomUUID().toString(), profile.id, name.trim(), one, two, result)
        if(!PersonalSpellRules.valid(value,rows)){status="Nome ou combinação conflitante/inválida. Escolha outro nome e dois gestos distintos.";return@Button}
        onStopAll()
        val original=authority.securityContext()
        if(original.profileId!=profile.id||authority.decisionForLocalContext(original)!=PolicyDecision.LOCAL_ONLY){status="Perfil ou contexto indisponível.";return@Button}
        session=original.generation;enrollmentContext=original
        practice=PersonalEnrollment(value,SystemClock.elapsedRealtime(),editing);expected=one;count=0;status=""
    }){Text("Desenhar meu feitiço")}
    if(practice==null)OutlinedButton(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy,onClick={step--}){Text("Voltar um passo")}
    val current=practice
    if(current!=null&&session==epoch){
        MagicProgressTrack("Movimentos: $count/4",count,4)
        if(!current.complete) {
            Text("Desenhe: "+expected.ptName(),Modifier.fillMaxWidth(),textAlign=TextAlign.Center,style=MaterialTheme.typography.titleMedium)
            GestureHint(hint)
            TouchSessionClock(current,tries,tries>0){cancel();status="A magia descansou. Toque em iniciar para tentar de novo."}
        }
        if(!current.complete){
            key(expected,count){TouchTrainingPad(expected,!busy,onStart={},onComplete={points->
                if(session==epoch&&authority.decisionForLocalContext(enrollmentContext)==PolicyDecision.LOCAL_ONLY){
                    val now=SystemClock.elapsedRealtime()
                    val calibration=MotionCalibrator.calibrate(profile.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                    val candidate=TrajectoryRecognizer.recognize(GestureTrace(profile.id,Source.SIMULATED,points,true),calibration,now,0.85)
                    val ok=current.submit(candidate,Source.SIMULATED,now,profile.id);tries++;hint=if(ok)"Muito bem! Agora faça o próximo." else GestureCoach.hint(expected,points,LabGesture.entries.firstOrNull{candidate.matches(it,.85)});count=current.accepted;expected=current.expected
                }
            })}
        }else{
            MagicGuidance("Seu feitiço nasceu! Chame um adulto para guardar.",details="O PIN do responsável grava o feitiço neste perfil. O efeito é só na tela: nenhum aparelho é acionado.")
            OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN do responsável")},enabled=!busy,modifier=Modifier.fillMaxWidth(),singleLine=true,visualTransformation=PasswordVisualTransformation(),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.NumberPassword))
            Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),enabled=!busy&&pin.length==6,onClick={
                val pass=pin.toCharArray();pin="";busy=true
                scope.launch{try{
                    val saved=PersonalSpellStore.enroll(db,current,profile.id,vault,pass,SystemClock::elapsedRealtime){session==epoch&&practice===current&&authority.decisionForLocalContext(enrollmentContext)==PolicyDecision.LOCAL_ONLY}
                    if(saved){reload();selectedId=current.spell.id;cancel();editing=null;name="";page="detail";status="Seu feitiço foi salvo no seu livro!"}else status="Registro recusado. Confira o PIN e os conflitos."
                }catch(e:CancellationException){throw e}catch(_:Exception){status="Registro recusado; dados anteriores preservados."}finally{pass.fill('\u0000');busy=false}}
            }){Text("Autorizar e salvar feitiço")}
        }
        OutlinedButton(enabled=!busy,onClick={cancel();status="Treino cancelado."}){Text("Cancelar treino")}
    }
    }
    }
    removal?.let { target ->
        MagicConfirmDialog(
            onDismissRequest = { if (!busy) cancel() },
            title = { Text("Excluir " + target.name) },
            text = {
                OutlinedTextField(pin, { pin = it.filter { c -> c in '0'..'9' }.take(6) },
                    label = { Text("PIN do responsável") }, enabled = !busy,
                    visualTransformation = PasswordVisualTransformation(),modifier=androidx.compose.ui.Modifier.fillMaxWidth())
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
                                cancel();selectedId=null;page="menu"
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
    if(page=="practice"&&ready&&selectedSpell!=null&&PersonalSpellRules.valid(selectedSpell,rows)){
        key(selectedSpell.id){SavedPersonalSpellPanel(profile.id,rows.filter{PersonalSpellRules.valid(it,rows)},speech,stopEpoch,onStopAll,authority,selectedSpell.id)}
    }
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status in setOf("Carregando feitiços pessoais.","Demonstre a sequência e autorize a alteração com o PIN."))
}

internal fun personalEffectLabel(e:PersonalEffect)=when(e){PersonalEffect.STAR->"Estrela";PersonalEffect.SHIELD->"Escudo";PersonalEffect.FLOWER->"Flor"}

@Composable internal fun PersonalGestureGrid(selected:LabGesture?,enabled:Boolean,moves:Collection<LabGesture> = LabGesture.entries,onSelect:(LabGesture)->Unit){
    val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()){
    // Three across even inside nested frames, so the drawing area stays near the choices.
    val columns=if(maxWidth<150.dp)1 else if(maxWidth<220.dp||scale>=1.35f)2 else 3
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        LabGesture.entries.filter{it in moves}.chunked(columns).forEach{group->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                group.forEach{g->
                    val active=g==selected
                    val gold=Color(0xFFE7C77F)
                    val shape=RoundedCornerShape(12.dp)
                    Column(Modifier.weight(1f).background(Color(0xFF101F38),shape).border(if(active)2.dp else 1.dp,if(active)gold else Color(0xFF77643E),shape).selectable(selected=active,enabled=enabled,role=Role.RadioButton,onClick={onSelect(g)}).padding(horizontal=2.dp,vertical=8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        PersonalGestureSymbol(g,Modifier.fillMaxWidth().height(62.dp),if(active)gold else Color.White)
                        Text(g.ptName(),color=Color.White,textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    }
}
/** Same drawing the recognizer expects; a separate sketch here once taught children a "Z" that was always refused. */
@Composable internal fun PersonalGestureSymbol(g:LabGesture,modifier:Modifier,color:Color){
    Canvas(modifier){
        val unit=size.minDimension/100f
        gestureDrawing(g,Offset(size.width/2,size.height/2),66*unit,color,5*unit)
    }
}

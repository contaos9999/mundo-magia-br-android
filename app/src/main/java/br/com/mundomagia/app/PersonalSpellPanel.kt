package br.com.mundomagia.app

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
    var step by remember(profile.id){mutableIntStateOf(0)}
    var page by remember(profile.id){mutableStateOf("menu")}
    var selectedId by remember(profile.id){mutableStateOf<String?>(null)}
    val statusNotice=remember{NoticeState("Carregando feitiços pessoais.") };var status by statusNotice
    suspend fun reload(){
        rows=checkNotNull(PersonalCatalogueSource.observe(db,profile.id,true,activeOnly=false).first());ready=true
    }
    fun cancel(){practice?.cancel();practice=null;removal=null;count=0;session=null;enrollmentContext=null;pin=""}
    LaunchedEffect(db,profile.id){try{reload();status="Crie um feitiço de treino."}catch(e:CancellationException){throw e}catch(_:Exception){ready=false;status="Dados incompatíveis; nenhum dado alterado."}}
    LaunchedEffect(stopEpoch){if(session!=stopEpoch)cancel()}
    DisposableEffect(profile.id){onDispose{practice?.cancel()}}
    val selectedSpell=rows.firstOrNull{it.id==selectedId}
    fun navigate(next:String){
        if(busy)return
        onStopAll();cancel();editing=null;name="";step=0;page=next
    }
    fun artwork(spell:PersonalSpell)=when(spell.effect){
        PersonalEffect.STAR->"visual"
        PersonalEffect.SHIELD->"pin"
        PersonalEffect.FLOWER->"forest"
    }
    AccessibleSectionTitle("Meus feitiços")
    if(page!="menu") OutlinedButton(enabled=!busy,onClick={
        navigate(if(page=="practice"||page=="edit") "detail" else "menu")
    }){Text("Voltar aos meus feitiços")}
    if(page=="menu"){
        MagicGuidance("Abra seu grimório: crie um encantamento ou pratique um feitiço da sua coleção.")
        if(ready&&!busy) RestorationFeatureGrid(
            listOf(RestorationFeature("create","Criar feitiço","personal_spells")) +
                rows.map{RestorationFeature(it.id,it.name,artwork(it))},
            onOpen={id->
                if(id=="create"){
                    navigate("create");first=LabGesture.UP;second=LabGesture.CIRCLE;effect=PersonalEffect.STAR
                }else{selectedId=id;navigate("detail")}
            }
        )
        if(ready&&rows.isEmpty())MagicGuidance("Seu grimório pessoal está vazio. Crie seu primeiro feitiço para iniciar a coleção.")
    }
    if(page=="detail"&&selectedSpell!=null){
        AccessibleSectionTitle(selectedSpell.name)
        Text(selectedSpell.first.ptName()+" + "+selectedSpell.second.ptName())
        val valid=PersonalSpellRules.valid(selectedSpell,rows)
        if(!valid)MagicGuidance("Registro inativo por conflito com o catálogo. Edite com autorização do responsável.")
        if(!busy&&removal==null) RestorationFeatureGrid(
            (if(valid) listOf(RestorationFeature("practice","Praticar feitiço","gesture")) else emptyList()) +
            listOf(RestorationFeature("edit","Editar feitiço","practice_settings"),
                RestorationFeature("delete","Excluir feitiço","pin")),
            onOpen={action->when(action){
                "practice"->navigate("practice")
                "edit"->{navigate("edit");editing=selectedSpell;name=selectedSpell.name;first=selectedSpell.first;second=selectedSpell.second;effect=selectedSpell.effect;status="Demonstre a sequência e autorize a alteração com o PIN."}
                "delete"->{cancel();removal=selectedSpell}
                else->Unit
            }}
        )
    }
    if(page=="create"||page=="edit"){
    AccessibleSectionTitle(if(page=="create") "Criar feitiço" else "Editar feitiço")
    Text("Etapa ${step+1} de 4", color=Color(0xFFE7C77F))
    LinearProgressIndicator(progress = { (step+1)/4f }, modifier=Modifier.fillMaxWidth(), color=Color(0xFFB89A58))
    if(step==0){
        OutlinedTextField(name,{name=it.take(40);cancel()},label={Text("Nome do feitiço")},enabled=ready&&!busy,modifier=Modifier.fillMaxWidth(),singleLine=true)
        AccessibleSectionTitle("Primeiro movimento")
        PersonalGestureGrid(first,ready&&!busy){first=it}
    }
    if(step==1){
        AccessibleSectionTitle("Segundo movimento")
        Text("Primeiro: ${first.ptName()}")
        PersonalGestureGrid(second,ready&&!busy){second=it}
    }
    if(step==2){
        AccessibleSectionTitle("Escolha o efeito mágico")
        RestorationFeatureGrid(PersonalEffect.entries.map{e->RestorationFeature(e.name, (if(effect==e) "✓ " else "")+personalEffectLabel(e),when(e){PersonalEffect.STAR->"visual";PersonalEffect.SHIELD->"pin";PersonalEffect.FLOWER->"forest"})},onOpen={id->if(!busy)effect=PersonalEffect.valueOf(id)})
    }
    if(step<3){
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
            if(step>0) OutlinedButton(enabled=!busy,onClick={step--}){Text("Anterior")}
            Button(enabled=ready&&!busy&&(step!=0||name.trim().isNotEmpty())&&(step!=1||first!=second),onClick={step++}){Text("Continuar")}
        }
        if(step==1&&first==second)MagicGuidance("Escolha dois movimentos distintos.")
    }
    if(step==3){
    MMBRSectionCard("Resumo do feitiço") {
    AccessibleSectionTitle("Validação e salvamento")
    Text(name+" · "+first.ptName()+" + "+second.ptName()+" · "+personalEffectLabel(effect))
    }
    if(practice==null)OutlinedButton(enabled=!busy,onClick={step--}){Text("Anterior")}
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
        LinearProgressIndicator(progress={count/4f},modifier=Modifier.fillMaxWidth(),color=Color(0xFFB89A58))
        if(!current.complete) {
            Text("Próximo movimento: "+expected.ptName())
            PersonalGestureSymbol(expected, Modifier.fillMaxWidth().height(84.dp), Color(0xFFE7C77F))
        }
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
            MagicPersonalEffectPreview(e,preview=true)
            OutlinedTextField(pin,{pin=it.filter{c->c in '0'..'9'}.take(6)},label={Text("PIN responsável")},enabled=!busy,visualTransformation=PasswordVisualTransformation())
            Button(enabled=!busy&&pin.length==6,onClick={
                val pass=pin.toCharArray();pin="";busy=true
                scope.launch{try{
                    val saved=PersonalSpellStore.enroll(db,current,profile.id,vault,pass,SystemClock::elapsedRealtime){session==epoch&&practice===current&&authority.decisionForLocalContext(enrollmentContext)==PolicyDecision.LOCAL_ONLY}
                    if(saved){reload();selectedId=current.spell.id;cancel();editing=null;name="";page="detail";status="Seu feitiço foi inscrito no grimório pessoal. Ele está disponível em Meus feitiços."}else status="Registro recusado. Confira o PIN e os conflitos."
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
    NoticeText(status,revision=statusNotice.revision,persistent=busy||status in setOf("Carregando feitiços pessoais.","Crie um feitiço de treino.","Demonstre a sequência e autorize a alteração com o PIN.","Trace o primeiro gesto.","Gesto aceito. Siga a próxima guia."))
}

internal fun personalEffectLabel(e:PersonalEffect)=when(e){PersonalEffect.STAR->"Estrela";PersonalEffect.SHIELD->"Escudo";PersonalEffect.FLOWER->"Flor"}

@Composable internal fun PersonalGestureGrid(selected:LabGesture,enabled:Boolean,onSelect:(LabGesture)->Unit){
    val scale=androidx.compose.ui.platform.LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()){
    val columns=if(maxWidth<300.dp||scale>=1.35f)1 else 3
    Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
        LabGesture.entries.chunked(columns).forEach{group->
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)){
                group.forEach{g->
                    val active=g==selected
                    val gold=Color(0xFFE7C77F)
                    val shape=RoundedCornerShape(12.dp)
                    Column(Modifier.weight(1f).background(Color(0xFF101F38),shape).border(if(active)2.dp else 1.dp,if(active)gold else Color(0xFF77643E),shape).selectable(selected=active,enabled=enabled,role=Role.RadioButton,onClick={onSelect(g)}).padding(8.dp),horizontalAlignment=Alignment.CenterHorizontally){
                        PersonalGestureSymbol(g,Modifier.fillMaxWidth().height(62.dp),if(active)gold else Color.White)
                        Text(g.ptName(),color=Color.White,textAlign=TextAlign.Center,style=MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
    }
}
@Composable internal fun PersonalGestureSymbol(g:LabGesture,modifier:Modifier,color:Color){
    Canvas(modifier){
        val unit=size.minDimension/100f
        val origin=Offset((size.width-100*unit)/2,(size.height-100*unit)/2)
        fun point(x:Float,y:Float)=origin+Offset(x*unit,y*unit)
        fun segment(x:Float,y:Float,a:Float,b:Float){drawLine(color,point(x,y),point(a,b),strokeWidth=5*unit,cap=StrokeCap.Round)}
        when(g){
            LabGesture.UP->{segment(50f,83f,50f,17f);segment(32f,35f,50f,17f);segment(68f,35f,50f,17f)}
            LabGesture.DOWN->{segment(50f,17f,50f,83f);segment(32f,65f,50f,83f);segment(68f,65f,50f,83f)}
            LabGesture.RIGHT->{segment(17f,50f,83f,50f);segment(65f,32f,83f,50f);segment(65f,68f,83f,50f)}
            LabGesture.LEFT->{segment(83f,50f,17f,50f);segment(35f,32f,17f,50f);segment(35f,68f,17f,50f)}
            LabGesture.CIRCLE->{drawCircle(color,32*unit,point(50f,50f),style=Stroke(5*unit))}
            LabGesture.ZIGZAG->{segment(15f,22f,80f,22f);segment(80f,22f,20f,78f);segment(20f,78f,85f,78f)}
        }
    }
}

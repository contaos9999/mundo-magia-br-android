package br.com.mundomagia.app

import android.os.SystemClock
import android.content.Context as AndroidContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import java.time.ZoneId
import java.util.UUID

@Composable fun VirtualHomePanel(onStart:()->Unit,authority:ProtectedSessionAuthority,stopEpoch:Int){
    val engine=remember{VirtualSceneEngine()}
    val context=LocalContext.current
    val store=remember{context.getSharedPreferences("virtual_scenes_v1",AndroidContext.MODE_PRIVATE)}
    var removing by remember{mutableStateOf<String?>(null)}
    var saved by remember{mutableStateOf(runCatching{(if(store.contains("scenes"))checkNotNull(store.getStringSet("scenes",null)).map(VirtualSceneCodec::decode)else PortableExperienceStore(context).read("scenes")?.let(PortableExperienceCodec::scenes).orEmpty()).sortedBy{it.name}.also{require(it.size<=20 && it.map{scene->scene.name}.distinct().size==it.size)}}.getOrNull())}
    var session by remember{mutableStateOf<PreviewSession?>(null)}
    var sessionContext by remember{mutableStateOf<SecurityContext?>(null)}
    var state by remember{mutableStateOf(engine.snapshot())}
    var name by remember{mutableStateOf("Meu quarto")}
    var light by remember{mutableStateOf(false)}
    var tv by remember{mutableStateOf(false)}
    var brightness by remember{mutableFloatStateOf(80f)}
    var fault by remember{mutableStateOf(false)}
    var schedule by remember{mutableStateOf(false)}
    var savedWindow by remember{mutableStateOf<SceneWindow?>(null)}
    val reportNotice=remember{NoticeState("")};var report by reportNotice
    var custom by remember{mutableStateOf("")}
    var customNames by remember{mutableStateOf<List<String>>(emptyList())}
    DisposableEffect(engine){onDispose{engine.stop()}}
    LaunchedEffect(stopEpoch){if(session!=null&&sessionContext?.generation!=stopEpoch){engine.stop();session=null;sessionContext=null}}
    fun draft(title:String=name)=VirtualScene(title,listOf(VirtualAction(VirtualOperation.LIGHT_POWER,if(light)1 else 0),VirtualAction(VirtualOperation.LIGHT_BRIGHTNESS,if(light)brightness.toInt() else 0),VirtualAction(VirtualOperation.TV_POWER,if(tv)1 else 0)),
        if(schedule)(savedWindow?:SceneWindow(480,1320,ZoneId.systemDefault().id)) else null)
    fun begin():Boolean{
        onStart();val now=SystemClock.elapsedRealtime();val ctx=authority.securityContext()
        val s=PreviewSession(UUID.randomUUID().toString(),ctx.profileId?:"local-preview",now,now+300000)
        if(engine.openAuthorized(s,authority,ctx)){sessionContext=ctx;session=s;return true}
        engine.stop();sessionContext=null;session=null;report="A casa não abriu. Tente de novo.";return false
    }
    /** Every touch goes through the same simulated engine; the room only shows what the engine answered. */
    fun play(){
        if(session?.let{SystemClock.elapsedRealtime()<it.expiresAt-1000}!=true&&!begin()){
            light=state[VirtualOperation.LIGHT_POWER]==1;tv=state[VirtualOperation.TV_POWER]==1;return
        }
        val s=session?:return;val now=SystemClock.elapsedRealtime()
        val r=engine.runAuthorized(draft(name.ifBlank{"Meu quarto"}),PreviewInvocation(UUID.randomUUID().toString(),s.sessionId,s.profileId,Source.SIMULATED,Context.LAB,now),now,System.currentTimeMillis(),authority,sessionContext,if(fault)VirtualDevice.TELEVISION else null)
        state=engine.snapshot()
        light=state[VirtualOperation.LIGHT_POWER]==1;tv=state[VirtualOperation.TV_POWER]==1
        when{r.blockedReason!=null->report=checkNotNull(r.blockedReason);r.partial->report="A lâmpada obedeceu. A televisão falhou de propósito, no teste."}
    }
    fun saveScenes(rows:List<VirtualScene>):Boolean {
        if(rows.size>20)return false
        return runCatching{store.saved{putStringSet("scenes",rows.map(VirtualSceneCodec::encode).toSet())}}.getOrDefault(false)
    }
    MagicGuidance("Toque na lâmpada e na TV.",details="Casa de faz de conta: não conecta a lâmpadas, TV, rede, Home Assistant ou Matter.")
    MagicBedroom(light,if(light)brightness.toInt() else 0,tv,{light=!light;play()},{tv=!tv;play()})
    if(light){
        Text("Força da luz: "+brightness.toInt()+"%")
        Slider(value=brightness,onValueChange={brightness=it},onValueChangeFinished={play()},valueRange=0f..100f,modifier=Modifier.semantics{contentDescription="Força da luz"})
    }
    OutlinedButton(enabled=session!=null,onClick={
        if(engine.restoreAuthorized(SystemClock.elapsedRealtime(),authority,sessionContext)){
            state=engine.snapshot();light=state[VirtualOperation.LIGHT_POWER]==1;tv=state[VirtualOperation.TV_POWER]==1
            state[VirtualOperation.LIGHT_BRIGHTNESS]?.takeIf{it>0}?.let{brightness=it.toFloat()}
        }else report="Ainda não há nada para voltar."
    },modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Voltar como estava")}
    MMBRSectionCard("Guardar o quarto assim") {
        OutlinedTextField(value=name,onValueChange={name=it.take(40)},label={Text("Nome do quarto")},singleLine=true,modifier=Modifier.fillMaxWidth(), shape = MMBRControlShape)
        Button(enabled=saved!=null,onClick={
            val previous=saved?:return@Button;val item=draft()
            if(!item.valid()){report="Dê um nome para o quarto.";return@Button}
            val next=(previous.filterNot{it.name==item.name}+item).sortedBy{it.name}
            if(saveScenes(next)){saved=next;report="Quarto guardado!"}
            else report="Não deu para guardar. Cabem até 20 quartos."
        },modifier=Modifier.fillMaxWidth().heightIn(min=56.dp), shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Guardar")}
    }
    if(saved==null)MagicGuidance("Não consegui abrir os seus quartos. Eles continuam guardados.",details="Cenas incompatíveis ou corrompidas. Dados preservados; edição de cenas salvas bloqueada.")
    if(!saved.isNullOrEmpty()){
        AccessibleSectionTitle("Seus quartos",large=false)
        PictureGrid(saved.orEmpty()) { item ->
            val lamp=item.actions.lastOrNull{it.operation==VirtualOperation.LIGHT_POWER}?.value==1
            val screen=item.actions.lastOrNull{it.operation==VirtualOperation.TV_POWER}?.value==1
            Column(horizontalAlignment=Alignment.CenterHorizontally){
                PictureCard(item.name,{
                    name=item.name;light=lamp;tv=screen
                    if(lamp)brightness=(item.actions.lastOrNull{it.operation==VirtualOperation.LIGHT_BRIGHTNESS}?.value?:0).toFloat()
                    schedule=item.window!=null;savedWindow=item.window;fault=false
                    play()
                }){Row{HomePicture(if(lamp)HomeDrawing.LAMP else HomeDrawing.LAMP_OFF,Modifier.size(60.dp));HomePicture(if(screen)HomeDrawing.TV else HomeDrawing.TV_OFF,Modifier.size(60.dp))}}
                TextButton(onClick={removing=item.name},modifier=Modifier.heightIn(min=48.dp).semantics{contentDescription="Apagar "+item.name}){Text("Apagar")}
            }
        }
    }
    removing?.let{old->MagicConfirmDialog(onDismissRequest={removing=null},title={Text("Tem certeza?")},
        text={Text("O quarto "+old+" será apagado e não dá para desfazer.")},
        confirmButton={TextButton(onClick={
            removing=null
            val next=saved.orEmpty().filterNot{it.name==old}
            if(saveScenes(next)){saved=next;report="Quarto apagado."}else report="Não deu para apagar. Nada mudou."
        }){Text("Sim, apagar")}},
        dismissButton={TextButton(onClick={removing=null}){Text("Não")}})}
    AdultTools("Testes da casa de faz de conta"){
        AccessibleCheckbox(if(schedule&&savedWindow!=null)"Só no horário guardado: "+HomeSentences.clock(savedWindow!!.startMinute)+" às "+HomeSentences.clock(savedWindow!!.endMinute) else "Só funcionar das 08:00 às 22:00",schedule,true,{schedule=it;savedWindow=null})
        AccessibleCheckbox("Fingir que a televisão falhou",fault,true,{fault=it})
        OutlinedButton(onClick={val r=engine.preview(draft());report=if(r.isEmpty())"Cena inválida" else "Prévia: lâmpada "+(if(light)"ligada" else "desligada")+", brilho "+(if(light)brightness.toInt() else 0)+"%, TV "+(if(tv)"ligada" else "desligada")}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Pré-visualizar cena")}
        OutlinedButton(enabled=session!=null,onClick={engine.stop();session=null;sessionContext=null;report="Sessão virtual encerrada"}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Guardar os brinquedos")}
        Text("Testar o nome de um feitiço novo",style=MaterialTheme.typography.titleMedium)
        OutlinedTextField(value=custom,onValueChange={custom=it.take(40)},label={Text("Novo nome")},singleLine=true,modifier=androidx.compose.ui.Modifier.fillMaxWidth(), shape = MMBRControlShape)
        Button(enabled=custom.isNotBlank(),onClick={
            if(CustomSpellRules.validName(custom,customNames)){customNames=customNames+custom.trim();custom="";report="Nome aceito somente neste teste."}else report="Nome inválido ou já usado."
        }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Validar nome")}
        if(customNames.isNotEmpty())Text(customNames.joinToString(", "))
    }
    NoticeText(report,revision=reportNotice.revision,persistent=false)
}

/** The bedroom: the lamp on the left and the television on the right are the buttons. */
@Composable private fun MagicBedroom(light:Boolean,brightness:Int,tv:Boolean,onLamp:()->Unit,onTv:()->Unit){
    val phase=scenePhase(LocalMagicMotion.current,5_000,androidx.compose.animation.core.RepeatMode.Reverse,still=.5f)
    val shape=RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().height(300.dp).clip(shape).border(2.dp,Color(0xFFB89A58),shape)){
        Canvas(Modifier.fillMaxSize()){
            val w=size.width;val h=size.height;val power=if(light).35f+.65f*brightness/100f else 0f
            fun lit(dark:Color,bright:Color)=androidx.compose.ui.graphics.lerp(dark,bright,power)
            drawRect(lit(Color(0xFF111A38),Color(0xFF6B5337)))
            drawRect(lit(Color(0xFF0B1024),Color(0xFF4A331F)),Offset(0f,h*.76f),androidx.compose.ui.geometry.Size(w,h*.24f))
            val sky=Pen(this,Offset(w*.44f,h*.23f),h/300f)
            sky.box(Color(0xFFA9713F),-44f,-48f,88f,96f);sky.box(Color(0xFF12305A),-38f,-42f,76f,84f)
            sky.dot(Color(0xFFF3E3BC),12f,-16f,13f);sky.dot(Color(0xFF12305A),18f,-20f,11f)
            for(i in 0..4)sky.star(Color(0xFFFFD27E).copy(alpha=.4f+.6f*if(i%2==0)phase.value else 1f-phase.value),-26f+i*13f,-28f+(i*37%58),2.5f)
            sky.line(Color(0xFFA9713F),0f,-46f,0f,46f,4f);sky.line(Color(0xFFA9713F),-42f,0f,42f,0f,4f)
            val lamp=Pen(this,Offset(w*.24f,h*.52f),h/300f)
            if(light){lamp.dot(Color(0xFFFFD27E).copy(alpha=.10f+.14f*power),0f,-6f,118f*(.6f+.4f*power));lamp.dot(Color(0xFFFFD27E).copy(alpha=.14f+.2f*power),0f,-6f,62f)}
            lamp.box(Color(0xFF6E4526),-46f,62f,92f,10f);lamp.box(Color(0xFF6E4526),-38f,72f,9f,44f);lamp.box(Color(0xFF6E4526),29f,72f,9f,44f)
            lamp.box(Color(0xFF8C97B8),-4f,14f,8f,42f);lamp.box(Color(0xFF8C97B8),-20f,54f,40f,8f)
            lamp.shape(if(light)Color(0xFFFFE3A3) else Color(0xFF6B7690),-20f,-32f,20f,-32f,38f,18f,-38f,18f)
            val set=Pen(this,Offset(w*.76f,h*.5f),h/300f)
            if(tv)set.dot(Color(0xFF7DB8FF).copy(alpha=.16f),0f,0f,96f)
            set.box(Color(0xFF26334E),-60f,-40f,120f,78f);set.box(if(tv)Color(0xFF24508F) else Color(0xFF0B1024),-54f,-34f,108f,66f)
            if(tv){set.shape(Color(0xFF12305A),-54f,32f,-26f,2f,-4f,32f);set.shape(Color(0xFF1A3B6B),-14f,32f,16f,-6f,54f,32f)
                set.star(Color(0xFFFFD27E),-40f+80f*phase.value,-18f,9f);set.dot(Color(0xFFF3E3BC),30f,-20f,7f)}
            set.box(Color(0xFF8C97B8),-5f,38f,10f,14f);set.box(Color(0xFF6E4526),-62f,52f,124f,12f);set.box(Color(0xFF6E4526),-54f,64f,9f,52f);set.box(Color(0xFF6E4526),45f,64f,9f,52f)
        }
        Row(Modifier.fillMaxSize()){
            Box(Modifier.weight(1f).fillMaxHeight().toggleable(light,role=Role.Switch,onValueChange={onLamp()}).semantics{contentDescription="Lâmpada";stateDescription=if(light)"Acesa" else "Apagada"})
            Box(Modifier.weight(1f).fillMaxHeight().toggleable(tv,role=Role.Switch,onValueChange={onTv()}).semantics{contentDescription="Televisão";stateDescription=if(tv)"Ligada" else "Desligada"})
        }
    }
}

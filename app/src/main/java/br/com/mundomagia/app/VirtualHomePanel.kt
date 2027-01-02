package br.com.mundomagia.app

import android.os.SystemClock
import android.content.Context as AndroidContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
        MagicSlider(brightness,{brightness=it},0f..100f,Modifier.semantics{contentDescription="Força da luz"},onFinished={play()})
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

/** The bedroom: the lamp on the left and the television on the right are the buttons.
 * The same room was rendered three times, dark, with only the lamp and with only the television; the lights add up. */
@Composable private fun MagicBedroom(light:Boolean,brightness:Int,tv:Boolean,onLamp:()->Unit,onTv:()->Unit){
    val motion=LocalMagicMotion.current
    val phase=scenePhase(motion,5_000,androidx.compose.animation.core.RepeatMode.Reverse,still=.5f)
    val room=castlePicture(R.drawable.bedroom_night);val lamp=castlePicture(R.drawable.bedroom_lamp);val set=castlePicture(R.drawable.bedroom_tv)
    val change=androidx.compose.animation.core.tween<Float>(if(motion)450 else 0)
    val lampLight by androidx.compose.animation.core.animateFloatAsState(if(light).25f+.75f*brightness/100f else 0f,change,label="lamp")
    val tvLight by androidx.compose.animation.core.animateFloatAsState(if(tv)1f else 0f,change,label="tv")
    val shape=RoundedCornerShape(18.dp)
    Box(Modifier.fillMaxWidth().height(300.dp).clip(shape).background(Color(0xFF0B1024)).border(2.dp,Color(0xFFB89A58),shape)){
        Canvas(Modifier.fillMaxSize().clearAndSetSemantics{}){
            val plus=androidx.compose.ui.graphics.BlendMode.Plus
            room?.let{coverArt(it)}
            lamp?.let{coverArt(it,lampLight,plus)}
            set?.let{coverArt(it,tvLight*(.86f+.14f*phase.value),plus)}
            floatingDust(phase.value,10)
        }
        Row(Modifier.fillMaxSize()){
            Box(Modifier.weight(1f).fillMaxHeight().toggleable(light,role=Role.Switch,onValueChange={onLamp()}).semantics{contentDescription="Lâmpada";stateDescription=if(light)"Acesa" else "Apagada"})
            Box(Modifier.weight(1f).fillMaxHeight().toggleable(tv,role=Role.Switch,onValueChange={onTv()}).semantics{contentDescription="Televisão";stateDescription=if(tv)"Ligada" else "Desligada"})
        }
    }
}

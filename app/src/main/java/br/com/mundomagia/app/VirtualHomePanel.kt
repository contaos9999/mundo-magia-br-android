package br.com.mundomagia.app

import android.os.SystemClock
import android.content.Context as AndroidContext
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.time.ZoneId
import java.util.UUID

@Composable fun VirtualHomePanel(onStart:()->Unit,authority:ProtectedSessionAuthority,stopEpoch:Int){
    val engine=remember{VirtualSceneEngine()}
    val context=LocalContext.current
    val store=remember{context.getSharedPreferences("virtual_scenes_v1",AndroidContext.MODE_PRIVATE)}
    var saved by remember{mutableStateOf(runCatching{(if(store.contains("scenes"))checkNotNull(store.getStringSet("scenes",null)).map(VirtualSceneCodec::decode)else PortableExperienceStore(context).read("scenes")?.let(PortableExperienceCodec::scenes).orEmpty()).sortedBy{it.name}.also{require(it.size<=20 && it.map{scene->scene.name}.distinct().size==it.size)}}.getOrNull())}
    var session by remember{mutableStateOf<PreviewSession?>(null)}
    var sessionContext by remember{mutableStateOf<SecurityContext?>(null)}
    var state by remember{mutableStateOf(engine.snapshot())}
    var name by remember{mutableStateOf("Cinema mágico")}
    var light by remember{mutableStateOf(true)}
    var tv by remember{mutableStateOf(true)}
    var brightness by remember{mutableStateOf(30f)}
    var fault by remember{mutableStateOf(false)}
    var schedule by remember{mutableStateOf(false)}
    var savedWindow by remember{mutableStateOf<SceneWindow?>(null)}
    val reportNotice=remember{NoticeState("Nenhuma cena executada")};var report by reportNotice
    var custom by remember{mutableStateOf("")}
    var customNames by remember{mutableStateOf<List<String>>(emptyList())}
    DisposableEffect(engine){onDispose{engine.stop()}}
    LaunchedEffect(stopEpoch){if(session!=null&&sessionContext?.generation!=stopEpoch){engine.stop();session=null;sessionContext=null;report="Sessão virtual encerrada"}}
    AccessibleSectionTitle("Casa encantada virtual")
    MagicGuidance("Esta casa é de faz de conta. Toque e veja a magia!",details="Somente simulação. Não conecta a lâmpadas, TV, rede, Home Assistant ou Matter.")
    MMBRSectionCard("Configuração da cena virtual") {
    OutlinedTextField(value=name,onValueChange={name=it.take(40)},label={Text("Nome da cena")},singleLine=true, shape = MMBRControlShape)
    Row{Checkbox(checked=light,onCheckedChange={light=it});Text("Lâmpada virtual ligada")}
    Text("Brilho virtual: "+brightness.toInt()+"%")
    Slider(value=brightness,onValueChange={brightness=it},valueRange=0f..100f,enabled=light)
    Row{Checkbox(checked=tv,onCheckedChange={tv=it});Text("TV virtual ligada")}
    Row{Checkbox(checked=schedule,onCheckedChange={schedule=it;savedWindow=null});Text(if(schedule&&savedWindow!=null) "Janela salva: "+savedWindow!!.zone else "Restringir cena ao horário 08h–22h local")}
    Row{Checkbox(checked=fault,onCheckedChange={fault=it});Text("Simular falha da televisão")}
    }
    fun draft()=VirtualScene(name,listOf(VirtualAction(VirtualOperation.LIGHT_POWER,if(light)1 else 0),VirtualAction(VirtualOperation.LIGHT_BRIGHTNESS,if(light)brightness.toInt() else 0),VirtualAction(VirtualOperation.TV_POWER,if(tv)1 else 0)),
        if(schedule)(savedWindow?:SceneWindow(480,1320,ZoneId.systemDefault().id)) else null)
    MagicGuidance("Guarde aqui as suas cenas de faz de conta.",details="Cenas virtuais salvas neste aparelho (até 20). Não contêm destinos reais, PIN ou credenciais.")
    fun saveScenes(rows:List<VirtualScene>):Boolean {
        if(rows.size>20)return false
        return runCatching{store.edit().putStringSet("scenes",rows.map(VirtualSceneCodec::encode).toSet()).commit()}.getOrDefault(false)
    }
    Button(enabled=saved!=null,onClick={
        val previous=saved?:return@Button;val item=draft()
        if(!item.valid()){report="Cena inválida";return@Button}
        val next=(previous.filterNot{it.name==item.name}+item).sortedBy{it.name}
        if(saveScenes(next)){saved=next;report="Cena virtual salva; nenhuma ação executada."}
        else report="Limite ou falha ao salvar; lista anterior mantida."
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Salvar cena virtual")}
    if(saved==null)MagicGuidance("Não consegui abrir as suas cenas. Elas continuam guardadas.",details="Cenas incompatíveis ou corrompidas. Dados preservados; edição de cenas salvas bloqueada.")
    MMBROptionGrid(saved.orEmpty().toList()) { item ->
        androidx.compose.foundation.layout.Column{
            OutlinedButton(onClick={
                engine.stop();session=null;sessionContext=null;name=item.name
                light=item.actions.lastOrNull{it.operation==VirtualOperation.LIGHT_POWER}?.value==1
                brightness=(item.actions.lastOrNull{it.operation==VirtualOperation.LIGHT_BRIGHTNESS}?.value?:0).toFloat()
                tv=item.actions.lastOrNull{it.operation==VirtualOperation.TV_POWER}?.value==1
                schedule=item.window!=null;savedWindow=item.window;fault=false
                report="Cena carregada para edição; inicie nova sessão se desejar simular."
            }, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text(item.name)}
            TextButton(onClick={
                val next=saved.orEmpty().filterNot{it.name==item.name}
                if(saveScenes(next)){saved=next;report="Cena removida."}else report="Falha ao remover; lista anterior mantida."
            }){Text("Excluir")}
        }
    }
    Button(onClick={onStart();val now=SystemClock.elapsedRealtime();val ctx=authority.securityContext()
        val s=PreviewSession(UUID.randomUUID().toString(),ctx.profileId?:"local-preview",now,now+300000)
        if(engine.openAuthorized(s,authority,ctx)){sessionContext=ctx;session=s;report="Sessão virtual de cinco minutos iniciada"}
        else{engine.stop();sessionContext=null;session=null;report="Contexto local recusado"}}, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Iniciar sessão virtual")}
    OutlinedButton(onClick={val a=engine.preview(draft());report=if(a.isEmpty())"Cena inválida" else "Prévia: lâmpada "+(if(light)"ligada" else "desligada")+", brilho "+(if(light)brightness.toInt() else 0)+"%, TV "+(if(tv)"ligada" else "desligada")}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Pré-visualizar cena")}
    Button(enabled=session!=null,onClick={
        val s=session?:return@Button;val now=SystemClock.elapsedRealtime()
        val r=engine.runAuthorized(draft(),PreviewInvocation(UUID.randomUUID().toString(),s.sessionId,s.profileId,Source.SIMULATED,Context.LAB,now),now,System.currentTimeMillis(),authority,sessionContext,if(fault)VirtualDevice.TELEVISION else null)
        state=engine.snapshot()
        report=r.blockedReason?:((if(r.partial)"Falha parcial simulada. " else "")+r.results.joinToString("; "){a->when(a.action.operation){VirtualOperation.LIGHT_POWER->"Lâmpada";VirtualOperation.LIGHT_BRIGHTNESS->"Brilho";VirtualOperation.TV_POWER->"TV";VirtualOperation.TV_VOLUME->"Volume"}+": "+if(a.outcome==PreviewOutcome.SIMULATED_APPLIED)"aplicado virtualmente" else "falha simulada"})
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Executar somente na simulação")}
    OutlinedButton(enabled=session!=null,onClick={report=if(engine.restoreAuthorized(SystemClock.elapsedRealtime(),authority,sessionContext))"Estado virtual anterior restaurado" else "Não há restauração disponível";state=engine.snapshot()}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Restaurar estado virtual anterior")}
    OutlinedButton(onClick={engine.stop();session=null;sessionContext=null;report="Sessão virtual encerrada"}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Encerrar sessão virtual")}
    MagicVirtualDeviceBoard(state[VirtualOperation.LIGHT_POWER]==1,state[VirtualOperation.LIGHT_BRIGHTNESS],state[VirtualOperation.TV_POWER]==1)
    NoticeText(report,revision=reportNotice.revision,persistent=false)
    Text("Validação de nome de feitiço personalizado (prévia)",style=MaterialTheme.typography.titleMedium)
    OutlinedTextField(value=custom,onValueChange={custom=it.take(40)},label={Text("Novo nome")},singleLine=true, shape = MMBRControlShape)
    Button(enabled=custom.isNotBlank(),onClick={
        if(CustomSpellRules.validName(custom,customNames)){customNames=customNames+custom.trim();custom="";report="Nome experimental aceito somente nesta sessão."}else report="Nome inválido ou conflitante."
    }, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Validar nome")}
    Text(customNames.joinToString(", "))
}

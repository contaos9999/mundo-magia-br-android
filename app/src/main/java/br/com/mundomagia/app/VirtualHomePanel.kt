package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import java.time.ZoneId
import java.util.UUID

@Composable fun VirtualHomePanel(onStart:()->Unit){
    val engine=remember{VirtualSceneEngine()}
    var session by remember{mutableStateOf<PreviewSession?>(null)}
    var state by remember{mutableStateOf(engine.snapshot())}
    var name by remember{mutableStateOf("Cinema mágico")}
    var light by remember{mutableStateOf(true)}
    var tv by remember{mutableStateOf(true)}
    var brightness by remember{mutableStateOf(30f)}
    var fault by remember{mutableStateOf(false)}
    var schedule by remember{mutableStateOf(false)}
    var report by remember{mutableStateOf("Nenhuma cena executada")}
    var custom by remember{mutableStateOf("")}
    var customNames by remember{mutableStateOf<List<String>>(emptyList())}
    DisposableEffect(engine){onDispose{engine.stop()}}
    Text("V2.0 — Casa Encantada virtual",style=MaterialTheme.typography.titleLarge)
    Text("Somente simulação. Não conecta a lâmpadas, TV, rede, Home Assistant ou Matter.")
    OutlinedTextField(value=name,onValueChange={name=it.take(40)},label={Text("Nome da cena")},singleLine=true)
    Row{Checkbox(checked=light,onCheckedChange={light=it});Text("Lâmpada virtual ligada")}
    Text("Brilho virtual: "+brightness.toInt()+"%")
    Slider(value=brightness,onValueChange={brightness=it},valueRange=0f..100f,enabled=light)
    Row{Checkbox(checked=tv,onCheckedChange={tv=it});Text("TV virtual ligada")}
    Row{Checkbox(checked=schedule,onCheckedChange={schedule=it});Text("Restringir cena ao horário 08h–22h local")}
    Row{Checkbox(checked=fault,onCheckedChange={fault=it});Text("Simular falha da televisão")}
    fun draft()=VirtualScene(name,listOf(VirtualAction(VirtualOperation.LIGHT_POWER,if(light)1 else 0),VirtualAction(VirtualOperation.LIGHT_BRIGHTNESS,if(light)brightness.toInt() else 0),VirtualAction(VirtualOperation.TV_POWER,if(tv)1 else 0)),
        if(schedule)SceneWindow(480,1320,ZoneId.systemDefault().id) else null)
    Button(onClick={onStart();val now=SystemClock.elapsedRealtime();val s=PreviewSession(UUID.randomUUID().toString(),"preview",now,now+300000);engine.open(s);session=s;report="Sessão virtual de cinco minutos iniciada"}){Text("Iniciar sessão virtual")}
    OutlinedButton(onClick={val a=engine.preview(draft());report=if(a.isEmpty())"Cena inválida" else "Prévia: lâmpada "+(if(light)"ligada" else "desligada")+", brilho "+(if(light)brightness.toInt() else 0)+"%, TV "+(if(tv)"ligada" else "desligada")}){Text("Pré-visualizar cena")}
    Button(enabled=session!=null,onClick={
        val s=session?:return@Button;val now=SystemClock.elapsedRealtime()
        val r=engine.run(draft(),PreviewInvocation(UUID.randomUUID().toString(),s.sessionId,s.profileId,Source.SIMULATED,Context.LAB,now),now,System.currentTimeMillis(),if(fault)VirtualDevice.TELEVISION else null)
        state=engine.snapshot()
        report=r.blockedReason?:((if(r.partial)"Falha parcial simulada. " else "")+r.results.joinToString("; "){a->when(a.action.operation){VirtualOperation.LIGHT_POWER->"Lâmpada";VirtualOperation.LIGHT_BRIGHTNESS->"Brilho";VirtualOperation.TV_POWER->"TV";VirtualOperation.TV_VOLUME->"Volume"}+": "+if(a.outcome==PreviewOutcome.SIMULATED_APPLIED)"aplicado virtualmente" else "falha simulada"})
    }){Text("Executar somente na simulação")}
    OutlinedButton(enabled=session!=null,onClick={report=if(engine.restore(SystemClock.elapsedRealtime()))"Estado virtual anterior restaurado" else "Não há restauração disponível";state=engine.snapshot()}){Text("Restaurar estado virtual anterior")}
    OutlinedButton(onClick={engine.stop();session=null;report="Sessão virtual encerrada"}){Text("Encerrar sessão virtual")}
    Text("Estado virtual: lâmpada "+(if(state[VirtualOperation.LIGHT_POWER]==1)"ligada" else "desligada")+" · brilho "+state[VirtualOperation.LIGHT_BRIGHTNESS]+"% · TV "+(if(state[VirtualOperation.TV_POWER]==1)"ligada" else "desligada"))
    Text(report)
    Text("Validação de nome de feitiço personalizado (prévia)",style=MaterialTheme.typography.titleMedium)
    OutlinedTextField(value=custom,onValueChange={custom=it.take(40)},label={Text("Novo nome")},singleLine=true)
    Button(enabled=custom.isNotBlank(),onClick={
        if(CustomSpellRules.validName(custom,customNames)){customNames=customNames+custom.trim();custom="";report="Nome experimental aceito somente nesta sessão."}else report="Nome inválido ou conflitante."
    }){Text("Validar nome")}
    Text(customNames.joinToString(", "))
}

package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay

@Composable internal fun CataloguePracticePanel(spell:SpellEntry,profileId:String,speech:LocalSpeechLab,stopEpoch:Int,onStopAll:()->Unit,threshold:Double){
    val guide=CatalogueGuides.entries.getValue(spell.id)
    var input by remember(spell.id,profileId){mutableStateOf(CatalogueInput.TRACE)}
    var practice by remember(spell.id,profileId){mutableStateOf<CataloguePractice?>(null)}
    var session by remember(spell.id,profileId){mutableStateOf<Int?>(null)}
    var progress by remember(spell.id,profileId){mutableIntStateOf(0)}
    var status by remember(spell.id,profileId){mutableStateOf("Escolha iniciar para praticar.")}
    val currentEpoch by rememberUpdatedState(stopEpoch)
    fun close(){practice?.cancel();practice=null;session=null}
    LaunchedEffect(stopEpoch){if(session!=null&&session!=stopEpoch){close();progress=0;status="Treino interrompido."}}
    LaunchedEffect(practice){val active=practice;if(active!=null){delay(60000);if(practice===active){close();status="Tempo encerrado. Inicie novamente."}}}
    DisposableEffect(spell.id,profileId){onDispose{practice?.cancel()}}
    AccessibleSectionTitle("Guia virtual: "+spell.name,large=false)
    Text("Sequência editorial v"+CatalogueGuides.version+": "+guide.joinToString(" → "){it.ptName()}+". Exclusiva do treino na tela, sem equivalência com gesto oficial.")
    Text("Etapas: "+progress+"/"+guide.size)
    FilterChip(selected=input==CatalogueInput.TRACE,enabled=practice==null,onClick={input=CatalogueInput.TRACE;progress=0},label={Text("Traçar gestos")})
    FilterChip(selected=input==CatalogueInput.STEP_CHOICE,enabled=practice==null,onClick={input=CatalogueInput.STEP_CHOICE;progress=0},label={Text("Alternativa por botões (sem reconhecimento)")})
    OutlinedButton(enabled=practice==null&&speech.ttsReady,onClick={onStopAll();speech.speakText(spell.name+". Treino virtual: "+guide.joinToString(", depois "){it.ptName()})}){Text("Ouvir instruções do guia")}
    Button(enabled=practice==null,onClick={
        onStopAll();session=stopEpoch+1;progress=0
        practice=CataloguePractice(spell.id,profileId,SystemClock.elapsedRealtime(),input)
        status=if(input==CatalogueInput.TRACE)"Trace a primeira etapa." else "Selecione a etapa indicada."
    }){Text("Iniciar prática do feitiço")}
    val active=practice
    if(active!=null&&session==currentEpoch){
        val expected=active.expected
        if(expected!=null&&active.input==CatalogueInput.TRACE)key(progress){
            TouchTrainingPad(expected,!speech.speaking&&!speech.listening,onStart={},onComplete={points->
                if(practice===active&&session==currentEpoch){
                    val result=active.submit(GestureTrace(profileId,Source.SIMULATED,points,true),SystemClock.elapsedRealtime(),threshold)
                    progress=active.completedSteps
                    status=when(result){
                        CataloguePracticeResult.STEP_ACCEPTED->"Etapa aceita. Continue."
                        CataloguePracticeResult.COMPLETED->{close();"Sequência virtual concluída. Nenhum efeito físico."}
                        CataloguePracticeResult.RETRY->"Traçado não aceito. Repita esta etapa, sem perder as anteriores."
                        CataloguePracticeResult.CLOSED->{close();"Sessão encerrada."}
                    }
                }
            })
        }
        if(expected!=null&&active.input==CatalogueInput.STEP_CHOICE){
            Text("Próxima etapa: "+expected.ptName())
            for(g in LabGesture.entries)OutlinedButton(onClick={
                if(practice===active&&session==currentEpoch){
                    val result=active.choose(g,profileId,SystemClock.elapsedRealtime());progress=active.completedSteps
                    status=when(result){
                        CataloguePracticeResult.STEP_ACCEPTED->"Escolha correta. Continue."
                        CataloguePracticeResult.COMPLETED->{close();"Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico."}
                        CataloguePracticeResult.RETRY->"Escolha diferente da etapa. Tente novamente."
                        CataloguePracticeResult.CLOSED->{close();"Sessão encerrada."}
                    }
                }
            }){Text("Escolher "+g.ptName())}
        }
        OutlinedButton(onClick={close();progress=0;status="Treino cancelado."}){Text("Cancelar prática do feitiço")}
    }
    Text(status)
}

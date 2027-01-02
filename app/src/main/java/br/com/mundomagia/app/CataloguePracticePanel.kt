package br.com.mundomagia.app

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics

import br.com.mundomagia.domain.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

internal const val TRACE_KEPT="Você conseguiu! Treino guardado."

@Composable internal fun CataloguePracticePanel(spell:SpellEntry,profileId:String,speech:LocalSpeechLab,stopEpoch:Int,onStopAll:()->Unit,threshold:Double,
    authority:ProtectedSessionAuthority,motionAllowed:Boolean=false,onSaveTrace:suspend (CataloguePractice,String,SecurityContext)->Boolean){
    val guide=CatalogueGuides.entries.getValue(spell.id)
    val view = LocalView.current
    var input by remember(spell.id,profileId){mutableStateOf(CatalogueInput.TRACE)}
    var practice by remember(spell.id,profileId){mutableStateOf<CataloguePractice?>(null)}
    var session by remember(spell.id,profileId){mutableStateOf<Int?>(null)}
    var original by remember(spell.id,profileId){mutableStateOf<SecurityContext?>(null)}
    var attemptId by remember(spell.id,profileId){mutableStateOf<String?>(null)}
    var saving by remember(spell.id,profileId){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    var progress by remember(spell.id,profileId){mutableIntStateOf(0)}
    var hint by remember(spell.id,profileId){mutableStateOf<String?>(null)};var tries by remember(spell.id,profileId){mutableIntStateOf(0)}
    var recognizedGeneration by remember(spell.id,profileId){mutableStateOf<Int?>(null)}
    var retryReceipt by remember(spell.id,profileId,authority){mutableStateOf<GestureAudioReceipt?>(null)}
    val statusNotice=remember(spell.id,profileId){NoticeState("Escolha iniciar para praticar.") };var status by statusNotice
    val currentEpoch by rememberUpdatedState(stopEpoch)
    val confirmationBusy = speech.gestureConfirmationBusy
    var mishapSerial by remember(spell.id,profileId){mutableIntStateOf(0)}
    var mishapCue by remember(spell.id,profileId){mutableStateOf<Int?>(null)}
    fun close(){mishapCue=null;hint=null;tries=0;practice?.cancel();practice=null;session=null;original=null;attemptId=null}
    fun live(context:SecurityContext?)=context?.profileId==profileId&&
        authority.decisionForLocalContext(context)==PolicyDecision.LOCAL_ONLY
    fun saveCompleted(active:CataloguePractice,recognizedAt:Long){
        val context=original
        val id=attemptId
        close()
        if(context==null||id==null||!live(context)){
            progress=0;status="O treino parou e não foi guardado.";return
        }
        active.confirmedAudio(authority,context,recognizedAt)?.let {
            retryReceipt = it
            recognizedGeneration = context.generation
            speech.confirmGesture(it)
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        saving=true;status="Guardando o treino..."
        scope.launch{
            try{
                val saved=onSaveTrace(active,id,context)
                status=if(saved)TRACE_KEPT
                    else "O treino não foi guardado. Tente de novo."
                if(!saved)progress=0
            }catch(e:CancellationException){throw e}catch(_:Exception){
                progress=0;status="Não sei se o treino foi guardado."
            }finally{saving=false}
        }
    }
    LaunchedEffect(stopEpoch){if(session!=null&&session!=stopEpoch){close();progress=0;status="Treino interrompido."}}
    DisposableEffect(spell.id,profileId){onDispose{practice?.cancel()}}
    AccessibleSectionTitle("Desenhe "+spell.name,large=false)
    SpellGestureSymbol(guide,Modifier.fillMaxWidth().height(120.dp),done=if(practice!=null||progress>0)progress else null,motion=motionAllowed)
    MagicGuidance("Passe o dedo assim: "+guide.joinToString(", depois "){it.ptName()}+".")
    MagicProgressTrack("Etapas: "+progress+"/"+guide.size,progress,guide.size)
    // The good result is written here, beside the drawing: a window would cover the film of the spell.
    NoticeText(status,revision=statusNotice.revision,persistent=saving||status==TRACE_KEPT||(practice!=null&&status in setOf("Faça o primeiro desenho.","Toque no desenho que brilha.")))
    if (confirmationBusy) MagicGuidance("Espere o som acabar.")
    if(practice==null)Button(modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!saving&&!confirmationBusy,onClick={
        if(speech.gestureConfirmationBusy)return@Button
        recognizedGeneration=null
        val previous=retryReceipt;retryReceipt=null
        if(input!=CatalogueInput.TRACE||!authority.continueLocalGesture(previous,profileId))onStopAll()
        progress=0
        val context=authority.securityContext()
        if(!live(context)){close();status="Não deu para começar. Tente de novo.";return@Button}
        val next=CataloguePractice.open(CatalogueGuides.deliver(spell.id),spell.id,profileId,SystemClock.elapsedRealtime(),input,context,authority)
        if(next==null){close();status="Este feitiço não abriu. Tente outro.";return@Button}
        original=context;session=context.generation;attemptId=next.attemptId
        practice=next
        status=if(input==CatalogueInput.TRACE)"Faça o primeiro desenho." else "Toque no desenho que brilha."
    }, shape = MMBRControlShape, colors = mmbrPrimaryColors()){Text("Começar")}
    val active=practice
    if(active!=null&&session==currentEpoch){
        val expected=active.expected
        if(expected!=null&&active.input==CatalogueInput.TRACE)key(progress){
            TouchTrainingPad(expected,!confirmationBusy,onStart={mishapCue=null},onComplete={points->
                if(practice===active&&session==currentEpoch&&live(original)&&!speech.gestureConfirmationBusy){
                    val now=SystemClock.elapsedRealtime()
                    val calibration=MotionCalibrator.calibrate(profileId,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
                    val result=active.submit(GestureTrace(profileId,Source.SIMULATED,points,true),now,threshold,calibration)
                    tries++;hint=null
                    progress=active.completedSteps
                    when(result){
                        CataloguePracticeResult.STEP_ACCEPTED->hint="Muito bem! Agora faça o próximo."
                        CataloguePracticeResult.COMPLETED->saveCompleted(active,now)
                        CataloguePracticeResult.RETRY->{
                            if(motionAllowed&&!speech.speaking&&live(original)){mishapSerial++;mishapCue=mishapSerial}
                            hint=GestureCoach.hint(expected,points)
                        }
                        CataloguePracticeResult.CLOSED->{close();status="Parou por aqui."}
                    }
                }
            },motionAllowed=motionAllowed)
        }
        GestureHint(hint)
        TouchSessionClock(active,tries,tries>0){close();progress=0;status="A magia descansou. Toque em iniciar para tentar de novo."}
        if(expected!=null&&active.input==CatalogueInput.STEP_CHOICE){
            MagicGuidance("Próxima etapa: "+expected.ptName())
            MMBROptionGrid(LabGesture.entries.toList()) { g -> OutlinedButton(modifier=Modifier.heightIn(min=48.dp),onClick={
                if(practice===active&&session==currentEpoch&&live(original)){
                    tries++
                    val result=active.choose(g,profileId,SystemClock.elapsedRealtime());progress=active.completedSteps
                    status=when(result){
                        CataloguePracticeResult.STEP_ACCEPTED->"Escolha correta. Continue."
                        CataloguePracticeResult.COMPLETED->{close();"Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico."}
                        CataloguePracticeResult.RETRY->"Escolha diferente da etapa. Tente novamente."
                        CataloguePracticeResult.CLOSED->{close();"Parou por aqui."}
                    }
                }
            }, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Escolher "+g.ptName())}
            }
        }
        OutlinedButton(modifier=Modifier.heightIn(min=48.dp),onClick={close();progress=0;status="Treino cancelado."}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Cancelar prática do feitiço")}
    }
    // Other ways to practise stay after the drawing, so the first button a child sees is the one that starts.
    MMBROptionGrid(listOf(0,1,2,3)) { action ->
        when(action) {
            0 -> { FilterChip(modifier=Modifier.heightIn(min=48.dp),selected=input==CatalogueInput.TRACE,enabled=practice==null&&!saving,onClick={input=CatalogueInput.TRACE;progress=0},label={Text("Traçar gestos")}, shape = MMBRControlShape, colors = mmbrChoiceColors()) }
            1 -> { FilterChip(modifier=Modifier.heightIn(min=48.dp),selected=input==CatalogueInput.STEP_CHOICE,enabled=practice==null&&!saving,onClick={input=CatalogueInput.STEP_CHOICE;progress=0},label={Text("Alternativa por botões (sem reconhecimento)")}, shape = MMBRControlShape, colors = mmbrChoiceColors()) }
            2 -> { OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=practice==null&&!saving&&speech.spellAudioEnabled,onClick={speech.speakSpellReference(spell)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Ouvir pronúncia individual")} }
            3 -> { OutlinedButton(modifier=Modifier.heightIn(min=48.dp),enabled=practice==null&&!saving&&speech.ttsReady,onClick={speech.speakGuide(spell)}, shape = MMBRControlShape, colors = mmbrSecondaryColors()){Text("Ouvir instruções do Aprendiz")} }
            else -> Unit
        }
    }
    var preview by remember(spell.id,profileId){mutableStateOf(false)}
    var previewStep by remember(spell.id,profileId){mutableIntStateOf(0)}
    if(practice==null&&!saving){
        OutlinedButton(onClick={preview=!preview}){Text(if(preview) "Fechar demonstração" else "Demonstrar movimento")}
        if(preview){
            MagicGuidance("Movimento ${previewStep+1} de ${guide.size}. Olhe o brilho andar. Aqui é só para olhar.")
            TouchTrainingPad(guide[previewStep],false,{}, {},motionAllowed=motionAllowed,demonstration=true)
            OutlinedButton(onClick={previewStep=(previewStep+1)%guide.size}){Text("Próxima etapa / repetir")}
        }
    }
    OpenCasterPracticeMishapFeedback(mishapCue, original, authority, motionAllowed,
        stillAllowed={practice!=null&&session==currentEpoch&&live(original)&&!speech.speaking&&!speech.gestureConfirmationBusy},
        onDismiss={if(mishapCue==it)mishapCue=null})
    if(recognizedGeneration==stopEpoch)CanonicalSpellVisualFeedback(spell.id)
}

package br.com.mundomagia.app
import android.os.SystemClock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import br.com.mundomagia.domain.*

@Composable fun PersonalThresholdPanel(profile:ProfileRow,onStart:()->Unit,onChange:(ThresholdModel)->Unit){
    val context=LocalContext.current
    val store=remember(profile.id){PersonalThresholdStore(context,profile.id)}
    var model by remember(profile.id){mutableStateOf(store.current())}
    var training by remember(profile.id){mutableStateOf<List<LabeledScore>>(emptyList())}
    var validation by remember(profile.id){mutableStateOf<List<LabeledScore>>(emptyList())}
    var validating by remember(profile.id){mutableStateOf(false)}
    var negative by remember(profile.id){mutableStateOf(false)}
    var target by remember(profile.id){mutableStateOf(LabGesture.UP)}
    val statusNotice=remember(profile.id){NoticeState("Colete exemplos deliberados, sem varinha.")};var status by statusNotice
    LaunchedEffect(profile.id){onChange(model)}
    Text("Personalização do reconhecimento na tela",style=MaterialTheme.typography.titleMedium)
    MagicGuidance("Modelo "+model.version+" · limiar "+(model.threshold*100).toInt()+"%. Amostras de treino e validação separadas; apenas o limiar é salvo. Não altera o driver físico.")
    MagicGuidance("Faça ao menos um exemplo de cada um dos seis gestos e seis negativos em cada conjunto. Negativo: desenhe algo que não deveria ser aceito. Não repita intencionalmente uma amostra.")
    FilterChip(selected=validating,onClick={validating=!validating},label={Text(if(validating)"Coletando validação reservada" else "Coletando treino")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    FilterChip(selected=negative,onClick={negative=!negative},label={Text(if(negative)"Exemplo negativo" else "Exemplo positivo")}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    MMBROptionGrid((LabGesture.entries).toList()) { g ->
        FilterChip(selected=target==g,onClick={target=g},label={Text(g.ptName())}, shape = MMBRControlShape, colors = MMBRChoiceColors())
    }
    TouchTrainingPad(target,(if(validating)validation.size else training.size)<120,onStart,onComplete={points->
        val now=SystemClock.elapsedRealtime()
        val cal=MotionCalibrator.calibrate(profile.id,Source.SIMULATED,TrajectoryRecognizer.stillFixture(now))
        val c=TrajectoryRecognizer.recognize(GestureTrace(profile.id,Source.SIMULATED,points,true),cal,now,.85)
        val sample=LabeledScore(if(negative)null else target,c.spellId,c.confidence)
        if(validating&&validation.size<120)validation=validation+sample else if(!validating&&training.size<120)training=training+sample
        status="Exemplo registrado apenas nesta sessão."
    })
    Text("Treino: "+training.size+" · Validação: "+validation.size)
    Button(onClick={
        val proposal=AdaptiveThreshold.propose(model,training,validation)
        status=if(proposal!=null&&store.apply(proposal)){
            model=store.current();onChange(model)
            "Modelo atualizado: acertos "+proposal.validation.correct+"/"+proposal.validation.positives+", falsos aceites "+proposal.validation.falseAccepts+"/"+proposal.validation.negatives+" no conjunto reservado."
        }else "Nenhuma atualização: evidência insuficiente ou perda de desempenho."
        training=emptyList();validation=emptyList()
    },enabled=training.size>=12&&validation.size>=12, shape = MMBRControlShape, colors = MMBRPrimaryColors()){Text("Validar e aplicar uma única vez")}
    OutlinedButton(onClick={if(store.rollback()){model=store.current();onChange(model);status="Modelo revertido."}else status="Não foi possível reverter.";training=emptyList();validation=emptyList()}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Reverter modelo")}
    OutlinedButton(onClick={training=emptyList();validation=emptyList();status="Amostras descartadas."}, shape = MMBRControlShape, colors = MMBRSecondaryColors()){Text("Descartar amostras")}
    NoticeText(status,revision=statusNotice.revision)
}

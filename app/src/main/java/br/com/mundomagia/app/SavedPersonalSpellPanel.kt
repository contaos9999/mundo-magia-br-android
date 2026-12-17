package br.com.mundomagia.app
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay
import kotlin.math.*

@Composable internal fun SavedPersonalSpellPanel(
    profile: String, spells: List<PersonalSpell>, speech: LocalSpeechLab, stopEpoch: Int,
    onStopAll: () -> Unit, authority: ProtectedSessionAuthority,
    fixedSpellId: String? = null,
) {
    if (spells.isEmpty()) return
    var selected by remember(profile,fixedSpellId) { mutableStateOf(fixedSpellId ?: spells.first().id) }
    val current = spells.singleOrNull { it.id == selected }
    var attempt by remember(profile, spells) { mutableStateOf<GestureSpellSession?>(null) }
    var session by remember(profile, spells) { mutableStateOf<Int?>(null) }
    var consumer by remember(profile, spells){mutableStateOf<PersonalTrainingSpellConsumer?>(null)}
    var count by remember(profile, spells) { mutableIntStateOf(0) }
    var effect by remember(profile, spells) { mutableStateOf<PersonalEffect?>(null) }
    val statusNotice=remember(profile){NoticeState("Escolha um feitiço salvo para praticar.")};var status by statusNotice

    fun clear() { attempt?.cancel(); attempt = null; consumer=null; session = null; count = 0; effect = null }
    LaunchedEffect(stopEpoch, spells) {
        if (session != stopEpoch) clear()
        if (current == null && fixedSpellId == null) selected = spells.first().id
    }
    DisposableEffect(profile, spells) { onDispose { attempt?.cancel() } }
    LaunchedEffect(attempt) {
        if (attempt != null) { delay(GestureSpellSession.SESSION_MS); clear(); status = "Tempo de treino encerrado." }
    }
    AccessibleSectionTitle("Praticar feitiços pessoais salvos")
    Text("Trace os dois movimentos. Efeito apenas virtual.")
    if(fixedSpellId==null) MMBROptionGrid(spells.toList()) { spell ->
        FilterChip(selected == spell.id, { selected = spell.id; clear() }, enabled = attempt == null, label = { Text(spell.name) })
    }
    if (current != null) {
        AccessibleSectionTitle(current.name)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp)){
            listOf(current.first,current.second).forEach{g->Column(Modifier.weight(1f)){PersonalGestureSymbol(g,Modifier.fillMaxWidth().height(80.dp),Color(0xFFE7C77F));Text(g.ptName())}}
        }
        OutlinedButton(enabled = speech.ttsReady, onClick = { speech.speakText(current.name) }) { Text("Ouvir nome do feitiço") }
        Button(enabled = attempt == null, onClick = {
            onStopAll()
            val context = authority.securityContext()
            attempt = if (context.profileId == profile) GestureSpellSession.personal(
                authority, context, Source.SIMULATED, SystemClock.elapsedRealtime(), .90, spells,
            ) else null
            consumer=attempt?.let{PersonalTrainingSpellConsumer(it.localEventSessionId,profile,current,context,authority)}
            session = context.generation
            count = 0
            effect = null
            status = if (attempt != null) "Sessão virtual iniciada." else "Catálogo pessoal indisponível."
        }) { Text("Iniciar prática pessoal") }
        val open = attempt
        if (open != null && session == stopEpoch) {
            LinearProgressIndicator(progress={count/2f},modifier=Modifier.fillMaxWidth(),color=Color(0xFFB89A58))
            Text("Movimentos: $count/2")
            if (count < 2) key(count) {
                TouchTrainingPad(if (count == 0) current.first else current.second, true, onStart = {}, onComplete = { points ->
                    if (attempt === open && open.trace(GestureTrace(profile, Source.SIMULATED, points, true),
                            SystemClock.elapsedRealtime())) {
                        count++
                    } else { clear(); status = "Traçado recusado. Reinicie a prática." }
                })
            }
            OutlinedButton(enabled = count == 2, onClick = {
                val now=SystemClock.elapsedRealtime()
                val result=consumer?.consume(open.finishLocalEvent(now),now)
                clear()
                effect = result?.effect
                status = if (effect != null) "Feitiço pessoal reconhecido." else "Sequência recusada."
            }) { Text("Finalizar sequência pessoal") }
            TextButton(onClick = { clear(); status = "Prática encerrada." }) { Text("Cancelar prática") }
        }
    }
    effect?.let{result->
        val color=MaterialTheme.colorScheme.primary
        val desc=when(result){PersonalEffect.STAR->"Estrela virtual";PersonalEffect.SHIELD->"Escudo virtual";PersonalEffect.FLOWER->"Flor virtual"}
        Canvas(Modifier.fillMaxWidth().height(120.dp).semantics{contentDescription=desc}){
            val radius=size.minDimension*.32f
            when(result){
                PersonalEffect.STAR->{val path=Path();for(i in 0..9){val a=i*PI/5-PI/2;val rr=if(i%2==0)radius else radius*.42f;val x=center.x+(cos(a)*rr).toFloat();val y=center.y+(sin(a)*rr).toFloat();if(i==0)path.moveTo(x,y)else path.lineTo(x,y)};path.close();drawPath(path,color)}
                PersonalEffect.SHIELD->{drawCircle(color.copy(alpha=.25f),radius,center);drawCircle(color,radius,center,style=Stroke(4.dp.toPx()))}
                PersonalEffect.FLOWER->{for(i in 0..5){val a=i*PI/3;drawCircle(color,radius*.45f,Offset(center.x+(cos(a)*radius*.7).toFloat(),center.y+(sin(a)*radius*.7).toFloat()))};drawCircle(color.copy(alpha=.7f),radius*.25f,center)}
            }
        }
        Text(desc)
    }
    NoticeText(status,revision=statusNotice.revision,persistent=attempt!=null&&status=="Sessão virtual iniciada.")
}

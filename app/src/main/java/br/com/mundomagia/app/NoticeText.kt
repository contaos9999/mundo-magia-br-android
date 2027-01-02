package br.com.mundomagia.app

import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.util.concurrent.atomic.AtomicLong
import kotlin.reflect.KProperty

// Retained only for source compatibility; result windows do not use a timeout.
internal const val NOTICE_DURATION_MS=5000L
private val messageSequence=AtomicLong(0)
internal class NoticeState<T>(initial:T) {
    private var value by mutableStateOf(initial)
    var revision by mutableLongStateOf(0L)
        private set
    operator fun getValue(thisRef:Any?,property:KProperty<*>):T=value
    operator fun setValue(thisRef:Any?,property:KProperty<*>,next:T){
        value=next
        revision=messageSequence.incrementAndGet()
    }
}

internal enum class MagicNoticeKind(val title:String,val accent:Color,val action:String){
    INFORMATION("Comunicado mágico",Color(0xFFB6D5FC),"Entendi"),
    SUCCESS("Jornada atualizada",Color(0xFF83D9AF),"OK"),
    ATTENTION("Atenção",Color(0xFFFFD27E),"Entendi"),
    ERROR("Não foi possível concluir",Color(0xFFFFA3A3),"Fechar"),
    ACHIEVEMENT("Uma nova conquista",Color(0xFFFFD27E),"Continuar"),
    CRITICAL("Aviso de segurança",Color(0xFFFFA3A3),"Ciente do aviso")
}
/** The plain words of the screens for something that did not happen. Without them such a notice would look like good news. */
private val plainAttention=listOf("não deu","não confere","não serve","não respond","não aceita","não abri","não valeu","não sei se","não achei",
    "não foi feito","não foi guardad","não está","nada foi enviado","nada foi liberado","tente de novo","tempo acabou")
internal fun magicNoticeKind(message:String):MagicNoticeKind{
    val t=message.lowercase(java.util.Locale.ROOT)
    val completed=Regex("\\b(salvo|salva|salvos|salvas|concluíd[oa]s?|criad[oa]s?|atualizad[oa]s?|reconhecid[oa]s?|restaurad[oa]s?|confirmad[oa]s?|importad[oa]s?|registrad[oa]s?)\\b")
    return when{
        listOf("não confirmada","não confirmado","não foi possível","falha","inválid","recusad","indisponíve","incompatíve","bloquead","rejeitad","não autorizad","não registrad","não salv","não foi salv","não foi conclu","não conclu","não reconhec","não aceit","não revog","sem sucesso").any{it in t}->MagicNoticeKind.ERROR
        (plainAttention+listOf("atenção","expirad","cancelad","revogad","interrompid","desconectad")).any{it in t}->MagicNoticeKind.ATTENTION
        listOf("medalha:","medalha conquistada","nova conquista").any{it in t}->MagicNoticeKind.ACHIEVEMENT
        completed.containsMatchIn(t)&&!listOf("não ","sem ","aguard","pendente","tentativ","se ","pode ","para ").any{it in t}->MagicNoticeKind.SUCCESS
        else->MagicNoticeKind.INFORMATION
    }
}
internal data class MagicNoticeEvent(val id:Long,val message:String,val kind:MagicNoticeKind,val modifier:Modifier=Modifier,val onAcknowledged:(()->Unit)?=null)
internal class MagicNoticeQueue {
    private val pending=mutableStateListOf<MagicNoticeEvent>()
    private val delivered=LinkedHashSet<Long>()
    val current:MagicNoticeEvent? get()=pending.firstOrNull()
    private var films by mutableIntStateOf(0)
    private var scenes by mutableIntStateOf(0)
    fun beginFilm(){films++}
    fun endFilm(){films=(films-1).coerceAtLeast(0)}
    fun beginScene(){scenes++}
    fun endScene(){scenes=(scenes-1).coerceAtLeast(0)}
    /** A film is covered only by a safety warning. Over a story or a duel, good news waits for the end. Nothing is lost: it is shown after. */
    val visible:MagicNoticeEvent? get()=when{
        films>0->pending.firstOrNull{it.kind==MagicNoticeKind.CRITICAL}
        scenes>0->pending.firstOrNull{it.kind!=MagicNoticeKind.SUCCESS&&it.kind!=MagicNoticeKind.ACHIEVEMENT}
        else->current
    }
    val count:Int get()=pending.size
    fun holds(id:Long)=pending.any{it.id==id}
    var confirmationCount by mutableIntStateOf(0)
        private set
    fun beginConfirmation(){confirmationCount++}
    fun endConfirmation(){confirmationCount=(confirmationCount-1).coerceAtLeast(0)}
    fun offer(event:MagicNoticeEvent){
        if(!delivered.add(event.id))return
        if(delivered.size>4096)delivered.remove(delivered.first())
        // Distinct actions retain their acknowledgments, even when the message text is identical.
        if(event.kind==MagicNoticeKind.CRITICAL){
            pending.removeAll{it.kind==MagicNoticeKind.CRITICAL&&it.message==event.message}
            pending.add(0,event)
        } else pending.add(event)
    }
    fun acknowledge(id:Long){
        val index=pending.indexOfFirst{it.id==id}
        if(index<0)return
        pending.removeAt(index).onAcknowledged?.invoke()
    }
}
internal val LocalMagicNoticeQueue=compositionLocalOf<MagicNoticeQueue?>{null}
internal val LocalMagicEmergency=compositionLocalOf<(() -> Unit)?>{null}
internal val LocalMagicMotion=compositionLocalOf{false}

@Composable internal fun MagicNoticeScope(profileKey:String?,onEmergency:(()->Unit)?=null,motionAllowed:Boolean=false,content:@Composable ()->Unit){
    val queue=remember(profileKey){MagicNoticeQueue()}
    CompositionLocalProvider(LocalMagicNoticeQueue provides queue,LocalMagicEmergency provides onEmergency,LocalMagicMotion provides motionAllowed,content=content)
}

/** While this is on screen a film is playing, and no result window opens over it. */
@Composable internal fun MagicFilmHold(){
    val queue=LocalMagicNoticeQueue.current
    DisposableEffect(queue){queue?.beginFilm();onDispose{queue?.endFilm()}}
}
/** The same for a place with its own results on screen: medals wait, and a problem still shows. */
@Composable internal fun MagicSceneHold(){
    val queue=LocalMagicNoticeQueue.current
    DisposableEffect(queue){queue?.beginScene();onDispose{queue?.endScene()}}
}

/** A platform dialog isolates touch, keyboard and accessibility focus. Emergency stays inside the window. */
@Composable internal fun MagicNoticeViewport(modifier:Modifier=Modifier,content:@Composable ()->Unit){
    val queue=LocalMagicNoticeQueue.current
    val event=queue?.let{if(it.confirmationCount==0)it.visible else null}
    Box(modifier){content()}
    if(event!=null)key(event.id){
        MagicResultDialog(event,queue.count,{queue.acknowledge(event.id)})
    }
}

@Composable private fun MagicResultDialog(event:MagicNoticeEvent,count:Int,onClose:()->Unit){
    Dialog(onDismissRequest={},properties=DialogProperties(dismissOnBackPress=false,dismissOnClickOutside=false)){
        MagicNoticeWindow(event,count,onClose,Modifier.fillMaxWidth().widthIn(max=440.dp).heightIn(max=560.dp))
    }
}

@Composable private fun MagicNoticeSymbol(kind:MagicNoticeKind){
    Canvas(Modifier.size(40.dp)){
        val w=size.width;val h=size.height;val c=kind.accent
        polishedStone(center,w*.46f,androidx.compose.ui.graphics.lerp(Color(0xFF0B1830),c,.32f))
        fun rod(p:List<Offset>)=metalRod(p.map{Offset(it.x*w,it.y*h)},w*.05f,c)
        when(kind){
            MagicNoticeKind.SUCCESS->rod(listOf(Offset(.29f,.51f),Offset(.44f,.65f),Offset(.72f,.35f)))
            MagicNoticeKind.ACHIEVEMENT->star(center,w*.34f,c)
            else->{rod(listOf(Offset(.5f,.27f),Offset(.5f,.54f)));polishedStone(Offset(w*.5f,h*.71f),w*.06f,c)}
        }
    }
}

@Composable private fun MagicNoticeWindow(event:MagicNoticeEvent,count:Int,onClose:()->Unit,modifier:Modifier=Modifier){
    val accent=event.kind.accent
    val emergency=LocalMagicEmergency.current
    val motion=LocalMagicMotion.current
    var entered by remember(event.id){mutableStateOf(false)}
    LaunchedEffect(event.id){entered=true}
    val reveal by animateFloatAsState(if(!motion||entered)1f else 0f,animationSpec=tween(if(motion)180 else 0),label="magicNoticeReveal")
    Surface(modifier.graphicsLayer{alpha=reveal;scaleX=if(motion).97f+.03f*reveal else 1f;scaleY=if(motion).97f+.03f*reveal else 1f}.semantics{paneTitle=event.kind.title;liveRegion=if(event.kind==MagicNoticeKind.CRITICAL)LiveRegionMode.Assertive else LiveRegionMode.Polite},shape=RoundedCornerShape(20.dp),color=Color(0xFF101F35),contentColor=Color(0xFFF8F1E2),border=BorderStroke(2.dp,accent),shadowElevation=12.dp){
        Column(Modifier.background(Brush.verticalGradient(listOf(Color(0xFF24354F),Color(0xFF091426)))).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
            // Emergency and acknowledgment remain outside the scrolling message.
            if(emergency!=null)Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
                Text("Parada de emergência",style=MaterialTheme.typography.labelMedium,modifier=Modifier.weight(1f),color=Color(0xFFFFD9D9))
                AccessibleEmergencyStop(emergency)
            }
            Column(Modifier.weight(1f,fill=false).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)){
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                    MagicNoticeSymbol(event.kind)
                    Column(Modifier.weight(1f)){
                        Text("MUNDO MAGIA BR",color=accent,style=MaterialTheme.typography.labelSmall)
                        Text(event.kind.title,color=accent,style=MaterialTheme.typography.titleLarge,modifier=Modifier.semantics{heading()})
                    }
                }
                HorizontalDivider(color=accent.copy(alpha=.4f))
                Text(event.message,modifier=event.modifier.fillMaxWidth(),color=Color(0xFFF8F1E2),style=MaterialTheme.typography.bodyLarge.merge(JustifiedParagraph))
                if(count>1)Text("${count-1} comunicado(s) aguardando leitura",style=MaterialTheme.typography.labelMedium,color=accent)
            }
            Button(onClick=onClose,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(12.dp),colors=ButtonDefaults.buttonColors(containerColor=accent,contentColor=Color(0xFF091426))){Text(event.kind.action)}
        }
    }
}

/** Reads a short text aloud with the narration already installed on this device. */
internal class MagicVoice(val available:()->Boolean,val speak:(String,()->Unit)->Unit,val stop:()->Unit,val speaking:()->Boolean={false})
internal val LocalMagicVoice=staticCompositionLocalOf<MagicVoice?>{null}

/** Hidden, not disabled, when there is no voice: the text already says everything. */
@Composable internal fun ListenButton(text:String,color:Color=Color(0xFFFFD27E)){
    val voice=LocalMagicVoice.current
    if(voice==null||text.length !in 1..500||!voice.available())return
    IconButton(onClick={voice.speak(text){}},modifier=Modifier.size(48.dp).semantics{contentDescription="Ouvir"}){
        Image(painterResource(R.drawable.obj_horn),null,Modifier.size(44.dp))
    }
}

/** Stable instructions and live progress are not modal events. One short sentence with a voice;
 * [details] keeps the complete text for the adult, folded. */
@Composable internal fun MagicGuidance(message:String,modifier:Modifier=Modifier,style:TextStyle=LocalTextStyle.current,details:String?=null){
    if(message.isBlank())return
    val glow=scenePhase(LocalMagicMotion.current,2_400,androidx.compose.animation.core.RepeatMode.Reverse,still=1f)
    Surface(modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),color=Color(0xFF14243B),contentColor=Color(0xFFF8F1E2)){
        Column(Modifier.padding(horizontal=12.dp,vertical=6.dp)){
            Row(Modifier.heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)){
                Canvas(Modifier.size(28.dp)){
                    drawCircle(Color(0xFFFFD27E).copy(alpha=.10f+.18f*glow.value),size.minDimension*.5f)
                    star(center,size.minDimension*.36f)
                }
                Text(message,modifier=modifier.weight(1f).semantics{liveRegion=LiveRegionMode.Polite},style=style.merge(JustifiedParagraph))
                ListenButton(message)
            }
            if(details!=null)GuardianNote(details)
        }
    }
}

/** Technical explanations stay complete and one touch away, without being the first thing a child sees. */
@Composable internal fun GuardianNote(text:String){
    var open by androidx.compose.runtime.saveable.rememberSaveable(text){mutableStateOf(false)}
    TextButton(onClick={open=!open},modifier=Modifier.heightIn(min=48.dp),contentPadding=PaddingValues(0.dp)){
        Text(if(open)"Para o responsável  −" else "Para o responsável  +",style=MaterialTheme.typography.labelLarge,color=Color(0xFFE7C77F))
    }
    if(open)Text(text,Modifier.fillMaxWidth().padding(bottom=8.dp),style=MaterialTheme.typography.bodyMedium.merge(JustifiedParagraph))
}

/** Justified on both margins; Portuguese hyphenation avoids wide gaps between words. */
private val justifiedParagraph=TextStyle(textAlign=androidx.compose.ui.text.style.TextAlign.Justify,
    hyphens=androidx.compose.ui.text.style.Hyphens.Auto,lineBreak=androidx.compose.ui.text.style.LineBreak.Paragraph,
    localeList=androidx.compose.ui.text.intl.LocaleList("pt-BR"))
/** With large letters few words fit in a line, and justifying them opens holes in the sentence. */
internal val JustifiedParagraph:TextStyle @Composable get()=
    if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.3f)justifiedParagraph.copy(textAlign=androidx.compose.ui.text.style.TextAlign.Start) else justifiedParagraph

/** No layout node for results. Persistent means written on the page: an instruction, progress or the result of a magic that is itself on screen. */
@Composable internal fun NoticeText(message:String?,modifier:Modifier=Modifier,revision:Long=0L,persistent:Boolean=false,style:TextStyle=LocalTextStyle.current,critical:Boolean=false,onAcknowledged:(()->Unit)?=null){
    val host=LocalMagicNoticeQueue.current
    val fallback=remember{MagicNoticeQueue()}
    val queue=host?:fallback
    // State-only callers get an event only on change. NoticeState callers have globally unique revisions.
    val initial=remember{message}
    val localId=remember(message,revision,persistent,critical){messageSequence.incrementAndGet()}
    val actionable=!message.isNullOrBlank()&&(!persistent||critical)&&(revision>0L||message!=initial||critical)
    val id=if(revision>0L)revision else localId
    LaunchedEffect(queue,message,revision,persistent,critical){
        if(actionable){
            queue.offer(MagicNoticeEvent(id,message,if(critical)MagicNoticeKind.CRITICAL else magicNoticeKind(message),modifier,onAcknowledged))
        }
    }
    // The next piece of work can start with the result still open: the same words are not repeated behind it.
    if(persistent&&!critical&&!message.isNullOrBlank()&&!queue.holds(id))MagicGuidance(message,modifier,style)
    // Isolated Compose previews/tests: use the same manually dismissed window without the app host.
    if(host==null)fallback.current?.let{event->key(event.id){
        MagicResultDialog(event,fallback.count,{fallback.acknowledge(event.id)})
    }}
}

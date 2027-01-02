package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.hypot
import kotlin.math.min

fun LabGesture.ptName()=when(this){
    LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"
}

private val GuideGold=Color(0xFFE7C77F)
private val StartBlue=Color(0xFF7FD9FF)
private val MagicTrail=Color(0xFFFFF4C9)

/** The movement on the screen, from the same data the recognizer uses. */
internal fun gesturePoints(gesture:LabGesture,center:Offset,span:Float):List<Offset>{
    val form=TrajectoryRecognizer.drawing(gesture)
    val minX=form.minOf{it.first};val maxX=form.maxOf{it.first};val minY=form.minOf{it.second};val maxY=form.maxOf{it.second}
    val factor=span/maxOf(maxX-minX,maxY-minY).toFloat()
    return form.map{(x,y)->Offset(center.x+((x-(minX+maxX)/2)*factor).toFloat(),center.y-((y-(minY+maxY)/2)*factor).toFloat())}
}

/** Blue dot where the movement starts, arrows for the way. */
internal fun DrawScope.gestureDrawing(gesture:LabGesture,center:Offset,span:Float,color:Color,stroke:Float):List<Offset>{
    val points=gesturePoints(gesture,center,span)
    val rod=stroke*.72f
    metalRod(points,rod,color)
    for(i in when(gesture){LabGesture.CIRCLE->listOf(7,19);LabGesture.ZIGZAG->listOf(points.lastIndex);else->listOf(12,points.lastIndex)}){
        val way=points[i]-points[i-1];val length=way.getDistance()
        // The cone is centred on its place, so the point shows where the hand goes next.
        if(length>0f)metalPoint(points[i]+way/length*rod*2.4f,way,rod,color)
    }
    polishedStone(points.first(),rod*2.1f,StartBlue,color.alpha)
    return points
}

/** Practice and games: the finger draws here, and a wand that learned the movements draws the same line.
 * The page never moves under a drawing, and whatever appears during it goes below, so the area keeps its place.
 * A [demonstration] is only looked at: it has no frame and leaves the finger to the page.
 * [onWand] receives what the wand did when it must be told apart from the finger. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable fun TouchTrainingPad(target:LabGesture?,enabled:Boolean,onStart:()->Unit,onComplete:(List<Point>)->Unit,
    motionAllowed:Boolean=LocalMagicMotion.current,
    guidance:String=if(target!=null) "Comece na bolinha azul e siga as setas." else "Escolha um movimento e passe o dedo aqui.",
    demonstration:Boolean=false,
    onWand:((LabGesture,List<Point>)->Unit)?=null){
    var points by remember(target){mutableStateOf<List<Point>>(emptyList())}
    val start by rememberUpdatedState(onStart);val complete by rememberUpdatedState(onComplete)
    var phase by remember(target){mutableFloatStateOf(0f)}
    var board by remember{mutableStateOf(IntSize.Zero)}
    val byWand by rememberUpdatedState(onWand)
    var lastTrace by remember(target){mutableStateOf<List<Point>>(emptyList())}
    LaunchedEffect(target,motionAllowed){
        if(motionAllowed&&target!=null){
            var previous=0L
            while(true) withInfiniteAnimationFrameNanos { now ->
                if(previous!=0L) phase=(phase+((now-previous)/2.4e9).toFloat())%1f
                previous=now
            }
        }
    }
    val shape=RoundedCornerShape(18.dp)
    val page=LocalPageScroll.current
    val scope=rememberCoroutineScope()
    val drawable by rememberUpdatedState(enabled)
    val sight=remember{BringIntoViewRequester()}
    var origin by remember{mutableStateOf(Offset.Zero)}
    // The whole area is on the screen before the finger arrives. Already in sight, nothing moves.
    if(!demonstration)LaunchedEffect(target){withFrameNanos{};sight.bringIntoView()}
    // Android takes the finger at the edges to go back, and leaves at most 200 dp of each edge to the app.
    val edge=with(LocalDensity.current){200.dp.toPx()}
    // The words above and a strip below belong to the drawing too: many strokes begin a little outside the frame.
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(sight).then(if(demonstration)Modifier else Modifier.pointerInput(target){
        awaitEachGesture{
            val down=awaitFirstDown(requireUnconsumed=false)
            val inside=down.position.y>=origin.y&&down.position.y<=origin.y+board.height
            // Outside the frame a button keeps its own touch.
            if(!inside&&down.isConsumed)return@awaitEachGesture
            down.consume()
            // Nothing moves the page while the finger is here, not even a scroll that was still running.
            val still=page?.let{scope.launch{it.scroll(MutatePriority.PreventUserInput){awaitCancellation()}}}
            var drawing=false;var refused=false
            var uptimeToElapsed=0L
            val scale=min(board.width,board.height).toDouble().coerceAtLeast(1.0)
            fun follow(change:PointerInputChange){
                var drawn=points
                // Keep what moved, not every sensor report, so a slow drawing is never cut short.
                fun keep(at:Offset,uptime:Long){
                    val time=uptime+uptimeToElapsed;val x=(at.x-origin.x)/scale;val y=-(at.y-origin.y)/scale
                    val last=drawn.lastOrNull()
                    if (last==null || (drawn.size < TrajectoryRecognizer.MAX_POINTS-1 && time - last.t >= 5 && hypot(x-last.x,y-last.y)>=.004)) {
                        drawn = drawn + Point(x, y, time)
                    }
                }
                // When the phone is busy Android packs many positions in one event. Reading only the
                // last one threw the drawing away and refused a movement that was right.
                change.historical.forEach{keep(it.position,it.uptimeMillis)}
                keep(change.position,change.uptimeMillis)
                points=drawn
            }
            try{
                while(true){
                    val event=awaitPointerEvent()
                    val change=event.changes.firstOrNull{it.id==down.id}?:break
                    if(change.changedToUpIgnoreConsumed()){
                        val cancelled=change.isConsumed
                        event.changes.forEach{it.consume()}
                        if(drawing){
                            // The finger may rest before lifting: the last position is still current at that moment.
                            val lifted=SystemClock.elapsedRealtime()
                            val captured=points.lastOrNull()?.takeIf{lifted-it.t>=5}?.let{points+it.copy(t=lifted)}?:points
                            points=emptyList()
                            if(!cancelled&&drawable){lastTrace=captured;complete(captured)}
                        }
                        break
                    }
                    if(!drawing&&!refused&&(change.position-down.position).getDistance()>viewConfiguration.touchSlop){
                        if(drawable){
                            drawing=true
                            start()
                            // Pointer timestamps use uptime. Align them with the session's elapsed clock
                            // and keep the timing of samples delivered in the same UI frame.
                            uptimeToElapsed = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
                            lastTrace = emptyList()
                            points = emptyList()
                        }else refused=true // The area opened in the middle of a stroke would read only half of it.
                    }
                    if(drawing)follow(change)
                    event.changes.forEach{it.consume()}
                }
            }finally{points=emptyList();still?.cancel()}
        }
    }.padding(bottom=20.dp)),verticalArrangement=Arrangement.spacedBy(12.dp)){
    if(!demonstration)MagicGuidance(guidance)
    Canvas((if(demonstration)Modifier.fillMaxWidth().height(150.dp) else Modifier.fillMaxWidth().height(240.dp).onPlaced{origin=it.positionInParent()}.onSizeChanged{board=it}
        .systemGestureExclusion{Rect(0f,((it.size.height-edge)/2).coerceAtLeast(0f),it.size.width.toFloat(),((it.size.height+edge)/2).coerceAtMost(it.size.height.toFloat()))}
        .clip(shape).background(Brush.radialGradient(listOf(Color(0xFF24407A),Color(0xFF0A1730)))).border(1.5.dp,Color(0xFFB89A58),shape))
        .semantics{contentDescription=(if(demonstration)"Demonstração" else "Área de treino simulado") + (target?.let { ". Gesto " + it.ptName() } ?: "")}){
        if(target!=null){
            val guide=gestureDrawing(target,Offset(size.width/2,size.height/2),size.minDimension*.68f,GuideGold.copy(alpha=if(points.isEmpty()).95f else .6f),7.dp.toPx())
            if(motionAllowed&&points.isEmpty())runningLight(guide,phase,5.dp.toPx())
        }
        val s=size.minDimension
        fun trail(trace:List<Point>,strength:Float){
            fun at(p:Point)=Offset((p.x*s).toFloat(),(-p.y*s).toFloat())
            if(trace.size<2)return
            val line=trace.map(::at)
            val path=smoothPath(line)
            fun glow(width:Float)=Stroke(width,cap=StrokeCap.Round,join=StrokeJoin.Round)
            // The drawing glows like hot metal: a wide halo, a warm body and a white heart.
            drawPath(path,StartBlue.copy(alpha=.10f*strength),style=glow(26.dp.toPx()),blendMode=BlendMode.Plus)
            drawPath(path,StartBlue.copy(alpha=.20f*strength),style=glow(15.dp.toPx()),blendMode=BlendMode.Plus)
            drawPath(path,MagicTrail.copy(alpha=.80f*strength),style=glow(6.dp.toPx()),blendMode=BlendMode.Plus)
            drawPath(path,Color.White.copy(alpha=.90f*strength),style=glow(2.dp.toPx()),blendMode=BlendMode.Plus)
        }
        trail(lastTrace,.45f);trail(points,1f)
    }
    }
    if(!demonstration)LocalWandPlay.current?.let{play->WandPadLine(play,enabled&&board!=IntSize.Zero){gesture,heldMs->
        val scale=min(board.width,board.height).coerceAtLeast(1).toFloat()
        val line=gesturePoints(gesture,Offset(board.width/2f,board.height/2f),scale*.68f).map{(it.x/scale).toDouble() to (-it.y/scale).toDouble()}
        start()
        val drawn=WandDrawing.points(line,heldMs,SystemClock.elapsedRealtime())
        points=emptyList();lastTrace=drawn
        byWand?.invoke(gesture,drawn)?:complete(drawn)
    }}
}

/** A miss is a hint on the page, not a window to close. */
@Composable internal fun GestureHint(text:String?){
    if(text==null)return
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(14.dp),color=Color(0xFF3B2F12),contentColor=Color(0xFFFFE9B8)){
        Text(text,Modifier.padding(14.dp).fillMaxWidth().semantics{liveRegion=LiveRegionMode.Polite},
            textAlign=TextAlign.Center,style=MaterialTheme.typography.titleMedium)
    }
}

private const val IDLE_SECONDS=120
private const val WARNING_SECONDS=20

/** Counts only idle time after the first movement, restarts on every [activity] and warns before ending. */
@Composable internal fun TouchSessionClock(attempt:Any,activity:Any,begun:Boolean,onExpire:()->Unit){
    val expire by rememberUpdatedState(onExpire)
    var left by remember(attempt,activity,begun){mutableIntStateOf(if(begun)IDLE_SECONDS else (GestureSpellSession.TOUCH_SESSION_MS/1000).toInt()-10)}
    LaunchedEffect(attempt,activity,begun){
        while(left>0){delay(1000);left--}
        expire()
    }
    if(left in 1..WARNING_SECONDS)GestureHint("Ainda está aí? A magia vai descansar em "+left+" segundos. Faça um movimento para continuar.")
}

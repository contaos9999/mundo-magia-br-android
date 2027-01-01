package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlinx.coroutines.delay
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
    val path=Path().apply{moveTo(points[0].x,points[0].y);points.drop(1).forEach{lineTo(it.x,it.y)}}
    drawPath(path,color,style=Stroke(stroke,cap=StrokeCap.Round,join=StrokeJoin.Round))
    for(i in when(gesture){LabGesture.CIRCLE->listOf(7,19);LabGesture.ZIGZAG->listOf(points.lastIndex);else->listOf(12,points.lastIndex)}){
        val v=points[i]-points[i-1];val length=v.getDistance()
        if(length>0f){
            val u=v/length;val n=Offset(-u.y,u.x);val w=stroke*2.6f;val p=points[i]
            drawLine(Color.White,p,p-u*w+n*w*.7f,stroke*.7f,StrokeCap.Round)
            drawLine(Color.White,p,p-u*w-n*w*.7f,stroke*.7f,StrokeCap.Round)
        }
    }
    drawCircle(StartBlue,stroke*1.5f,points.first())
    return points
}

/** Practice and games: the finger draws here, and a wand that learned the movements draws the same line.
 * [onWand] receives what the wand did when it must be told apart from the finger. */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable fun TouchTrainingPad(target:LabGesture?,enabled:Boolean,onStart:()->Unit,onComplete:(List<Point>)->Unit,
    motionAllowed:Boolean=LocalMagicMotion.current,
    guidance:String=if(target!=null) "Comece na bolinha azul e siga as setas." else "Escolha um movimento e passe o dedo aqui.",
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
    MagicGuidance(guidance)
    val shape=RoundedCornerShape(18.dp)
    Canvas(Modifier.fillMaxWidth().height(240.dp).onSizeChanged{board=it}.clip(shape)
        .background(Brush.radialGradient(listOf(Color(0xFF24407A),Color(0xFF0A1730)))).border(1.5.dp,Color(0xFFB89A58),shape)
        .semantics{contentDescription="Área de treino simulado" + (target?.let { ". Gesto " + it.ptName() } ?: "")}
        .pointerInput(target,enabled){
            var uptimeToElapsed = 0L
            if(enabled)detectDragGestures(
                onDragStart={
                    start()
                    // Pointer timestamps use uptime. Align them with the session's elapsed clock
                    // and keep the timing of samples delivered in the same UI frame.
                    uptimeToElapsed = SystemClock.elapsedRealtime() - SystemClock.uptimeMillis()
                    lastTrace = emptyList()
                    points = emptyList()
                },
                onDragEnd={
                    // The finger may rest before lifting: the last position is still current at that moment.
                    val lifted=SystemClock.elapsedRealtime()
                    val captured=points.lastOrNull()?.takeIf{lifted-it.t>=5}?.let{points+it.copy(t=lifted)}?:points
                    points=emptyList();lastTrace=captured;complete(captured)
                },
                onDragCancel={points=emptyList()},
                onDrag={change,_->
                    change.consume()
                    val scale = min(size.width,size.height).toDouble().coerceAtLeast(1.0)
                    var drawn=points
                    // Keep what moved, not every sensor report, so a slow drawing is never cut short.
                    fun keep(at:Offset,uptime:Long){
                        val time=uptime+uptimeToElapsed;val x=at.x/scale;val y=-at.y/scale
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
                })
        }){
        if(target!=null){
            val guide=gestureDrawing(target,Offset(size.width/2,size.height/2),size.minDimension*.68f,GuideGold.copy(alpha=.75f),5.dp.toPx())
            drawCircle(StartBlue.copy(alpha=.28f),16.dp.toPx(),guide.first())
            if(motionAllowed){
                val at=phase*(guide.size-1);val i=at.toInt().coerceIn(0,guide.size-2)
                val spark=guide[i]+(guide[i+1]-guide[i])*(at-i)
                drawCircle(MagicTrail.copy(alpha=.22f),17.dp.toPx(),spark);drawCircle(MagicTrail,6.dp.toPx(),spark)
            }
        }
        val s=size.minDimension
        fun trail(trace:List<Point>,strength:Float){
            fun at(p:Point)=Offset((p.x*s).toFloat(),(-p.y*s).toFloat())
            trace.zipWithNext().forEach{(a,b)->
                drawLine(StartBlue.copy(alpha=.3f*strength),at(a),at(b),14.dp.toPx(),StrokeCap.Round)
                drawLine(MagicTrail.copy(alpha=strength),at(a),at(b),5.dp.toPx(),StrokeCap.Round)
            }
        }
        trail(lastTrace,.45f);trail(points,1f)
    }
    LocalWandPlay.current?.let{play->WandPadLine(play,enabled&&board!=IntSize.Zero){gesture,heldMs->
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

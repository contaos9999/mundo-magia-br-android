package br.com.mundomagia.app

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import br.com.mundomagia.domain.*
import kotlin.math.min

fun LabGesture.ptName()=when(this){
    LabGesture.UP->"cima";LabGesture.DOWN->"baixo";LabGesture.RIGHT->"direita";LabGesture.LEFT->"esquerda";LabGesture.CIRCLE->"círculo";LabGesture.ZIGZAG->"zigue-zague"
}

/** Touch practice only; never uses physical gesture data or sends a wand command. */
@Composable fun TouchTrainingPad(target:LabGesture?,enabled:Boolean,onStart:()->Unit,onComplete:(List<Point>)->Unit, interactive:Boolean=false, motionAllowed:Boolean=false){
    var points by remember(target){mutableStateOf<List<Point>>(emptyList())}
    val start by rememberUpdatedState(onStart);val complete by rememberUpdatedState(onComplete)
    val guide=remember(target){target?.let { TrajectoryRecognizer.fixture(it,"guide",1000).points }}
    var slow by remember(target){mutableStateOf(false)}
    var running by remember(target){mutableStateOf(true)}
    var phase by remember(target){mutableFloatStateOf(0f)}
    var lastTrace by remember(target){mutableStateOf<List<Point>>(emptyList())}
    LaunchedEffect(target,interactive,motionAllowed,running,slow){
        if(interactive&&motionAllowed&&running&&guide!=null){
            var previous=0L
            while(true) withFrameNanos { now ->
                if(previous!=0L) phase=(phase+((now-previous)/1e9/(if(slow) 4.0 else 2.0)).toFloat())%1f
                previous=now
            }
        }
    }
    if(interactive&&guide!=null){
        MagicGuidance("Início: círculo. Final: quadrado. Setas indicam a direção. "+target?.ptName())
        if(motionAllowed) Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
            OutlinedButton(onClick={running=!running}){Text(if(running) "Pausar" else "Animar")}
            OutlinedButton(onClick={slow=!slow}){Text(if(slow) "Normal" else "Lento")}
        }
        if(lastTrace.isNotEmpty()) MagicGuidance("Último traçado em destaque. Compare com a guia; a aceitação continua a cargo do reconhecimento existente.")
    }
    val colors=MaterialTheme.colorScheme
    MagicGuidance(if (guide != null) "Trace a guia com o dedo." else "Trace um movimento de cada vez.")
    Canvas(Modifier.fillMaxWidth().height(220.dp).background(colors.surfaceVariant)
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
                onDragEnd={val captured=points;points=emptyList();if(interactive)lastTrace=captured;complete(captured)},
                onDragCancel={points=emptyList()},
                onDrag={change,_->
                    change.consume()
                    val time = change.uptimeMillis + uptimeToElapsed
                    val scale = min(size.width,size.height).toDouble().coerceAtLeast(1.0)
                    if (points.size < 300 && (points.isEmpty() || time - points.last().t >= 5)) {
                        points = points + Point(change.position.x / scale, -change.position.y / scale, time)
                    }
                })
        }){
        if (guide != null) {
            val minX=guide.minOf{it.x};val maxX=guide.maxOf{it.x};val minY=guide.minOf{it.y};val maxY=guide.maxOf{it.y}
            val factor=size.minDimension*0.68f
            fun display(q:Point)=Offset(size.width/2+((q.x-(minX+maxX)/2)*factor).toFloat(),size.height/2-((q.y-(minY+maxY)/2)*factor).toFloat())
            val path=Path().apply{val first=display(guide.first());moveTo(first.x,first.y);guide.drop(1).forEach{val v=display(it);lineTo(v.x,v.y)}}
            drawPath(path,colors.onSurfaceVariant.copy(alpha=0.6f),style=Stroke(width=4.dp.toPx()))
            drawCircle(colors.primary,7.dp.toPx(),display(guide.first()))
            if(interactive){
                val end=display(guide.last()); val side=5.dp.toPx()
                drawRect(colors.tertiary,Offset(end.x-side,end.y-side),androidx.compose.ui.geometry.Size(side*2,side*2))
                for(i in listOf(5,12,19)){
                    val p=display(guide[i]);val v=p-display(guide[i-1]);val length=v.getDistance()
                    if(length>0f){val u=v/length;val n=Offset(-u.y,u.x);val w=7.dp.toPx()
                        drawLine(colors.tertiary,p,p-u*w+n*w*.6f,strokeWidth=2.dp.toPx())
                        drawLine(colors.tertiary,p,p-u*w-n*w*.6f,strokeWidth=2.dp.toPx())}
                }
                if(motionAllowed){val i=(phase*(guide.size-1)).toInt().coerceIn(0,guide.lastIndex)
                    drawCircle(colors.tertiary.copy(alpha=.25f),14.dp.toPx(),display(guide[i]))
                    drawCircle(colors.tertiary,6.dp.toPx(),display(guide[i]))}
            }
        }
        val s=size.minDimension
        if(interactive) lastTrace.zipWithNext().forEach{(a,b)->drawLine(colors.tertiary,Offset((a.x*s).toFloat(),(-a.y*s).toFloat()),Offset((b.x*s).toFloat(),(-b.y*s).toFloat()),strokeWidth=3.dp.toPx())}
        points.zipWithNext().forEach{(a,b)->drawLine(colors.primary,Offset((a.x*s).toFloat(),(-a.y*s).toFloat()),Offset((b.x*s).toFloat(),(-b.y*s).toFloat()),strokeWidth=5.dp.toPx())}
    }
}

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
@Composable fun TouchTrainingPad(target:LabGesture?,enabled:Boolean,onStart:()->Unit,onComplete:(List<Point>)->Unit){
    var points by remember(target){mutableStateOf<List<Point>>(emptyList())}
    val start by rememberUpdatedState(onStart);val complete by rememberUpdatedState(onComplete)
    val guide=remember(target){target?.let { TrajectoryRecognizer.fixture(it,"guide",1000).points }}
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
                    points = emptyList()
                },
                onDragEnd={val captured=points;points=emptyList();complete(captured)},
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
        }
        val s=size.minDimension
        points.zipWithNext().forEach{(a,b)->drawLine(colors.primary,Offset((a.x*s).toFloat(),(-a.y*s).toFloat()),Offset((b.x*s).toFloat(),(-b.y*s).toFloat()),strokeWidth=5.dp.toPx())}
    }
}

package br.com.mundomagia.domain

import kotlin.math.*

data class Vector3(val x:Double,val y:Double,val z:Double) {
    fun finite()=x.isFinite()&&y.isFinite()&&z.isFinite()
    fun norm()=sqrt(x*x+y*y+z*z)
    operator fun minus(other:Vector3)=Vector3(x-other.x,y-other.y,z-other.z)
}
data class MotionSample(val t:Long,val gyro:Vector3,val accel:Vector3)
data class MotionCalibration(val profile:String,val source:Source,val gravity:Vector3,val bias:Vector3,val intervalMs:Double,val schemaVersion:Int=1){
    fun valid()=schemaVersion==1 && profile.isNotBlank() && gravity.finite() && bias.finite() &&
        gravity.norm() in .8..1.2 && bias.norm()<=.15 && intervalMs in 5.0..100.0
}
object MotionCalibrator {
    fun calibrate(profile:String,source:Source,samples:List<MotionSample>):MotionCalibration? {
        if(profile.isBlank() || samples.size !in 20..500 || samples.any{it.t<0||!it.gyro.finite()||!it.accel.finite()})return null
        val dt=samples.zipWithNext().map{(a,b)->b.t-a.t}
        if(dt.any{it !in 5..100} || samples.last().t-samples.first().t<200)return null
        val mean=dt.average()
        if(dt.any{abs(it-mean)>mean*0.35})return null
        fun avg(values:List<Vector3>)=Vector3(values.map{it.x}.average(),values.map{it.y}.average(),values.map{it.z}.average())
        val gravity=avg(samples.map{it.accel});val bias=avg(samples.map{it.gyro})
        if(gravity.norm() !in 0.8..1.2 || bias.norm()>0.15 ||
            samples.any{(it.accel-gravity).norm()>0.12 || (it.gyro-bias).norm()>0.06})return null
        return MotionCalibration(profile,source,gravity,bias,mean)
    }
}
enum class LabGesture(val id:String) { UP("lab.line.up"), DOWN("lab.line.down"), RIGHT("lab.line.right"), LEFT("lab.line.left"), CIRCLE("lab.circle"), ZIGZAG("lab.zigzag") }
data class GestureTrace(val profile:String,val source:Source,val points:List<Point>,val allContacts:Boolean)
object TrajectoryRecognizer {
    private val templates=mapOf(
        LabGesture.UP to listOf(0.0 to 0.0,0.0 to 1.0),
        LabGesture.DOWN to listOf(0.0 to 0.0,0.0 to -1.0),
        LabGesture.RIGHT to listOf(0.0 to 0.0,1.0 to 0.0),
        LabGesture.LEFT to listOf(0.0 to 0.0,-1.0 to 0.0),
        LabGesture.CIRCLE to (0..24).map{ i->val a=2*PI*i/24;cos(a) to sin(a)},
        LabGesture.ZIGZAG to listOf(0.0 to 0.0,0.5 to 0.6,1.0 to 0.0,1.5 to 0.6,2.0 to 0.0)
    )
    /** The one drawing of each movement. Every screen must render this, never its own version. */
    fun drawing(gesture:LabGesture):List<Pair<Double,Double>> = checkNotNull(normalize(templates.getValue(gesture)))
    private fun normalize(path:List<Pair<Double,Double>>):List<Pair<Double,Double>>? {
        if(path.size<2)return null
        val first=path.first()
        val scale=max(path.maxOf{it.first}-path.minOf{it.first},path.maxOf{it.second}-path.minOf{it.second})
        if(!scale.isFinite() || scale<0.2)return null
        val p=path.map{(it.first-first.first)/scale to (it.second-first.second)/scale}
        val distances=mutableListOf(0.0)
        p.zipWithNext().forEach{(a,b)->distances.add(distances.last()+hypot(b.first-a.first,b.second-a.second))}
        val total=distances.last()
        if(!total.isFinite()||total<0.3||total>10)return null
        return (0..24).map{ i->
            val target=total*i/24;val j=(1 until distances.size).firstOrNull{distances[it]>=target}?:distances.lastIndex
            val span=distances[j]-distances[j-1];val f=if(span==0.0)0.0 else (target-distances[j-1])/span
            val a=p[j-1];val b=p[j];(a.first+(b.first-a.first)*f) to (a.second+(b.second-a.second)*f)
        }
    }
    fun recognize(trace:GestureTrace,calibration:MotionCalibration?,now:Long,minConfidence:Double):Candidate {
        fun unknown(reason:String)=Candidate(null,0.0,reason)
        // Real sensor timestamps/orientation must be validated before enabling physical classification.
        if(trace.source!=Source.SIMULATED || calibration==null || !calibration.valid() || calibration.source!=trace.source || calibration.profile!=trace.profile)return unknown("Calibração ou origem não validada")
        val p=trace.points
        // A child may draw slowly or stop for a moment. Only order, freshness and a bounded length matter.
        if(!trace.allContacts || p.size !in 5..MAX_POINTS || p.any{it.t<0||!it.x.isFinite()||!it.y.isFinite()} ||
            p.zipWithNext().any{(a,b)->b.t-a.t !in 1..MAX_PAUSE_MS})return unknown("Toque ou amostras inválidos")
        if(now<p.last().t || now-p.last().t>500 || p.last().t-p.first().t !in 80..MAX_TRACE_MS)return unknown("Janela temporal inválida")
        val shape=TouchShape.of(p)?:return unknown("Amplitude ou trajetória inválida")
        val scores=LabGesture.entries.map{it to shape.confidence(it)}.sortedByDescending{it.second}
        val (best,confidence)=scores.first()
        return if(minConfidence.isFinite()&&confidence>=minConfidence.coerceIn(0.85,1.0)&&confidence-scores[1].second>=0.05)
            Candidate(best.id,confidence,"Trajetória sintética") else unknown("Gesto desconhecido")
    }
    const val MAX_POINTS=1200
    const val MAX_TRACE_MS=20_000L
    private const val MAX_PAUSE_MS=5_000L
    fun fixture(gesture:LabGesture,profile:String,now:Long,contacts:Boolean=true):GestureTrace {
        val points=normalize(templates.getValue(gesture))!!.mapIndexed{i,(x,y)->Point(x,y,now-600+i*25L)}
        return GestureTrace(profile,Source.SIMULATED,points,contacts)
    }
    fun stillFixture(now:Long)=(0..29).map{MotionSample(now-580+it*20L,Vector3(0.01,-0.01,0.0),Vector3(0.0,0.0,1.0))}
}

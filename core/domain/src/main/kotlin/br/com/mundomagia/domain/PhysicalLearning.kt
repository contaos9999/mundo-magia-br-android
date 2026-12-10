package br.com.mundomagia.domain
import kotlin.math.*

data class ImuFeature(val values:List<Double>){
    init{require(values.size==96&&values.all{it.isFinite()&&it in -1.0..1.0})}
}
/** Times record Android receipt of the first and last validated GATT packets. */
class TimedImuFeature internal constructor(val feature: ImuFeature, val firstPacketAt: Long, val lastPacketAt: Long,
    val calibration:PhysicalImuCalibration?=null)

data class PhysicalImuCalibration(
    val gyroBias: List<Double>,
    val gravity: List<Double>,
    val intervalMs: Double,
) {
    init {
        require(gyroBias.size == 3 && gravity.size == 3)
        require((gyroBias + gravity).all { it.isFinite() && it in -32767.0..32766.0 })
        require(gravity.norm() >= 128 && intervalMs in 1.0..100.0)
    }

    fun matchesStart(rest: List<ImuSample>, observedIntervalMs: Double?): Boolean {
        if (rest.size < 4 || observedIntervalMs == null) return false
        val bias = averagedAxes(rest, gyro = true)
        val reference = averagedAxes(rest, gyro = false)
        return stableRest(rest, bias, reference) && accepts(bias, reference, observedIntervalMs)
    }

    fun accepts(other: PhysicalImuCalibration): Boolean = accepts(other.gyroBias, other.gravity, other.intervalMs)

    private fun accepts(initialGyro: List<Double>, initialGravity: List<Double>, observedIntervalMs: Double): Boolean {
        if (observedIntervalMs / intervalMs !in .65..1.35) return false
        val magnitude = initialGravity.norm() / gravity.norm()
        if (magnitude !in .7..1.3 || gyroBias.zip(initialGyro).any { (baseline, value) -> abs(baseline - value) > 80 }) {
            return false
        }
        val similarity = initialGravity.zip(gravity).sumOf { (a, b) -> a * b } / (initialGravity.norm() * gravity.norm())
        return similarity >= .965
    }
}

private fun List<Double>.norm() = sqrt(sumOf { it * it })

private fun ImuSample.axes(gyro: Boolean) = if (gyro) listOf(gx, gy, gz) else listOf(ax, ay, az)

private fun averagedAxes(samples: List<ImuSample>, gyro: Boolean) =
    (0..2).map { axis -> samples.map { it.axes(gyro)[axis] }.average() }

private fun stableRest(data: List<ImuSample>, bias: List<Double>, reference: List<Double>): Boolean {
    val magnitude = reference.norm()
    return magnitude >= 128 && data.all { sample ->
        sample.axes(true).zip(bias).all { (raw, center) -> abs(raw - center) <= 32 } &&
            sample.axes(false).zip(reference).map { (raw, center) -> raw - center }.norm() <= magnitude * .08
    }
}

class IndexedImuCapture{
    private val samples=mutableListOf<ImuSample>()
    private var next:Int?=null
    private var invalid=false
    private var finished=false
    private var firstArrival: Long? = null
    private var lastArrival: Long? = null
    private var firstPacketSize = 0
    private var timedPackets = 0
    private val receiptGaps = mutableListOf<Pair<Long, Int>>()
    fun invalidate(){invalid=true;samples.clear()}
    private fun unsaturated(s:ImuSample)=listOf(s.gx,s.gy,s.gz,s.ax,s.ay,s.az).all{it in -32767..32766}
    fun append(packet:CasterReport.Imu,allContacts:Boolean,receivedAtMs:Long?=null){
        if(invalid||finished)return
        // The wire format is signed 16-bit. At either rail the actual motion is
        // indeterminate; normalizing a clipped value would make it look valid.
        if(!allContacts||packet.firstIndex !in 0..65535||packet.samples.isEmpty()||samples.size+packet.samples.size>512||
            (next!=null&&next!=packet.firstIndex)||packet.samples.any{!unsaturated(it)}){invalidate();return}
        // A capture is either wholly timed or wholly untimed (diagnostic fixtures).
        if (samples.isNotEmpty() && (receivedAtMs != null) != (firstArrival != null)) {
            invalidate()
            return
        }
        if (receivedAtMs != null) {
            val previous = lastArrival
            if (receivedAtMs < 0 || (previous != null && receivedAtMs < previous)) {
                invalidate()
                return
            }
            if (previous != null) {
                if (receivedAtMs - checkNotNull(firstArrival) > 10_000) {
                    invalidate()
                    return
                }
                receiptGaps += (receivedAtMs - previous) to packet.samples.size
            }
            if (firstArrival == null) {
                firstArrival = receivedAtMs
                firstPacketSize = packet.samples.size
            }
            lastArrival = receivedAtMs
            timedPackets++
        }
        samples.addAll(packet.samples);next=(packet.firstIndex+packet.samples.size) and 65535
    }
    fun count()=samples.size

    private fun estimatedInterval(): Double? {
        val start = firstArrival ?: return null
        val end = lastArrival ?: return null
        if (timedPackets < 3 || end - start < 120 || samples.size <= firstPacketSize) return null
        val interval = (end - start).toDouble() / (samples.size - firstPacketSize)
        // Receipt timing is not a hardware sampling clock. Permit batching and
        // conservative jitter, but reject a long stall hidden by the mean.
        return interval.takeIf { it in 1.0..100.0 && receiptGaps.all { (gap, size) -> gap <= 100 + 3 * interval * size } }
    }

    private fun consume(minimum: Int): List<ImuSample>? {
        if (finished) return null
        finished = true
        val data = samples.takeIf { !invalid && it.size in minimum..512 }?.toList()
        samples.clear()
        return data
    }

    fun finishStationary(): PhysicalImuCalibration? {
        val interval = estimatedInterval()
        val data = consume(32) ?: return null
        if (interval == null) return null
        val bias = averagedAxes(data, gyro = true)
        val reference = averagedAxes(data, gyro = false)
        return if (stableRest(data, bias, reference)) PhysicalImuCalibration(bias, reference, interval) else null
    }

    fun finishTimed(calibration: PhysicalImuCalibration): TimedImuFeature? {
        val start = firstArrival
        val end = lastArrival
        val feature = finish(calibration) ?: return null
        if (start == null || end == null || end <= start) return null
        return TimedImuFeature(feature, start, end, calibration)
    }

    fun finish(calibration: PhysicalImuCalibration? = null): ImuFeature? {
        val interval = estimatedInterval()
        val samples = consume(24) ?: return null
        if (calibration != null && !calibration.matchesStart(samples.take(4), interval)) return null
        val data = samples.map { (it.axes(true) + it.axes(false)).map(Int::toDouble) }
        val initial=(0..5).map{i->data.take(4).map{it[i]}.average()}
        val centered=data.map{v->v.mapIndexed{i,x->x-initial[i]}}
        val scale=centered.flatten().maxOf{abs(it)}
        // Raw sensor units are deliberately not interpreted as degrees/seconds or acceleration.
        if(scale<32||!scale.isFinite())return null
        val result=(0..15).flatMap{i->
            val index=i*(centered.size-1)/15.0;val lo=index.toInt();val hi=(lo+1).coerceAtMost(centered.lastIndex);val f=index-lo
            (0..5).map{c->((centered[lo][c]*(1-f)+centered[hi][c]*f)/scale).coerceIn(-1.0,1.0)}
        }
        return ImuFeature(result)
    }
}
data class PhysicalExample(val label:LabGesture?,val feature:ImuFeature)
data class PhysicalTemplateModel(val version:Int,val templates:Map<LabGesture,ImuFeature>,val calibration:PhysicalImuCalibration?=null){
    init{require(version>0&&templates.keys==LabGesture.entries.toSet())}
    fun compatibleWith(reference:PhysicalImuCalibration?):Boolean =
        calibration != null && reference != null && calibration.accepts(reference)
}
object PhysicalTemplateLearning{
    private fun distance(a:ImuFeature,b:ImuFeature)=a.values.zip(b.values).map{(x,y)->abs(x-y)}.average()
    fun classify(m:PhysicalTemplateModel,f:ImuFeature):LabGesture?{
        val r=m.templates.map{(g,v)->g to distance(v,f)}.sortedBy{it.second}
        return r.first().first.takeIf{r[0].second<=.12&&r[1].second-r[0].second>=.04}
    }
    fun propose(previous:PhysicalTemplateModel?,training:List<PhysicalExample>,validation:List<PhysicalExample>,calibration:PhysicalImuCalibration?=null):PhysicalTemplateModel?{
        fun adequate(s:List<PhysicalExample>)=s.size in 18..120&&s.count{it.label==null}>=6&&LabGesture.entries.all{g->s.count{it.label==g}>=2}
        if(!adequate(training)||!adequate(validation)||previous?.version==Int.MAX_VALUE)return null
        // Reject exact feature reuse across sets, including duplicates within a set.
        val a=training.map{it.feature};val b=validation.map{it.feature}
        if(a.toSet().size!=a.size||b.toSet().size!=b.size||a.toSet().intersect(b.toSet()).isNotEmpty())return null
        val templates=LabGesture.entries.associateWith{g->
            val rows=training.filter{it.label==g}
            ImuFeature((0..95).map{i->rows.map{it.feature.values[i]}.average()})
        }
        val model=PhysicalTemplateModel((previous?.version?:0)+1,templates,calibration)
        if(validation.any{classify(model,it.feature)!=it.label})return null
        // Acceptance is diagnostic only; no certified physical baseline or production route.
        if(previous!=null&&validation.count{classify(model,it.feature)==it.label}<validation.count{classify(previous,it.feature)==it.label})return null
        return model
    }
}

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

enum class ImuRejection(val message: String) {
    CONTACT("contatos insuficientes"),
    MALFORMED("notificação inválida"),
    CAPACITY("limite de amostras"),
    SATURATION("sensor saturado"),
    GAP("lacuna de sequência"),
    DUPLICATE("pacote repetido"),
    OUT_OF_ORDER("pacote atrasado ou fora de ordem"),
    TIMING("tempos inconsistentes"),
    TIMEOUT("tempo de captura excedido"),
    CANCELLED("captura cancelada"),
}

data class ImuCaptureMetrics(
    val packets: Int,
    val samples: Int,
    val missingSamples: Int,
    val duplicates: Int,
    val observedHz: Int?,
    val largestGapMs: Long?,
    val arrivalJitterMs: Long?,
    val rejection: ImuRejection?,
)

class IndexedImuCapture{
    companion object {
        const val MAX_SAMPLES = 2400
        const val MAX_DURATION_MS = 10_000L
    }
    private val samples=mutableListOf<ImuSample>()
    private var next:Int?=null
    private var previousFirst: Int? = null
    private var rejection: ImuRejection? = null
    private var finished=false
    private var firstArrival: Long? = null
    private var lastArrival: Long? = null
    private var firstPacketSize = 0
    private var timedPackets = 0
    private val receiptGaps = mutableListOf<Pair<Long, Int>>()
    private var packets = 0
    private var acceptedSamples = 0
    private var missingSamples = 0
    private var duplicates = 0

    fun invalidate(reason: ImuRejection = ImuRejection.CANCELLED) {
        if (rejection == null) rejection = reason
        samples.clear()
    }

    fun metrics(): ImuCaptureMetrics {
        val interval = estimatedInterval()
        val jitter = interval?.let { sampleInterval ->
            receiptGaps.map { (gap, count) -> abs(gap - sampleInterval * count) }.average().roundToLong()
        }
        return ImuCaptureMetrics(packets, acceptedSamples, missingSamples, duplicates,
            interval?.let { (1000 / it).roundToInt() }, receiptGaps.maxOfOrNull { it.first }, jitter, rejection)
    }

    private fun unsaturated(s: ImuSample): Boolean =
        s.gx in -32767..32766 && s.gy in -32767..32766 && s.gz in -32767..32766 &&
            s.ax in -32767..32766 && s.ay in -32767..32766 && s.az in -32767..32766

    fun append(packet:CasterReport.Imu,allContacts:Boolean,receivedAtMs:Long?=null){
        if(rejection!=null||finished)return
        packets++
        // The wire format is signed 16-bit. At either rail the actual motion is
        // indeterminate; normalizing a clipped value would make it look valid.
        if (!allContacts) return invalidate(ImuRejection.CONTACT)
        if (packet.firstIndex !in 0..65535 || packet.samples.isEmpty()) return invalidate(ImuRejection.MALFORMED)
        if (packet.samples.size > MAX_SAMPLES - samples.size) return invalidate(ImuRejection.CAPACITY)
        val expected = next
        if (expected != null && expected != packet.firstIndex) {
            if (packet.firstIndex == previousFirst) {
                duplicates++
                return invalidate(ImuRejection.DUPLICATE)
            }
            // Model the header as a first-sample index. Do not fall back to a
            // packet counter when data is missing or arrives out of order.
            val delta = (packet.firstIndex - expected) and 65535
            if (delta >= 32768) return invalidate(ImuRejection.OUT_OF_ORDER)
            missingSamples += delta
            return invalidate(ImuRejection.GAP)
        }
        if (packet.samples.any { !unsaturated(it) }) return invalidate(ImuRejection.SATURATION)
        // A capture is either wholly timed or wholly untimed (diagnostic fixtures).
        if (samples.isNotEmpty() && (receivedAtMs != null) != (firstArrival != null)) {
            invalidate(ImuRejection.TIMING)
            return
        }
        if (receivedAtMs != null) {
            val previous = lastArrival
            if (receivedAtMs < 0 || (previous != null && receivedAtMs < previous)) {
                invalidate(ImuRejection.TIMING)
                return
            }
            if (previous != null) {
                if (receivedAtMs - checkNotNull(firstArrival) > MAX_DURATION_MS) {
                    invalidate(ImuRejection.TIMEOUT)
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
        samples.addAll(packet.samples)
        acceptedSamples += packet.samples.size
        previousFirst = packet.firstIndex
        next = (packet.firstIndex + packet.samples.size) and 65535
    }
    fun count()=samples.size

    private fun estimatedInterval(): Double? {
        val start = firstArrival ?: return null
        val end = lastArrival ?: return null
        if (timedPackets < 3 || end - start < 120 || acceptedSamples <= firstPacketSize) return null
        val interval = (end - start).toDouble() / (acceptedSamples - firstPacketSize)
        // Receipt timing is not a hardware sampling clock. Permit batching and
        // conservative jitter, but reject a long stall hidden by the mean.
        return interval.takeIf { it in 1.0..100.0 && receiptGaps.all { (gap, size) -> gap <= 100 + 3 * interval * size } }
    }

    private fun consume(minimum: Int): List<ImuSample>? {
        if (finished) return null
        finished = true
        val data = samples.takeIf { rejection == null && it.size >= minimum }?.toList()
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
    internal fun average(training:List<PhysicalExample>)=LabGesture.entries.associateWith{g->
        val rows=training.filter{it.label==g}
        ImuFeature((0..95).map{i->rows.map{it.feature.values[i]}.average()})
    }
    fun propose(previous:PhysicalTemplateModel?,training:List<PhysicalExample>,validation:List<PhysicalExample>,calibration:PhysicalImuCalibration?=null):PhysicalTemplateModel?{
        fun adequate(s:List<PhysicalExample>)=s.size in 18..120&&s.count{it.label==null}>=6&&LabGesture.entries.all{g->s.count{it.label==g}>=2}
        if(!adequate(training)||!adequate(validation)||previous?.version==Int.MAX_VALUE)return null
        // Reject exact feature reuse across sets, including duplicates within a set.
        val a=training.map{it.feature};val b=validation.map{it.feature}
        if(a.toSet().size!=a.size||b.toSet().size!=b.size||a.toSet().intersect(b.toSet()).isNotEmpty())return null
        val model=PhysicalTemplateModel((previous?.version?:0)+1,average(training),calibration)
        if(validation.any{classify(model,it.feature)!=it.label})return null
        // Acceptance is diagnostic only; no certified physical baseline or production route.
        if(previous!=null&&validation.count{classify(model,it.feature)==it.label}<validation.count{classify(previous,it.feature)==it.label})return null
        return model
    }
}

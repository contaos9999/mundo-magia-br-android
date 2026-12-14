package br.com.mundomagia.domain

import org.junit.Test
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*
import java.security.MessageDigest

/** Generated raw-unit signals, not measurements from a wand or a person. */
class Phase04ImuTest {
    private val rest=ImuSample(3,-7,4,0,0,1000)
    private fun capture(rows:List<ImuSample>,interval:Long=10):IndexedImuCapture = IndexedImuCapture().also { c ->
        rows.chunked(12).forEachIndexed { i,p -> c.append(CasterReport.Imu(i*12,p),true,1000+i*12*interval) }
    }
    private fun calibration()=assertNotNull(capture(List(48){rest}).finishStationary())
    private fun signal(g:LabGesture?,n:Int,amplitude:Int,shape:Double,seed:Int):List<ImuSample>{
        val random=Random(seed)
        return List(n){i->
            if(i<4)rest else {
                val t=((i-4).toDouble()/(n-5)).pow(shape)
                val (x,y,z)=when(g){
                    LabGesture.UP -> Triple(t,0.0,0.0)
                    LabGesture.DOWN -> Triple(-t,0.0,0.0)
                    LabGesture.RIGHT -> Triple(0.0,t,0.0)
                    LabGesture.LEFT -> Triple(0.0,-t,0.0)
                    LabGesture.CIRCLE -> Triple(sin(2*PI*t),(cos(2*PI*t)-1)/2,0.0)
                    LabGesture.ZIGZAG -> Triple(0.0,0.0,sin(6*PI*t))
                    null -> Triple(random.nextDouble(-1.0,1.0),random.nextDouble(-1.0,1.0),random.nextDouble(-1.0,1.0))
                }
                fun raw(v:Double)=(v*amplitude).roundToInt()+random.nextInt(-5,6)
                rest.copy(gx=rest.gx+raw(x),gy=rest.gy+raw(y),gz=rest.gz+raw(z))
            }
        }
    }
    @Test fun rejectsMixedTimingMaskedRestAndLongReceiptStall(){
        val c=calibration()
        val rows=signal(LabGesture.UP,48,900,1.0,10)
        for(times in listOf(listOf<Long?>(1000,null,1240,1360),listOf<Long?>(null,1120,1240,1360))){
            val mixed=IndexedImuCapture()
            rows.chunked(12).forEachIndexed{i,p->mixed.append(CasterReport.Imu(i*12,p),true,times[i])}
            assertNull(mixed.finishTimed(c))
        }
        // Mean remains 10 ms, yet one 1080 ms receipt stall is hidden by it.
        val stalled=IndexedImuCapture()
        signal(LabGesture.UP,120,900,1.0,11).chunked(12).forEachIndexed{i,p->
            stalled.append(CasterReport.Imu(i*12,p),true,if(i==9)2080L else 1000L)
        }
        assertNull(stalled.finishTimed(c))
        val oscillating=rows.mapIndexed{i,s->if(i<4)s.copy(gx=rest.gx+if(i%2==0)200 else -200)else s}
        assertNull(capture(oscillating).finishTimed(c))
        val changed=c.copy(gravity=listOf(1000.0,0.0,0.0))
        assertFalse(c.accepts(changed))
        val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{assertNotNull(capture(signal(it,48,900,1.0,10)).finish(c))},c)
        assertTrue(model.compatibleWith(c))
        assertFalse(model.compatibleWith(changed))
        assertFalse(model.copy(calibration=null).compatibleWith(c))
    }

    @Test fun structuredNegativeCapturesAndAmbiguousModelNeverClassify(){
        val c=calibration()
        val rows=signal(LabGesture.UP,48,900,1.0,10)
        val templates=LabGesture.entries.associateWith{g->
            assertNotNull(capture(signal(g,48,900,1.0,100+g.ordinal)).finish(c))
        }
        val model=PhysicalTemplateModel(1,templates,c)
        val correct=assertNotNull(capture(rows).finish(c))
        assertEquals(LabGesture.UP,PhysicalTemplateLearning.classify(model,correct))
        val ambiguous=model.copy(templates=templates+(LabGesture.RIGHT to templates.getValue(LabGesture.UP)))
        assertNull(PhysicalTemplateLearning.classify(ambiguous,correct))
        val rejected=listOf(
            capture(List(48){rest}),
            capture(rows.take(12)),
            capture(rows.map{it.copy(ax=1000,az=0)}),
            capture(rows.mapIndexed{i,s->if(i==17)s.copy(gx=32767)else s}),
            IndexedImuCapture().apply{rows.chunked(12).forEachIndexed{i,p->append(CasterReport.Imu(i*12,p),i!=2,1000+i*120L)}},
            IndexedImuCapture().apply{rows.chunked(12).forEachIndexed{i,p->append(CasterReport.Imu(if(i==2)12 else i*12,p),true,1000+i*120L)}},
            IndexedImuCapture().apply{rows.chunked(12).forEachIndexed{i,p->append(CasterReport.Imu(if(i==2)36 else i*12,p),true,1000+i*120L)}},
            IndexedImuCapture().apply{rows.chunked(12).forEachIndexed{i,p->append(CasterReport.Imu(i*12,p),true,if(i==2)1050L else 1000+i*120L)}},
            IndexedImuCapture().apply{rows.chunked(12).forEachIndexed{i,p->append(CasterReport.Imu(i*12,p),true,1000+i*5000L)}},
            capture(List(IndexedImuCapture.MAX_SAMPLES+12){rows[it%rows.size]},interval=1)
        )
        assertTrue(rejected.all{it.finish(c)==null})
        for(frame in listOf(byteArrayOf(0x2c,0,0,1),byteArrayOf(0x2c,0,0,0),byteArrayOf(0x2c,0,0,1,2,3))){
            assertNull(CasterProtocol.decode(CasterKind.WAND,frame))
        }
        println("IMU_STRUCTURED_NEGATIVES captures="+rejected.size+" ambiguous=1 malformed=3 accepted=0")
    }

    @Test fun reservedRawImuCorpusReportsSixClassesAndUnknowns(){
        val c=calibration()
        val train=LabGesture.entries.flatMap { g -> (0..2).map { i ->
            PhysicalExample(g,assertNotNull(capture(signal(g,48+i*12,900+i*250,.92+i*.06,100+g.ordinal*10+i)).finish(c)))
        }} + (0..5).map { i -> PhysicalExample(null,assertNotNull(capture(signal(null,48,700,1.0,900+i)).finish(c))) }
        val reserved=LabGesture.entries.flatMap { g -> (0..9).map { i ->
            PhysicalExample(g,assertNotNull(capture(signal(g,36+i%3*12,650+i*145,.88+i*.025,2000+g.ordinal*20+i)).finish(c)))
        }} + (0..29).map { i -> PhysicalExample(null,assertNotNull(capture(signal(null,36+i%3*12,500+i*37,1.0,4000+i)).finish(c))) }
        val model=assertNotNull(PhysicalTemplateLearning.propose(null,train,reserved,c))
        val trials=LabGesture.entries.flatMap { g -> (0..19).map { i ->
            g to signal(g,36+i%4*12,600+i*89,.86+i*.015,6000+g.ordinal*30+i)
        }} + (0..299).map { i -> null to signal(null,36+i%4*12,500+i*5,1.0,8000+i) }
        val digest=MessageDigest.getInstance("SHA-256")
        val elapsed=mutableListOf<Long>()
        val confusion=mutableMapOf<Pair<LabGesture?,LabGesture?>,Int>()
        for((expected,rows) in trials){
            digest.update((expected.toString()+":"+rows.joinToString(";")+"\n").toByteArray(Charsets.UTF_8))
            val stream=capture(rows)
            val start=System.nanoTime()
            val actual=stream.finish(c)?.let{PhysicalTemplateLearning.classify(model,it)}
            elapsed+=System.nanoTime()-start
            val key=expected to actual
            confusion[key]=(confusion[key]?:0)+1
        }
        val recall=LabGesture.entries.map{(confusion[it to it]?:0)/20.0}.average()
        val fp=LabGesture.entries.sumOf{confusion[null to it]?:0}/300.0
        val sorted=elapsed.sorted()
        println("IMU_SYNTHETIC seed_ranges=6000..8299 n=${trials.size} sha256="+digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)})
        for((pair,count) in confusion)println("IMU_CONFUSION ${pair.first?:"UNKNOWN"},${pair.second?:"UNKNOWN"},$count")
        println("IMU_METRICS macro_recall=$recall false_positive=$fp p50_ns=${sorted[(sorted.size*.50).toInt()-1]} p95_ns=${sorted[ceil(sorted.size*.95).toInt()-1]}")
        assertTrue(recall>=.95,"Virtual corpus recall=$recall")
        assertTrue(fp<=.01,"Virtual corpus false positives=$fp")
    }
}

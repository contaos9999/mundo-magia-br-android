package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class PhysicalLearningTest{
 @Test fun rejectsGapTouchLossAndWraps(){
    val s=List(24){i->ImuSample(i*100,0,0,0,0,1000)}
    val good=IndexedImuCapture();good.append(CasterReport.Imu(65530,s.take(6)),true);good.append(CasterReport.Imu(0,s.drop(6)),true);assertNotNull(good.finish())
    val bad=IndexedImuCapture();bad.append(CasterReport.Imu(1,s.take(6)),true);bad.append(CasterReport.Imu(8,s.drop(6)),true);assertNull(bad.finish())
    val touch=IndexedImuCapture();touch.append(CasterReport.Imu(0,s),false);assertNull(touch.finish())
 }
 private fun examples(offset:Double):List<PhysicalExample>{
    val positive=LabGesture.entries.flatMap{g->(0..1).map{i->PhysicalExample(g,ImuFeature(List(96){j->if(j%6==g.ordinal).8+offset+i*.001 else 0.0}))}}
    return positive+(0..5).map{i->PhysicalExample(null,ImuFeature(List(96){-.8+offset+i*.001}))}
 }
 @Test fun separateValidationAndUnknownRejection(){
    val train=examples(.0);val validation=examples(.01)
    val m=PhysicalTemplateLearning.propose(null,train,validation)
    assertNotNull(m);assertEquals(1,m.version);assertTrue(validation.all{PhysicalTemplateLearning.classify(m,it.feature)==it.label})
    assertNull(PhysicalTemplateLearning.propose(null,train,train))
    assertNull(PhysicalTemplateLearning.propose(null,train,validation.dropLast(1)))
 }

 @Test fun clippedOrOutOfRangeRawSamplesCannotBecomeNormalizedGestures(){
    val good=List(24){i->ImuSample(i*100,0,0,0,0,1000)}
    for(rail in listOf(-32768,32767,-40000,40000)){
        val samples=good.toMutableList()
        samples[11]=samples[11].copy(gx=rail)
        val c=IndexedImuCapture()
        c.append(CasterReport.Imu(0,samples),true)
        assertNull(c.finish())
    }
    val still=IndexedImuCapture()
    still.append(CasterReport.Imu(0,List(24){ImuSample(0,0,0,0,0,1000)}),true)
    assertNull(still.finish())
 }
 @Test fun physicalCaptureIsConsumedExactlyOnceIncludingRejectedAttempts(){
    val good=List(24){i->ImuSample(i*100,0,0,0,0,1000)}
    val c=IndexedImuCapture()
    c.append(CasterReport.Imu(0,good),true)
    assertNotNull(c.finish())
    assertEquals(0,c.count())
    c.append(CasterReport.Imu(24,good),true)
    assertNull(c.finish())
    val incomplete=IndexedImuCapture()
    incomplete.append(CasterReport.Imu(0,good.take(12)),true)
    assertNull(incomplete.finish())
    incomplete.append(CasterReport.Imu(12,good.drop(12)),true)
    assertNull(incomplete.finish())
 }

 @Test fun stationaryCalibrationMeasuresTimingAndRejectsMotionOrChangedRestingPose() {
    val still = ImuSample(3, -7, 4, 0, 0, 1000)
    fun stream(rows: List<ImuSample>, strideMs: Long): IndexedImuCapture =
        IndexedImuCapture().also { capture ->
            rows.chunked(12).forEachIndexed { position, packet ->
                capture.append(CasterReport.Imu(position * 12, packet), true, 1000 + position * strideMs)
            }
        }

    val stationary = stream(List(36) { still }, 120)
    val calibration = assertNotNull(stationary.finishStationary())
    assertEquals(listOf(3.0, -7.0, 4.0), calibration.gyroBias)
    assertEquals(listOf(0.0, 0.0, 1000.0), calibration.gravity)
    assertEquals(10.0, calibration.intervalMs)
    assertNull(stationary.finishStationary())

    val knownGesture = List(36) { index ->
        still.copy(gx = still.gx + (index - 4).coerceAtLeast(0) * 100)
    }
    val received = stream(knownGesture, 120)
    val timed = assertNotNull(received.finishTimed(calibration))
    assertEquals(1_000L, timed.firstPacketAt)
    assertEquals(1_240L, timed.lastPacketAt)
    assertNull(received.finishTimed(calibration))
    assertNull(stream(knownGesture, 300).finish(calibration))
    assertNull(stream(knownGesture.map { it.copy(ax = 1000, az = 0) }, 120).finish(calibration))
    assertNull(stream(knownGesture, 120).finishStationary())
    assertNull(stream(List(36) { still }, 10).finishStationary())
 }

}

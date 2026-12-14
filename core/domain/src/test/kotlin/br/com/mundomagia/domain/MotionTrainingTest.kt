package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class MotionTrainingTest {
 @Test fun stationaryCalibrationAndRejectsMovingOrIrregularSamples(){
   val s=TrajectoryRecognizer.stillFixture(2000);val c=MotionCalibrator.calibrate("p",Source.SIMULATED,s)
   assertNotNull(c);assertEquals(20.0,c.intervalMs);assertEquals(Vector3(0.0,0.0,1.0),c.gravity)
   assertNull(MotionCalibrator.calibrate("p",Source.SIMULATED,s.map{it.copy(gyro=Vector3(1.0,0.0,0.0))}))
   assertNull(MotionCalibrator.calibrate("p",Source.SIMULATED,s.mapIndexed{i,v->v.copy(t=2000L+i*i)}))
 }
 @Test fun recognizesSixSyntheticTrajectoriesAndRejectsIncompleteStaleAndWrongProfile(){
   val c=MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(2000))
   for(g in LabGesture.entries){
      val trace=TrajectoryRecognizer.fixture(g,"p",2000)
      assertEquals(g.id,TrajectoryRecognizer.recognize(trace,c,2000,0.85).spellId)
      assertNull(TrajectoryRecognizer.recognize(trace.copy(allContacts=false),c,2000,0.85).spellId)
      assertNull(TrajectoryRecognizer.recognize(trace,c,3000,0.85).spellId)
      assertNull(TrajectoryRecognizer.recognize(trace.copy(profile="q"),c,2000,0.85).spellId)
      assertNull(TrajectoryRecognizer.recognize(trace.copy(source=Source.REAL),c,2000,0.85).spellId)
   }
 }
 @Test fun rejectsCasualAndAmbiguousMotion(){
   val c=MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(2000))
   val tr=TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000)
   assertNull(TrajectoryRecognizer.recognize(tr.copy(points=tr.points.map{it.copy(x=0.001,y=0.001)}),c,2000,0.85).spellId)
   assertNull(TrajectoryRecognizer.recognize(tr.copy(points=tr.points.map{it.copy(x=it.y)}),c,2000,0.85).spellId)
   assertNull(TrajectoryRecognizer.recognize(tr,null,2000,0.85).spellId)
 }
}

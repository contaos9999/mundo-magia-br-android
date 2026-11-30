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
}

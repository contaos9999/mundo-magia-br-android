package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class AdaptiveThresholdTest {
 private fun corpus(negativeConfidence:Double,positiveConfidence:Double=.97)=
    LabGesture.entries.map{LabeledScore(it,it.id,positiveConfidence)}+List(6){LabeledScore(null,LabGesture.UP.id,negativeConfidence)}
 @Test fun learnsFromTrainingAndChecksReservedValidation(){
    val p=AdaptiveThreshold.propose(AdaptiveThreshold.baseline,corpus(.88),corpus(.87))
    assertNotNull(p);assertEquals(1,p.model.version);assertTrue(p.model.threshold>.88)
    assertEquals(6,p.validation.correct);assertEquals(0,p.validation.falseAccepts)
 }
 @Test fun refusesDegradationOrInsufficientEvidence(){
    assertNull(AdaptiveThreshold.propose(AdaptiveThreshold.baseline,corpus(.88),corpus(.87,.86)))
    assertNull(AdaptiveThreshold.propose(AdaptiveThreshold.baseline,corpus(.88),corpus(.98)))
    assertNull(AdaptiveThreshold.propose(AdaptiveThreshold.baseline,emptyList(),corpus(.87)))
 }
}

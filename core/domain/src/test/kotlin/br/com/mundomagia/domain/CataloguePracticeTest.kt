package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class CataloguePracticeTest{
    @Test fun everyEditorialSpellHasUniqueGuideAndCompletesOnlyInOrder(){
        assertEquals(62,CatalogueGuides.entries.size)
        assertEquals(62,CatalogueGuides.entries.values.distinct().size)
        for((id,steps) in CatalogueGuides.entries){
            val run=CataloguePractice(id,"profile",1000)
            for((i,g) in steps.withIndex()){
                val now=2000L+i*1000
                val wrong=LabGesture.entries.first{it!=g}
                assertEquals(CataloguePracticeResult.RETRY,run.submit(TrajectoryRecognizer.fixture(wrong,"profile",now),now,.85))
                assertEquals(i,run.completedSteps)
                val trace=TrajectoryRecognizer.fixture(g,"profile",now)
                assertEquals(CataloguePracticeResult.RETRY,run.submit(trace.copy(profile="other"),now,.85))
                assertEquals(CataloguePracticeResult.RETRY,run.submit(trace.copy(source=Source.REAL),now,.85))
                assertEquals(CataloguePracticeResult.RETRY,run.submit(trace.copy(allContacts=false),now,.85))
                assertEquals(if(i==steps.lastIndex)CataloguePracticeResult.COMPLETED else CataloguePracticeResult.STEP_ACCEPTED,run.submit(trace,now,.85))
                assertEquals(i+1,run.completedSteps)
                assertEquals(if(i==steps.lastIndex)CataloguePracticeResult.CLOSED else CataloguePracticeResult.RETRY,run.submit(trace,now,.85))
            }
        }
    }
    @Test fun guideConsumesOnlyCompatibleCalibrationAndExposesCompletedTrace(){
        val run=CataloguePractice("lumos","p",1000)
        val now=2000L
        val trace=TrajectoryRecognizer.fixture(LabGesture.UP,"p",now)
        val cal=assertNotNull(MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(now)))
        for(invalid in listOf(null,cal.copy(profile="q"),cal.copy(source=Source.REAL),
            cal.copy(schemaVersion=0),cal.copy(schemaVersion=2),cal.copy(intervalMs=Double.NaN),
            cal.copy(gravity=Vector3(0.0,0.0,0.0)),cal.copy(bias=Vector3(1.0,0.0,0.0)))){
            assertEquals(CataloguePracticeResult.RETRY,run.submit(trace,now,.85,invalid))
            assertEquals(0,run.completedSteps)
            assertNull(run.completedTrace("p"))
        }
        assertEquals(CataloguePracticeResult.COMPLETED,run.submit(trace,now,.85,cal))
        assertEquals(listOf(LabGesture.UP),run.completedTrace("p"))
        assertNull(run.completedTrace("q"))
        assertEquals(CataloguePracticeResult.CLOSED,run.submit(trace,now,.85,cal))
        val buttons=CataloguePractice("lumos","p",1000,CatalogueInput.STEP_CHOICE)
        assertEquals(CataloguePracticeResult.COMPLETED,buttons.choose(LabGesture.UP,"p",now))
        assertNull(buttons.completedTrace("p"))
    }
    @Test fun versionedGestureCandidateCannotAdvanceGuideOrCreateCompletedTraceWhenUnsupported(){
        val now=2000L
        val trace=TrajectoryRecognizer.fixture(LabGesture.UP,"p",now)
        val calibration=assertNotNull(MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(now)))
        val current=TrajectoryRecognizer.recognize(trace,calibration,now,.85)
        assertEquals(Candidate.SCHEMA_VERSION,current.schemaVersion)
        var delivered:Candidate?=null
        val run=CataloguePractice("lumos","p",1000,CatalogueInput.TRACE){_,_,_,_->delivered}
        for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=-1),
            current.copy(schemaVersion=Candidate.SCHEMA_VERSION+1),current.copy(spellId=null),
            current.copy(spellId=LabGesture.DOWN.id),current.copy(confidence=Double.NaN),
            current.copy(confidence=.84),current.copy(confidence=1.01))){
            delivered=bad
            assertEquals(CataloguePracticeResult.RETRY,run.submit(trace,now,.85,calibration))
            assertEquals(0,run.completedSteps)
            assertNull(run.completedTrace("p"))
        }
        delivered=current
        assertEquals(CataloguePracticeResult.RETRY,run.submit(trace,now,.85,null))
        assertEquals(CataloguePracticeResult.RETRY,run.submit(trace,now,.85,calibration.copy(schemaVersion=0)))
        assertEquals(CataloguePracticeResult.COMPLETED,run.submit(trace,now,.85,calibration))
        assertEquals(listOf(LabGesture.UP),run.completedTrace("p"))
        assertNull(run.completedTrace("other"))
        assertEquals(CataloguePracticeResult.CLOSED,run.submit(trace,now,.85,calibration))
        val realProducer=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.COMPLETED,realProducer.submit(trace,now,.85,calibration))
    }
    @Test fun staleCancelledAndExpiredGuidesCannotAdvance(){
        val run=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.RETRY,run.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",1200),1200,.85))
        run.cancel()
        assertEquals(CataloguePracticeResult.CLOSED,run.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000),2000,.85))
        val expired=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.CLOSED,expired.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",601000),601000,.85))
        assertEquals(0,expired.completedSteps)
    }
    @Test fun accessibleRehearsalIsExplicitAndCannotBeConfusedWithRecognition(){
        val run=CataloguePractice("expecto_patronum","p",1000,CatalogueInput.STEP_CHOICE)
        for((i,g) in run.steps.withIndex()){
            val now=2000L+i*1000
            assertEquals(CataloguePracticeResult.RETRY,run.submit(TrajectoryRecognizer.fixture(g,"p",now),now,.85))
            assertEquals(CataloguePracticeResult.RETRY,run.choose(g,"other",now))
            assertEquals(CataloguePracticeResult.RETRY,run.choose(LabGesture.entries.first{it!=g},"p",now))
            assertEquals(i,run.completedSteps)
            assertEquals(if(i==run.steps.lastIndex)CataloguePracticeResult.COMPLETED else CataloguePracticeResult.STEP_ACCEPTED,run.choose(g,"p",now))
            assertEquals(i+1,run.completedSteps)
        }
        assertEquals(CataloguePracticeResult.CLOSED,run.choose(run.steps.last(),"p",6000))
        val traceOnly=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.RETRY,traceOnly.choose(LabGesture.UP,"p",2000))
        assertEquals(0,traceOnly.completedSteps)
    }

}

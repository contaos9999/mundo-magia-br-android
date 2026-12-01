package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class CataloguePracticeTest{
    @Test fun everyEditorialSpellHasUniqueGuideAndCompletesOnlyInOrder(){
        assertEquals(52,CatalogueGuides.entries.size)
        assertEquals(52,CatalogueGuides.entries.values.distinct().size)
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
    @Test fun staleCancelledAndExpiredGuidesCannotAdvance(){
        val run=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.RETRY,run.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",1200),1200,.85))
        run.cancel()
        assertEquals(CataloguePracticeResult.CLOSED,run.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000),2000,.85))
        val expired=CataloguePractice("lumos","p",1000)
        assertEquals(CataloguePracticeResult.CLOSED,expired.submit(TrajectoryRecognizer.fixture(LabGesture.UP,"p",61000),61000,.85))
        assertEquals(0,expired.completedSteps)
    }
}

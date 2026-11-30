package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class MixedTrainingFusionTest{
    private val v=RecognitionCandidate(Modality.VOICE,"lumos","p","s",Source.REAL,.97,1000)
    private val m=RecognitionCandidate(Modality.MOTION,"lumos","p","s",Source.SIMULATED,.92,1200)
    @Test fun twoOrdersAndNoReplay(){
        val first=MixedTrainingFusion("p","s",0)
        assertNull(first.offer(v,1000,false));assertEquals("lumos",first.offer(m,1200,false));assertNull(first.offer(v,1300,false))
        val second=MixedTrainingFusion("p","s",0)
        assertNull(second.offer(m,1200,false));assertEquals("lumos",second.offer(v,1300,false))
    }
    @Test fun rejectsWrongSourceProfileNarrationAndExpiry(){
        val g=MixedTrainingFusion("p","s",0)
        assertNull(g.offer(v.copy(source=Source.SIMULATED),1000,false));assertNull(g.offer(v.copy(profileId="q"),1000,false))
        assertNull(g.offer(v,1000,true));assertNull(g.offer(m,1200,false));assertNull(g.offer(v,15000,false))
        val bad=MixedTrainingFusion("p","s",0);bad.offer(v,1000,false);assertNull(bad.offer(m.copy(spellId="nox"),1200,false));assertNull(bad.offer(m,1300,false))
    }
}

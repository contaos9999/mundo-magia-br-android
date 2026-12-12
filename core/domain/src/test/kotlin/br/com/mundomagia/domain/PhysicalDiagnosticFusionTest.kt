package br.com.mundomagia.domain
import kotlin.test.*
import org.junit.Test

class PhysicalDiagnosticFusionTest{
    @Test fun rejectsReplayMismatchRevokedAndLateVoice(){
        fun gate()=PhysicalDiagnosticFusion("p",1,2,LabGesture.UP,100)
        fun candidate(g:PhysicalDiagnosticFusion,spell:String="lumos",source:Source=Source.REAL)=RecognitionCandidate(Modality.VOICE,spell,"p",g.sessionId,source,.95,200)
        val valid=gate();assertEquals("lumos",valid.confirm(candidate(valid),"p",1,2,250,true,false));assertNull(valid.confirm(candidate(valid),"p",1,2,251,true,false))
        val mismatch=gate();assertNull(mismatch.confirm(candidate(mismatch,"nox"),"p",1,2,250,true,false))
        val revoked=gate();assertNull(revoked.confirm(candidate(revoked),"p",1,2,250,false,false))
        val late=gate();assertNull(late.confirm(candidate(late),"p",1,2,3101,true,false))
        val swapped=gate();assertNull(swapped.confirm(candidate(swapped),"q",2,2,250,true,false))
        val synthetic=gate();assertNull(synthetic.confirm(candidate(synthetic,source=Source.SIMULATED),"p",1,2,250,true,false))
        val narrated=gate();assertNull(narrated.confirm(candidate(narrated),"p",1,2,250,true,true))
        val newer=gate();assertNull(newer.confirm(candidate(newer),"p",1,3,250,true,false))
    }
}

package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class LocalTutorTest{
    @Test fun neverAcceptsUncertainNarratingOrIncorrectGesture(){
        for(g in LabGesture.entries){
            val correct=Candidate(g.id,.95,"fixture")
            assertEquals(TutorVerdict.ACCEPTED,LocalTutor.assess(g,correct,.85,false).verdict)
            for(candidate in listOf(null,correct.copy(confidence=.5),correct.copy(confidence=Double.NaN),correct.copy(spellId="unknown"))){
                val f=LocalTutor.assess(g,candidate,.85,false);assertEquals(TutorVerdict.RETRY,f.verdict);assertTrue(f.text.contains(LocalTutor.guidance(g)))
            }
            assertEquals(TutorVerdict.RETRY,LocalTutor.assess(g,correct,.85,true).verdict)
            val different=LabGesture.entries.first{it!=g}
            assertEquals(TutorVerdict.INCORRECT,LocalTutor.assess(g,correct.copy(spellId=different.id),.85,false).verdict)
            assertEquals(TutorVerdict.RETRY,LocalTutor.assess(g,correct,.99,false).verdict)
        }
    }
    @Test fun versionedGestureCandidateIsRejectedByAuthorizedTutorWhenUnsupportedOrUnavailable(){
        val authority=ProtectedSessionAuthority{2000L}
        authority.bindProfile("p")
        val context=authority.securityContext()
        val trace=TrajectoryRecognizer.fixture(LabGesture.UP,"p",2000)
        val calibration=assertNotNull(MotionCalibrator.calibrate("p",Source.SIMULATED,TrajectoryRecognizer.stillFixture(2000)))
        val current=TrajectoryRecognizer.recognize(trace,calibration,2000,.85)
        assertEquals(Candidate.SCHEMA_VERSION,current.schemaVersion)
        for(bad in listOf(null,current.copy(schemaVersion=0),current.copy(schemaVersion=-1),
            current.copy(schemaVersion=Candidate.SCHEMA_VERSION+1),current.copy(spellId=null),
            current.copy(spellId="unknown"),current.copy(confidence=Double.NaN),
            current.copy(confidence=.84),current.copy(confidence=1.01))){
            assertEquals(TutorVerdict.RETRY,LocalTutor.assess(LabGesture.UP,bad,.85,false).verdict)
            assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,bad,.85,false,"p",authority,context).verdict)
        }
        assertEquals(TutorVerdict.ACCEPTED,LocalTutor.assessAuthorized(LabGesture.UP,current,.85,false,"p",authority,context).verdict)
        assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,current,.85,false,"other",authority,context).verdict)
        assertFalse(authority.allows(null,ProtectedScope.RESIDENTIAL_SCENE,"scene"))
        authority.revokeAll()
        assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,current,.85,false,"p",authority,context).verdict)
    }
    @Test fun catalogueSearchIgnoresAccentsWithoutChangingIds(){
        assertEquals(SpellBook.search("ficção"),SpellBook.search("ficcao"))
        assertTrue(SpellBook.search("ficcao").isNotEmpty())
        val lumos = SpellBook.search("Lúmos")
        assertEquals(SpellBook.search("lumos"), lumos)
        assertEquals(setOf("lumos", "lumos_maxima", "lumos_solem"), lumos.map { it.id }.toSet())
    }
}

package br.com.mundomagia.app
import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TutorAccessibilityTest{
    @get:Rule val compose=createComposeRule()
    @Test fun m26TutorConsumesPolicyWithoutFalseEvaluationOrPhysicalAction(){
        val authority=ProtectedSessionAuthority{100L}
        authority.bindProfile("learner");val live=authority.securityContext()
        val candidate=Candidate(LabGesture.UP.id,.99,"fixture")
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
            org.junit.Assert.assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,candidate,.85,false,"learner",authority,bad).verdict)
        }
        org.junit.Assert.assertEquals(TutorVerdict.ACCEPTED,LocalTutor.assessAuthorized(LabGesture.UP,candidate,.85,false,"learner",authority,live).verdict)
        org.junit.Assert.assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,candidate,.85,true,"learner",authority,live).verdict)
        org.junit.Assert.assertFalse(authority.allows(null,ProtectedScope.RESIDENTIAL_SCENE,"scene"))
        authority.revokeAll()
        org.junit.Assert.assertEquals(TutorVerdict.RETRY,LocalTutor.assessAuthorized(LabGesture.UP,candidate,.85,false,"learner",authority,live).verdict)
    }

    @Test fun retryGuidanceDisplayedAtDoubleFontScale(){
        val result=LocalTutor.assess(LabGesture.UP,Candidate(LabGesture.UP.id,.4,"fixture"),.85,false)
        compose.setContent{
            CompositionLocalProvider(LocalDensity provides Density(1f,2f)){
                Text(result.text)
            }
        }
        compose.onNodeWithText(result.text).assertIsDisplayed()
    }
}

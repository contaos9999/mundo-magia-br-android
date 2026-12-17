package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class PersonalThresholdPersistenceTest {
    @Test fun storedModelReloadsAndRemainsProfileScoped() {
        val context=ApplicationProvider.getApplicationContext<Context>()
        val a=UUID.randomUUID().toString()
        val b=UUID.randomUUID().toString()
        try {
            val metrics=CalibrationMetrics(6,6,0,6,0)
            val model=ThresholdModel(1,.97)
            assertTrue(PersonalThresholdStore(context,a).apply(ModelProposal(model,metrics,metrics)))
            assertEquals(model,PersonalThresholdStore(context,a).current())
            assertEquals(AdaptiveThreshold.baseline,PersonalThresholdStore(context,b).current())
            assertEquals(.97,ProfilePracticePreferences().threshold(LocalPreferences(),PersonalThresholdStore(context,a).current()),.0001)
            assertTrue(PersonalThresholdStore(context,a).rollback())
            assertEquals(AdaptiveThreshold.baseline,PersonalThresholdStore(context,a).current())
        } finally {
            listOf(a,b).forEach { context.deleteSharedPreferences("threshold_model_"+it) }
        }
    }
}

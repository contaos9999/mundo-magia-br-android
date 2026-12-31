package br.com.mundomagia.app

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The loudest sound only changes after the phone recognizes its owner, and no password is asked by the application. */
@RunWith(AndroidJUnit4::class)
class GuardianSafetyTest {
    @get:Rule val compose = screenRule()

    @Test fun theSoundLimitChangesOnlyAfterThePhoneConfirms() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val space = "som-" + UUID.randomUUID()
        val journey = GestureGameJourneySupport(compose)
        var answer = DeviceOwnerAnswer.REFUSED
        var stops = 0
        val asked = mutableListOf<String>()
        try {
            val limit = AudioLimit(context, space)
            compose.setContent { MaterialTheme { CompositionLocalProvider(LocalDeviceOwner provides DeviceOwner { asked += it; answer }) {
                Column(Modifier.verticalScroll(rememberScrollState())) { GuardianSafetyPanel(limit) { stops++ } }
            } } }
            compose.onNodeWithText("Quem protege é o celular").performScrollTo().assertExists()
            compose.onAllNodesWithText("PIN", substring = true).assertCountEquals(0)
            compose.onAllNodes(hasSetTextAction()).assertCountEquals(0)
            compose.onNodeWithText("Ajustar limite de áudio").performScrollTo().performClick()
            compose.onNodeWithTag("parentAudioLimit").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress) { it(10f) }
            compose.onNodeWithText("Novo limite: 10%").assertExists()
            for (denied in listOf(DeviceOwnerAnswer.REFUSED, DeviceOwnerAnswer.NO_LOCK)) {
                answer = denied
                compose.onNodeWithText("Confirmar limite de áudio").performScrollTo().performClick()
                journey.acknowledge(denied.message)
                assertEquals(35, limit.percent())
            }
            assertEquals(0, stops)
            answer = DeviceOwnerAnswer.CONFIRMED
            compose.onNodeWithText("Confirmar limite de áudio").performScrollTo().performClick()
            journey.acknowledge("Limite de áudio atualizado.")
            assertEquals(10, AudioLimit(context, space).percent())
            assertEquals(1, stops); assertEquals(List(3) { "Mudar o limite do som para 10%" }, asked)
        } finally { context.deleteSharedPreferences(space) }
    }
}

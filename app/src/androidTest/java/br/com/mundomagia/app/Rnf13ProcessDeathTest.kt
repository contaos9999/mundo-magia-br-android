package br.com.mundomagia.app

import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.Assume.assumeTrue

/**
 * Dedicated two-process laboratory. The first instrumentation is intentionally
 * interrupted externally while the production scene awaits its second read.
 * Only the second method is expected to finish; the host adjudicates both
 * the actual process death and the independently observed network transcript.
 */
class Rnf13ProcessDeathTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private val scene = ResidentialScene("RNF13 cena isolada", SceneProvider.HA,
        "https://10.0.2.2:8444",
        listOf(ResidentialStep("light.rnf13_first", true), ResidentialStep("light.rnf13_second", true)),
        SceneWindow(0, 1439, "UTC"))

    private fun requireDedicated() {
        assumeTrue("Dedicated RNF-13 process-death fixture",
            InstrumentationRegistry.getArguments().getString("mmbRnf13") == "true")
    }
    private fun tap(text: String) = compose.onNodeWithText(text).performScrollTo().performClick()
    private fun openDefinition() {
        tap("Casa encantada")
        tap(scene.name)
        compose.onNodeWithText("Carregada; nenhuma ação enviada.").performScrollTo().assertIsDisplayed()
    }
    private fun report(key: String, value: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(2, Bundle().apply { putString(key, value) })
    }

    @Test fun startAuthorizedSceneAndAwaitExternalTermination() {
        requireDedicated()
        val context = compose.activity.applicationContext
        val vault = ParentPinVault(context)
        assertFalse("Requires disposable clean emulator", vault.enrolled())
        assertTrue(vault.enroll("815703".toCharArray(), "815703".toCharArray()))
        assertTrue(scene.valid())
        assertTrue(scene.window.permits(System.currentTimeMillis()))
        val definitions = context.getSharedPreferences("residential_scene_defs", 0)
        assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
        report("rnf13_seed_pid", Process.myPid().toString())
        openDefinition()
        // Scene panel precedes the diagnostic/commissioning/schedule panels.
        // The first matching PIN is its manual execution PIN.
        compose.onAllNodes(hasSetTextAction() and hasText("PIN responsável")).onFirst()
            .performScrollTo().performTextInput("815703")
        val token = InstrumentationRegistry.getInstrumentation().context.assets
            .open("rnf13-token.txt").bufferedReader().use { it.readText().trim() }
        compose.onNode(hasSetTextAction() and hasText("Credencial temporária"))
            .performScrollTo().performTextInput(token)
        tap("Revisar execução manual")
        compose.onNodeWithText("Autorizar uma vez").performClick()
        // The host must kill this process, not let this method return.
        // No cleanup or artificial success on the interrupted execution.
        SystemClock.sleep(90_000)
        fail("Host did not terminate the active process")
    }

    @Test fun restartLoadsDefinitionWithoutRestoringAuthorizationOrReplay() {
        requireDedicated()
        val oldPid = checkNotNull(InstrumentationRegistry.getArguments().getString("oldPid")).toInt()
        assertNotEquals("Must be a newly created application process", oldPid, Process.myPid())
        val context = compose.activity.applicationContext
        val saved = checkNotNull(context.getSharedPreferences("residential_scene_defs", 0)
            .getStringSet("definitions", null)).single()
        assertEquals(scene, ResidentialSceneStorage.decode(saved))
        assertTrue(ParentPinVault(context).enrolled())
        openDefinition()
        // Loading persisted scene must not authorize it. Do not reenter either secret.
        tap("Revisar execução manual")
        compose.onNodeWithText("Autorizar uma vez").performClick()
        // Invalid credentials leave the confirmation dialog open; dismiss it
        // before inspecting the actual production panel's status.
        compose.onNodeWithText("Cancelar").performClick()
        compose.onNodeWithText("PIN, credencial ou certificado inválido.")
            .performScrollTo().assertIsDisplayed()
        report("rnf13_restart_pid", Process.myPid().toString())
        // Keep the freshly launched Activity in the foreground for longer than
        // the original scene's maximum 60-second authorization window.
        SystemClock.sleep(65_000)
        report("rnf13_restart_observed", "true")
    }
}

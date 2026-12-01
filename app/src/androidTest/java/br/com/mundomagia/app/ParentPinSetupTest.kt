package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Test
import org.junit.Rule
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class ParentPinSetupTest{
    @get:Rule val compose=createComposeRule()
    @Test fun standaloneSettingsEnrollsWithoutHardwareAndNeverOverwritesExistingPin(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="setup-"+UUID.randomUUID()
        val vault=ParentPinVault(context,namespace)
        try{
            var stopped=0
            compose.setContent{ParentPinSetupPanel(vault,{stopped++})}
            compose.onNodeWithTag("parentSetupPin").performTextInput("123456")
            compose.onNodeWithTag("parentSetupConfirmation").performTextInput("123457")
            compose.onNodeWithText("Cadastrar PIN do responsável").performClick()
            compose.waitUntil(10000){compose.onAllNodesWithText("PIN recusado. Confira os dois campos.").fetchSemanticsNodes().isNotEmpty()}
            assertFalse(vault.enrolled())
            compose.onNodeWithTag("parentSetupPin").performTextInput("123456")
            compose.onNodeWithTag("parentSetupConfirmation").performTextInput("123456")
            compose.onNodeWithText("Cadastrar PIN do responsável").performClick()
            compose.waitUntil(15000){compose.onAllNodesWithText("PIN do responsável configurado.").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithTag("parentSetupPin").assertDoesNotExist()
            compose.runOnIdle{assertEquals(2,stopped)}
            val reopened=ParentPinVault(context,namespace)
            assertTrue(reopened.verify("123456".toCharArray()))
            assertFalse(reopened.enroll("654321".toCharArray(),"654321".toCharArray()))
            assertTrue(reopened.verify("123456".toCharArray()))
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$namespace")}
        }
    }
}

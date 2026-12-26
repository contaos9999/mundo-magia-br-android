package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.Modifier
import br.com.mundomagia.domain.*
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
    @Test fun protectedSettingsRejectWrongPinWithoutChangingPolicy(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="policy-ui-"+UUID.randomUUID()
        val vault=ParentPinVault(context,namespace)
        val authority=ProtectedSessionAuthority{1000L}
        authority.bindProfile("child-fixture")
        val initialContext=authority.securityContext()
        try{
            assertTrue(vault.enroll("123456".toCharArray(),"123456".toCharArray()))
            val limit=vault.audioCeiling()
            compose.setContent{
                androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())){
                    ParentPinSetupPanel(vault,{authority.revokeAll()})
                }
            }
            compose.onNodeWithText("Alterar PIN do responsável").performScrollTo().performClick()
            compose.onNodeWithTag("parentChangeCurrent").performScrollTo().performTextInput("999999")
            compose.onNodeWithTag("parentChangeNew").performScrollTo().performTextInput("654321")
            compose.onNodeWithTag("parentChangeConfirmation").performScrollTo().performTextInput("654321")
            compose.onNodeWithText("Confirmar alteração do PIN").performScrollTo().performClick()
            GestureGameJourneySupport(compose).acknowledge("Alteração não confirmada. Confira os campos e o bloqueio temporário.")
            assertTrue(vault.verify("123456".toCharArray()))
            assertFalse(vault.verify("654321".toCharArray()))
            compose.onNodeWithText("Cancelar alteração").performScrollTo().performClick()
            // Without the app notice host, the status window reopens when its panel branch changes.
            GestureGameJourneySupport(compose).acknowledge("Alteração não confirmada. Confira os campos e o bloqueio temporário.")
            compose.onNodeWithText("Ajustar limite de áudio").performScrollTo().performClick()
            val requested=if(limit==10)5 else 10
            compose.onNodeWithTag("parentAudioLimit").performScrollTo().performSemanticsAction(SemanticsActions.SetProgress){it(requested.toFloat())}
            compose.onNodeWithText("Novo limite: $requested%").assertExists()
            compose.onNodeWithText("Confirmar limite de áudio").assertIsNotEnabled()
            compose.onNodeWithTag("parentAudioPin").performScrollTo().performTextInput("999999")
            compose.onNodeWithText("Confirmar limite de áudio").performScrollTo().performClick()
            GestureGameJourneySupport(compose).acknowledge("Ajuste de áudio recusado.")
            assertEquals(limit,ParentPinVault(context,namespace).audioCeiling())
            assertTrue(vault.verify("123456".toCharArray()))
            assertEquals(PolicyDecision.LOCAL_ONLY,authority.decisionForLocalContext(authority.securityContext()))
            assertNotEquals(PolicyDecision.LOCAL_ONLY,authority.decisionForLocalContext(initialContext))
            assertNull(authority.issue(authority.generation(),ProtectedScope.CASTER_LAB,"fixture",false,true))
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$namespace")}
            authority.revokeAll()
        }
    }

    @Test fun physicalPinAuthorizationRequiresConfirmationOnlyForEnrollment(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="physical-pin-ui-"+UUID.randomUUID()
        val vault=ParentPinVault(context,namespace)
        val authority=ProtectedSessionAuthority{1000L}
        val lab=CasterLab(authority,{false},{})
        try{
            compose.setContent{
                androidx.compose.foundation.layout.Column{
                    ParentPinPanel(lab,vault)
                }
            }
            compose.onNodeWithText("PIN do responsável",substring=false).performTextInput("123456")
            compose.onNodeWithText("Criar PIN").assertIsNotEnabled()
            compose.onNodeWithText("Confirmar PIN").performTextInput("123456")
            compose.onNodeWithText("Criar PIN").assertIsEnabled().performClick()
            GestureGameJourneySupport(compose).acknowledge("PIN criado. Digite novamente para autorizar a conexão.")
            compose.waitUntil(15000){compose.onAllNodesWithText("Autorizar com PIN").fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Confirmar PIN").assertDoesNotExist()
            compose.onNodeWithText("Autorizar com PIN").assertIsNotEnabled()
            compose.onNodeWithText("PIN do responsável",substring=false).performTextInput("123456")
            compose.onNodeWithText("Autorizar com PIN").assertIsEnabled().performClick()
            GestureGameJourneySupport(compose).acknowledge("PIN válido, mas a conexão mudou ou está ausente.")
            assertFalse(lab.authorized)
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$namespace")}
            authority.revokeAll()
        }
    }

    @Test fun samePinRotationExplainsRejectionAndPreservesCredential(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="same-pin-"+UUID.randomUUID()
        val vault=ParentPinVault(context,namespace)
        try{
            assertTrue(vault.enroll("123456".toCharArray(),"123456".toCharArray()))
            compose.setContent{
                androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())){
                    ParentPinSetupPanel(vault,{})
                }
            }
            compose.onNodeWithText("Alterar PIN do responsável").performScrollTo().performClick()
            compose.onNodeWithTag("parentChangeCurrent").performScrollTo().performTextInput("123456")
            compose.onNodeWithTag("parentChangeNew").performScrollTo().performTextInput("123456")
            compose.onNodeWithTag("parentChangeConfirmation").performScrollTo().performTextInput("123456")
            compose.onNodeWithText("Confirmar alteração do PIN").performScrollTo().performClick()
            compose.onNodeWithTag("parentChangeStatus").assertTextEquals("O novo PIN deve ser diferente do PIN atual. Nenhuma alteração realizada.")
            assertTrue(vault.verify("123456".toCharArray()))
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.test.$namespace")}
        }
    }

    @Test fun standaloneSettingsEnrollsWithoutHardwareAndNeverOverwritesExistingPin(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="setup-"+UUID.randomUUID()
        val vault=ParentPinVault(context,namespace)
        try{
            var stopped=0
            val journey=GestureGameJourneySupport(compose)
            compose.setContent{
                androidx.compose.material3.MaterialTheme{
                    androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState())){
                        ParentPinSetupPanel(vault,{stopped++})
                    }
                }
            }
            compose.onNodeWithTag("parentSetupPin").performScrollTo().performTextInput("123456")
            compose.onNodeWithTag("parentSetupConfirmation").performScrollTo().performTextInput("123457")
            compose.onNodeWithText("Cadastrar PIN do responsável").performScrollTo().performClick()
            journey.acknowledge("PIN recusado. Confira os dois campos.")
            assertFalse(vault.enrolled())
            compose.onNodeWithTag("parentSetupPin").performScrollTo().performTextInput("123456")
            compose.onNodeWithTag("parentSetupConfirmation").performScrollTo().performTextInput("123456")
            compose.onNodeWithText("Cadastrar PIN do responsável").performScrollTo().performClick()
            journey.acknowledge("PIN do responsável configurado.")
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

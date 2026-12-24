package br.com.mundomagia.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.*
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EssentialIdleMaterialTest{
    @get:Rule val compose=createAndroidComposeRule<MainActivity>()
    @Test fun essentialIdleNavigationAndBackgroundOwnNoBleImuOrAudioAcquisition(){
        fun idle(){compose.runOnIdle{
            assertTrue(compose.activity.essentialAcquisitionIdle())
            assertEquals(PackageManager.PERMISSION_DENIED,compose.activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO))
        }}
        fun has(m:SemanticsMatcher)=runCatching{compose.onAllNodes(m).fetchSemanticsNodes().size==1}.getOrDefault(false)
        fun activate(m:SemanticsMatcher){
            compose.waitUntil(20000){has(m)}
            val node=compose.onNode(m)
            if(!runCatching{node.assertIsDisplayed();true}.getOrDefault(false))node.performScrollTo().assertIsDisplayed()
            node.performSemanticsAction(SemanticsActions.OnClick){assertTrue(it())}
        }
        fun click(label:String)=activate(hasText(label) and hasClickAction() and isEnabled())
        fun home(){
            repeat(2){
                compose.waitForIdle()
                if(has(hasText("Treinamento") and hasClickAction()))return
                when{
                    has(hasText("Voltar ao menu") and hasClickAction())->click("Voltar ao menu")
                    has(hasText("Voltar ao início") and hasClickAction())->click("Voltar ao início")
                    else->throw AssertionError("Nenhum caminho de retorno disponível")
                }
            }
            compose.waitUntil(20000){has(hasText("Treinamento") and hasClickAction())}
        }
        idle()
        activate(hasContentDescription("Perfil") and hasClickAction())
        click("Meu perfil")
        idle()
        home()
        click("Configurações")
        click("Preferências e acessibilidade")
        idle()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.onActivity{assertTrue(it.essentialAcquisitionIdle())}
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
    }
}

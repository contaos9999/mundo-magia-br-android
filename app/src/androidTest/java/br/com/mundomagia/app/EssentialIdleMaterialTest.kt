package br.com.mundomagia.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.lifecycle.Lifecycle
import androidx.compose.ui.test.*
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
        idle()
        compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
        idle()
        compose.onNodeWithText("Voltar ao início").performClick()
        compose.onNodeWithText("Configurações e diagnóstico").performScrollTo().performClick()
        idle()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        compose.activityRule.scenario.onActivity{assertTrue(it.essentialAcquisitionIdle())}
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        idle()
    }
}

package br.com.mundomagia.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import br.com.mundomagia.domain.*

class MainNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun spatialMissionRespectsRealAndroidCameraDenialAndCompletesLocalFallback(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val ctx=compose.activity.applicationContext
        val permission=android.Manifest.permission.CAMERA
        val denied=android.content.pm.PackageManager.PERMISSION_DENIED
        assertEquals("Clean emulator must not pregrant camera",denied,ctx.checkSelfPermission(permission))
        val automation=instrumentation.uiAutomation
        val info=automation.serviceInfo
        val originalFlags=info.flags
        info.flags=originalFlags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo=info
        fun clickNative(matches:(android.view.accessibility.AccessibilityNodeInfo)->Boolean){
            fun find(node:android.view.accessibility.AccessibilityNodeInfo?):android.view.accessibility.AccessibilityNodeInfo?{
                if(node==null)return null
                if(matches(node)&&node.isEnabled&&node.isVisibleToUser)return node
                for(i in 0 until node.childCount)find(node.getChild(i))?.let{return it}
                return null
            }
            val until=android.os.SystemClock.elapsedRealtime()+10000
            while(android.os.SystemClock.elapsedRealtime()<until){
                val node=find(automation.rootInActiveWindow)
                if(node!=null&&node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))return
                Thread.sleep(100)
            }
            fail("Expected native Android control unavailable")
        }
        try{
            compose.onNodeWithText("Efeitos e realidade aumentada").performScrollTo().performClick()
            compose.waitUntil(5000){compose.onAllNodes(hasText("Iniciar missão espacial")).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText("Iniciar missão espacial").performScrollTo().performClick()
            clickNative{it.packageName?.toString()==ctx.packageName&&it.text?.toString()=="Abrir AR local"}
            clickNative{
                val pkg=it.packageName?.toString().orEmpty()
                pkg in setOf("com.android.permissioncontroller","com.google.android.permissioncontroller")&&
                    it.viewIdResourceName?.substringAfterLast('/')=="permission_deny_button"
            }
            compose.waitUntil(10000){compose.onAllNodes(hasText("Modo 2D disponível sem câmera.")).fetchSemanticsNodes().isNotEmpty()}
            assertEquals(denied,ctx.checkSelfPermission(permission))
            compose.onNodeWithText("Missão espacial concluída.").assertDoesNotExist()
            for(symbol in listOf("Luz imaginária","Escudo imaginário","Flores imaginárias")){
                compose.onNodeWithText(symbol).performScrollTo().performClick()
            }
            compose.onNodeWithText("Missão 2D concluída.").performScrollTo().assertIsDisplayed()
            assertEquals(denied,ctx.checkSelfPermission(permission))
        }finally{
            val restored=automation.serviceInfo
            restored.flags=originalFlags
            automation.serviceInfo=restored
        }
    }

    @Test fun actualEmergencyButtonRevokesPersistedScheduleAndDisablesSimulation(){
        val ctx=compose.activity.applicationContext
        val vault=LightingScheduleVault(ctx)
        val defs=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=defs.getStringSet("definitions",null)?.toSet()
        val prefs=ctx.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
        val authority=ProtectedSessionAuthority(android.os.SystemClock::elapsedRealtime)
        val work=androidx.work.WorkManager.getInstance(ctx)
        val scene=ResidentialScene("Emergency fixture",SceneProvider.HA,"https://192.168.1.8",
            listOf(ResidentialStep("light.emergency_fixture",true)),SceneWindow(0,1439,"UTC"))
        val now=System.currentTimeMillis()
        val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
        val plan=LightingSchedule(scene,720,setOf(tomorrow.dayOfWeek.value),now,android.os.SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
        val secret="isolated-emergency-fixture".toCharArray()
        try{
            vault.revoke()
            assertTrue(defs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(scene))).commit())
            val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCHEDULE_INSTALL,scheduleInstallTarget(plan,""),true,true))
            assertTrue(vault.installAuthorized(plan,secret,"",vault.generation(),authority,grant,authority.securityContext()){true})
            authority.revokeAll()
            val id=checkNotNull(prefs.getString("id",null))
            assertTrue(vault.configured())
            assertNull(vault.claim(id,plan))
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
            compose.onNodeWithText("Sessão simulada iniciada").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Parar tudo, inclusive programação").assertIsDisplayed().performClick()
            compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
            compose.waitUntil(5000){!vault.configured()}
            assertNull(vault.read(id))
            assertFalse(vault.occurrenceGate(id,123L){true}.dispatch{fail("Revoked occurrence dispatched");true})
        }finally{
            authority.revokeAll();secret.fill('\u0000');vault.revoke()
            work.cancelUniqueWork("mmb-lighting-schedule").result.get(10,java.util.concurrent.TimeUnit.SECONDS)
            val edit=defs.edit()
            if(original==null)edit.remove("definitions")else edit.putStringSet("definitions",original)
            edit.commit()
        }
    }

    @Test fun returningHomeStopsSimulationAndKeepsEmergencyStopReachable() {
        val school = "Perfis, livro e escola"
        val stop = "Parar tudo, inclusive programação"
        fun openSchool() = compose.onNodeWithText(school).performScrollTo().performClick()
        fun assertHeading(title: String) {
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            compose.onNode(heading.and(hasText(title))).assertIsDisplayed()
        }

        assertHeading("Mundo Magia BR")
        openSchool()
        assertHeading(school)
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText("Sessão simulada iniciada").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText(stop).assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

        assertHeading("Mundo Magia BR")
        openSchool()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText(stop).assertIsDisplayed().performClick()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
    }
}

package br.com.mundomagia.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Rect
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isEnabled
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import org.junit.Rule
import org.junit.Test
import org.junit.Assert.*
import br.com.mundomagia.domain.*

class MainNavigationTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun arSafetyInstructionsAreVisibleBeforeCameraUse(){
        val ctx=compose.activity.applicationContext
        val permission=android.Manifest.permission.CAMERA
        val denied=android.content.pm.PackageManager.PERMISSION_DENIED
        assertEquals(denied,ctx.checkSelfPermission(permission))
        compose.onNodeWithText("Efeitos e realidade aumentada").performScrollTo().performClick()
        val warning="Sobreposição 2D na imagem ao vivo, sem gravação, foto ou rastreamento espacial. Não caminhe olhando pela tela."
        compose.waitUntil(10000){compose.onAllNodes(hasText(warning)).fetchSemanticsNodes().isNotEmpty()}
        compose.onNodeWithText(warning).performScrollTo().assertIsDisplayed()
        // Enter the actual native AR Activity without requesting or granting the camera.
        androidx.test.core.app.ActivityScenario.launch(SpatialArActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fun textViews(view:android.view.View):List<android.widget.TextView> =
                    (if(view is android.widget.TextView)listOf(view)else emptyList())+
                    (if(view is android.view.ViewGroup)(0 until view.childCount).flatMap{ textViews(view.getChildAt(it)) }else emptyList())
                val views=textViews(activity.window.decorView)
                val instruction=views.single{it.text.toString()=="Aponte para uma superfície livre. Toque para fixar um objeto. Permaneça parado."}
                assertTrue(instruction.isShown)
                val open=views.single{it.text.toString()=="Abrir AR local"}
                assertTrue(open.isShown)
                assertEquals(denied,activity.checkSelfPermission(permission))
                val exit=views.single{it.text.toString()=="Voltar ao modo 2D"}
                assertTrue(exit.isShown);assertTrue(exit.isEnabled)
                exit.performClick()
            }
        }
        assertEquals(denied,ctx.checkSelfPermission(permission))
    }

    @Test fun diagnosticExportRequiresExplicitConfirmationAndCanCancel(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val resolver=compose.activity.applicationContext.contentResolver
        val files=mutableListOf<android.net.Uri>()
        fun destination():android.net.Uri{
            val values=android.content.ContentValues().apply{
                put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,"f19a-diagnostic-"+java.util.UUID.randomUUID()+".json")
                put(android.provider.MediaStore.MediaColumns.MIME_TYPE,"application/json")
                put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH,android.os.Environment.DIRECTORY_DOWNLOADS)
                put(android.provider.MediaStore.MediaColumns.IS_PENDING,1)
            }
            val uri=checkNotNull(resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI,values))
            files.add(uri)
            checkNotNull(resolver.openOutputStream(uri,"wt")).use{}
            return uri
        }
        fun bytes(uri:android.net.Uri)=checkNotNull(resolver.openInputStream(uri)).use{it.readBytes()}
        fun shown(label:String){
            compose.waitUntil(10000){compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()}
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        fun click(label:String)=compose.onNodeWithText(label).performScrollTo().performClick()
        // Intercept only the external ACTION_CREATE_DOCUMENT result, not the app consumer.
        // The target owns disposable MediaStore files; all confirmation/writing uses MainActivity.
        fun pick(uri:android.net.Uri?){
            val filter=android.content.IntentFilter(android.content.Intent.ACTION_CREATE_DOCUMENT).apply{
                addCategory(android.content.Intent.CATEGORY_OPENABLE);addDataType("application/json")
            }
            val result=android.app.Instrumentation.ActivityResult(
                if(uri==null)android.app.Activity.RESULT_CANCELED else android.app.Activity.RESULT_OK,
                uri?.let{android.content.Intent().setData(it).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)})
            val monitor=instrumentation.addMonitor(filter,result,true)
            try{
                click("Exportar diagnóstico simulado")
                shown(if(uri==null)"Exportação cancelada" else "Destino selecionado. Confirme a exportação dentro do aplicativo.")
                assertEquals(1,monitor.hits)
            }finally{instrumentation.removeMonitor(monitor)}
        }
        try{
            click("Configurações e diagnóstico")
            pick(null)
            compose.onNodeWithText("Confirmar gravação do diagnóstico").assertDoesNotExist()
            val cancelled=destination()
            pick(cancelled)
            assertEquals(0,bytes(cancelled).size)
            click("Cancelar diagnóstico")
            shown("Exportação cancelada")
            assertEquals(0,bytes(cancelled).size)
            compose.onNodeWithText("Confirmar gravação do diagnóstico").assertDoesNotExist()
            val confirmed=destination()
            pick(confirmed)
            assertEquals(0,bytes(confirmed).size)
            click("Confirmar gravação do diagnóstico")
            shown("Relatório sanitizado salvo")
            val raw=bytes(confirmed).toString(Charsets.UTF_8)
            assertTrue(DiagnosticEnvelope.verify(raw))
            val root=org.json.JSONObject(raw)
            val report=org.json.JSONObject(root.getString("payloadJson")).getJSONObject("report")
            assertEquals("SIMULATOR",report.getString("mode"))
            assertFalse(report.getBoolean("physicalVerification"))
            assertEquals(0,bytes(cancelled).size)
        }finally{files.forEach{resolver.delete(it,null,null)}}
    }

    @Test fun spatialMissionRespectsRealAndroidCameraDenialAndCompletesLocalFallback(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val ctx=compose.activity.applicationContext
        val permission=android.Manifest.permission.CAMERA
        val denied=android.content.pm.PackageManager.PERMISSION_DENIED
        assertEquals("Clean emulator must not pregrant camera",denied,ctx.checkSelfPermission(permission))
        compose.onNodeWithText("Mundo Magia BR").assertIsDisplayed()
        compose.onNodeWithText("Efeitos e realidade aumentada").performScrollTo().performClick()
        compose.waitUntil(10000){compose.onAllNodes(hasText("Iniciar missão espacial")).fetchSemanticsNodes().isNotEmpty()}
        // PermissionController is a different window/process. Do not change
        // package permission flags under a running Activity or ask Compose to
        // find a system dialog. Interact with the real native denial control.
        val automation=instrumentation.uiAutomation
        val info=automation.serviceInfo
        val originalFlags=info.flags
        info.flags = originalFlags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or
            AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        automation.serviceInfo=info
        try{
            compose.onNodeWithText("Iniciar missão espacial").performScrollTo().performClick()
            tapSystemCameraDenial(automation)
            val returnDeadline=android.os.SystemClock.elapsedRealtime()+10000
            var resumed=false
            while(!resumed&&android.os.SystemClock.elapsedRealtime()<returnDeadline){
                instrumentation.runOnMainSync{
                    resumed=compose.activity.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                }
                if(!resumed)android.os.SystemClock.sleep(100)
            }
            assertTrue("MainActivity did not resume after permission denial",resumed)
            compose.waitUntil(10000){
                runCatching{compose.onAllNodes(hasText("Câmera recusada; modo 2D permanece disponível.")).fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)
            }
            compose.onNodeWithText("Modo 2D disponível sem câmera.").performScrollTo().assertIsDisplayed()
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
        // The disposable emulator keeps camera denied. No shell permission
        // mutation or cleanup can kill the Activity or mask the real result.
    }

    @Suppress("DEPRECATION")
    private fun tapSystemCameraDenial(automation: UiAutomation) {
        val controllers = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        val denyIds = setOf("permission_deny_button", "permission_deny_and_dont_ask_again_button",
            "permission_deny_dont_ask_again_button")
        val observedIds = sortedSetOf<String>()
        val deadline = SystemClock.elapsedRealtime() + 15000

        fun findDenial(node: AccessibilityNodeInfo): Rect? {
            val id = node.viewIdResourceName
            if (id != null) observedIds.add(id)
            if (id?.substringAfterLast('/') in denyIds && node.isVisibleToUser && node.isEnabled && node.isClickable) {
                val bounds = Rect().also(node::getBoundsInScreen)
                if (!bounds.isEmpty) return bounds
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                val bounds = try { findDenial(child) } finally { child.recycle() }
                if (bounds != null) return bounds
            }
            return null
        }

        while (SystemClock.elapsedRealtime() < deadline) {
            val windows = automation.windows
            try {
                for (window in windows) {
                    if (!window.isActive && !window.isFocused) continue
                    val root = window.root ?: continue
                    val bounds = try {
                        if (root.packageName?.toString() in controllers) findDenial(root) else null
                    } finally { root.recycle() }
                    if (bounds == null) continue
                    val downTime = SystemClock.uptimeMillis()
                    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                        val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action,
                            bounds.exactCenterX(), bounds.exactCenterY(), 0)
                        try {
                            event.source = InputDevice.SOURCE_TOUCHSCREEN
                            assertTrue("Native camera denial touch was not delivered", automation.injectInputEvent(event, true))
                        } finally { event.recycle() }
                    }
                    return
                }
            } finally {
                windows.forEach { it.recycle() }
            }
            SystemClock.sleep(100)
        }
        fail("Visible native camera denial control was not found; PermissionController resource IDs: $observedIds")
    }

    @Test fun completedAdventureOpensOnlySceneReviewAndReturnsToSavedMission() {
        val db = LocalDatabase.get(compose.activity.applicationContext)
        val id = java.util.UUID.randomUUID().toString()
        val nickname = "Aventura " + id.take(8)
        val story = AdventureBook.stories[1]
        val completeNode = story.nodes.first { it.complete }
        val progress = AdventureProgressRow(id, story.id, 1, completeNode.id, false)
        try {
            kotlinx.coroutines.runBlocking {
                db.dao().createProfile(ProfileRow(id, nickname, "RIGHT"))
                db.dao().saveAdventure(progress)
            }
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText("Selecionar $nickname")).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText("Selecionar $nickname").performScrollTo().performClick()
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(story.title)).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText(story.title).performScrollTo().performClick()
            val openScenes = "Consultar cena residencial opcional"
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(openScenes)).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText(completeNode.text).performScrollTo().assertIsDisplayed()
            compose.onNodeWithText(openScenes).performScrollTo().performClick()
            compose.onNodeWithText("Cena opcional da aventura").assertIsDisplayed()
            compose.onNodeWithText("Revisar execução manual").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Nenhuma execução.").performScrollTo().assertIsDisplayed()
            compose.onNodeWithText("Autorizar uma vez").assertDoesNotExist()
            compose.onNodeWithText("Voltar à aventura").performClick()
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(completeNode.text)).fetchSemanticsNodes().size == 1
            }
            compose.onNodeWithText(completeNode.text).performScrollTo().assertIsDisplayed()
            assertEquals(progress, kotlinx.coroutines.runBlocking { db.dao().adventure(id, story.id) })
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(id))
        }
    }

    @Test fun optionalAdventureSceneExecutesOnlyAfterValidPin() {
        val inst = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        org.junit.Assume.assumeTrue("Dedicated Home Assistant adventure fixture",
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbAdventureCast") == "true")
        val context = compose.activity.applicationContext
        val db = LocalDatabase.get(context)
        val profile = java.util.UUID.randomUUID().toString()
        val nickname = "Aventura " + profile.take(8)
        val story = AdventureBook.stories.first()
        val completed = story.nodes.first { it.complete }
        val progress = AdventureProgressRow(profile, story.id, 1, completed.id, false)
        val definitions = context.getSharedPreferences("residential_scene_defs", android.content.Context.MODE_PRIVATE)
        val original = definitions.getStringSet("definitions", null)?.toSet()
        val endpoint = checkNotNull(HomeEndpoint.parse("https://10.0.2.2:8444", "light.mmb_fixture_light"))
        val scene = ResidentialScene("Cena de conclusão virtual", SceneProvider.HA, endpoint.base,
            listOf(ResidentialStep(endpoint.entity, true)), SceneWindow(0, 1439, "UTC"),
            definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=profile)
        val assets = inst.context.assets
        val cert = assets.open("mmb-ha-ci.pem").use {
            java.security.cert.CertificateFactory.getInstance("X.509").generateCertificate(it) as java.security.cert.X509Certificate
        }
        val credential = assets.open("mmb-ha-ci-token.txt").bufferedReader().use { it.readText().trim().toCharArray() }
        val tls = okhttp3.tls.HandshakeCertificates.Builder().addTrustedCertificate(cert).build()
        val transport = HomeAssistantTransport(credential, { true }, tls, null)
        val pin = "815703".toCharArray()
        fun waitText(text: String) {
            compose.waitUntil(12000) {
                compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun enter(label: String, value: String) {
            compose.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextInput(value)
        }
        fun review(pinText: String) {
            enter("PIN responsável", pinText)
            enter("Credencial temporária", String(credential))
            compose.onNodeWithText("Revisar execução manual").performScrollTo().performClick()
            compose.onNodeWithText("Autorizar uma vez").performClick()
        }

        try {
            val vault = ParentPinVault(context)
            assertFalse("Fixture must own the parent PIN namespace", vault.enrolled())
            assertTrue(vault.enroll(pin.copyOf(), pin.copyOf()))
            assertEquals("off", transport.read(endpoint))
            assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
            kotlinx.coroutines.runBlocking {
                db.dao().createProfile(ProfileRow(profile, nickname, "RIGHT"))
                db.dao().saveAdventure(progress)
            }
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            waitText("Selecionar $nickname")
            compose.onNodeWithText("Selecionar $nickname").performScrollTo().performClick()
            waitText("Consultar cena residencial opcional")
            compose.onNodeWithText("Consultar cena residencial opcional").performScrollTo().performClick()
            compose.onNodeWithText(scene.name).performScrollTo().performClick()
            assertEquals("off", transport.read(endpoint))
            review("472851")
            waitText("Autorização recusada.")
            assertEquals("off", transport.read(endpoint))
            review(String(pin))
            waitText("Cena confirmada")
            assertEquals("on", transport.read(endpoint))
            compose.onNodeWithText("Voltar à aventura").performClick()
            waitText(completed.text)
            assertEquals(progress, kotlinx.coroutines.runBlocking { db.dao().adventure(profile, story.id) })
        } finally {
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(profile))
            val restore = definitions.edit()
            if (original == null) restore.remove("definitions") else restore.putStringSet("definitions", original)
            restore.commit()
            credential.fill('\u0000')
            pin.fill('\u0000')
        }
    }

    @Test fun virtualWandEffectAndVersionedDiagnosticUnderNetworkCapture() {
        org.junit.Assume.assumeTrue("Dedicated packet capture",
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbCapture") == "true")
        simulatedWandCalibratesAndRendersGestureWithoutPhysicalPairing()
        val envelope = compose.runOnIdle {
            checkNotNull(compose.activity.prepareDiagnosticExport(DiagnosticMode.SIMULATOR))
        }
        assertTrue(DiagnosticEnvelope.verify(envelope))
        val body = org.json.JSONObject(org.json.JSONObject(envelope).getString("payloadJson"))
        assertEquals(BuildConfig.VERSION_CODE, body.getInt("versionCode"))
        assertEquals(BuildConfig.VERSION_NAME, body.getString("versionName"))
        val report = body.getJSONObject("report")
        assertEquals("SIMULATOR", report.getString("mode"))
        assertFalse(report.getBoolean("physicalVerification"))
        assertTrue(report.isNull("deviceKind"))
    }

    @Test fun sceneReviewRequiresSpecificConsentBeforeAuthorizingTvShutdown() {
        val context = compose.activity.applicationContext
        val definitions = context.getSharedPreferences("residential_scene_defs", android.content.Context.MODE_PRIVATE)
        val original = definitions.getStringSet("definitions", null)?.toSet()
        val fixture = ResidentialScene("Cena virtual de TV", SceneProvider.HA, "https://10.0.2.2:8444",
            listOf(ResidentialStep("light.mmb_fixture_light", true), ResidentialStep("media_player.mmb_tv", false)),
            SceneWindow(0, 1439, "UTC"))
        val review = "Revisar execução manual"
        val confirm = "Autorizar uma vez"
        try {
            assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(fixture))).commit())
            compose.onNodeWithText("Casa encantada").performScrollTo().performClick()
            compose.onNodeWithText(fixture.name).performScrollTo().performClick()
            compose.waitForIdle()
            compose.onNodeWithText(review).performScrollTo().performClick()
            compose.onNodeWithText("Autorizo expressamente desligar a TV indicada, mesmo se estiver em uso.").assertIsDisplayed()
            compose.onNodeWithText(confirm).assertIsNotEnabled()
            compose.onNodeWithText("Cancelar").assertIsDisplayed().performClick()
            compose.onNodeWithText(confirm).assertDoesNotExist()
            compose.onNodeWithText(review).performScrollTo().performClick()
            compose.onNodeWithText(confirm).assertIsNotEnabled()
            compose.onNodeWithText("Cancelar").performClick()
            compose.onNodeWithText("Carregada; nenhuma ação enviada.").performScrollTo().assertIsDisplayed()
        } finally {
            val restore = definitions.edit()
            if (original == null) restore.remove("definitions") else restore.putStringSet("definitions", original)
            restore.commit()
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

    @Test fun virtualCameraStreamsInForegroundAndDoesNotResumeAfterPause() {
        org.junit.Assume.assumeTrue("Dedicated virtual camera fixture",
            androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("mmbVirtualCamera") == "true")
        val instrumentation = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val activity = compose.activity
        val permission = android.Manifest.permission.CAMERA
        instrumentation.uiAutomation.grantRuntimePermission(activity.packageName, permission)
        assertEquals(android.content.pm.PackageManager.PERMISSION_GRANTED, activity.checkSelfPermission(permission))
        compose.onNodeWithText("Efeitos e realidade aumentada").performScrollTo().performClick()
        val open = "Abrir câmera local"
        val close = "Fechar câmera"
        compose.waitUntil(10000) { compose.onAllNodes(hasText(open)).fetchSemanticsNodes().size == 1 }
        compose.onNodeWithText(open).performScrollTo().performClick()

        fun findPreview(node: android.view.View): androidx.camera.view.PreviewView? {
            if (node is androidx.camera.view.PreviewView) return node
            if (node is android.view.ViewGroup) {
                for (i in 0 until node.childCount) {
                    findPreview(node.getChildAt(i))?.let { return it }
                }
            }
            return null
        }

        compose.waitUntil(20000) {
            var streaming = false
            instrumentation.runOnMainSync {
                streaming = findPreview(activity.window.decorView)?.previewStreamState?.value ==
                    androidx.camera.view.PreviewView.StreamState.STREAMING
            }
            streaming
        }
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        compose.onNodeWithText(close).performScrollTo().assertIsNotEnabled()
        instrumentation.runOnMainSync { assertNull(findPreview(activity.window.decorView)) }
        // The isolated camera lab owns this emulator instance. Grant revocation is
        // left to emulator disposal because package revocation can kill this runner.
    }

    @Test fun unavailableEmbeddedMatterLeavesLocalTrainingUsable(){
        // Default APK intentionally lacks the native SDK. This is the real unavailable
        // path, not a claim that a physical hub was disconnected.
        assertFalse(NativeMatterSceneBridge.available())
        compose.onNodeWithText("Casa encantada").performScrollTo().performClick()
        compose.onNodeWithText("Controlador Matter no Android disponível na compilação com SDK nativo.").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Voltar ao início").performClick()
        compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
        compose.onNodeWithText("Calibração sintética válida").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Simular cima").performScrollTo().performClick()
        compose.onNodeWithText("reconhecido; LED virtual",substring=true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Parar tudo, inclusive programação").assertIsDisplayed().performClick()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
    }

    @Test fun simulatedWandCalibratesAndRendersGestureWithoutPhysicalPairing() {
        compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
        compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
        compose.onNodeWithText("Calibração sintética válida").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Simular cima").performScrollTo().performClick()
        compose.onNodeWithText("reconhecido; LED virtual", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Testar toque incompleto").performScrollTo().performClick()
        compose.onNodeWithText("Gesto desconhecido ou abaixo da sensibilidade").performScrollTo().assertIsDisplayed()
    }

    @Test fun virtualProtocolBoxAbsenceAndDisconnectKeepSimulationLocal() {
        compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
        fun tap(label:String)=compose.onNodeWithText(label).performScrollTo().performClick()
        fun shown(label:String)=compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        tap("Laboratório de protocolo simulado")
        tap("Conectar caixa virtual")
        shown("Caixa virtual conectada")
        tap("Testar LED do protocolo virtual")
        shown("LED do protocolo virtual confirmado")
        tap("Simular perda da conexão")
        shown("Protocolo simulado desconectado")
        compose.onNodeWithText("Testar LED do protocolo virtual").assertIsNotEnabled()
        tap("Simular caixa ausente")
        shown("Dispositivo simulado indisponível")
        tap("Conectar varinha virtual")
        shown("Varinha virtual conectada")
        tap("Testar LED do protocolo virtual")
        shown("LED do protocolo virtual confirmado")
        val diagnostic=compose.runOnIdle { checkNotNull(compose.activity.prepareDiagnosticExport(DiagnosticMode.SIMULATOR)) }
        assertTrue(DiagnosticEnvelope.verify(diagnostic))
        val body=org.json.JSONObject(org.json.JSONObject(diagnostic).getString("payloadJson")).getJSONObject("report")
        assertEquals("SIMULATOR",body.getString("mode"))
        assertFalse(body.getBoolean("physicalVerification"))
        assertTrue(body.isNull("deviceKind"))
        compose.onNodeWithText("Parar tudo, inclusive programação").assertIsDisplayed().performClick()
        tap("Laboratório de protocolo simulado")
        shown("Protocolo simulado desconectado")
        compose.onNodeWithText("Testar LED do protocolo virtual").assertIsNotEnabled()
    }

    @Test fun settingsPersistThroughActivityRecreationAndSimulationNeverRestoresSession() {
        val store=LocalPreferencesStore(compose.activity.applicationContext)
        val initial=runBlocking{store.read()}
        val target=initial.copy(sound=!initial.sound,reducedMotion=!initial.reducedMotion,
            sensitivity=Sensitivity.entries.first{it!=initial.sensitivity})
        fun openSettings()=compose.onNodeWithText("Configurações e diagnóstico").performScrollTo().performClick()
        fun ready(label:String) {
            compose.waitUntil(15000){compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()}
        }
        fun saved(value:LocalPreferences){
            compose.waitUntil(15000){
                runBlocking{store.read()}==value &&
                    compose.onAllNodes(hasTestTag("localPreferenceSound") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun checkControls(value:LocalPreferences){
            val sound=compose.onNodeWithTag("localPreferenceSound").performScrollTo()
            if(value.sound)sound.assertIsOn() else sound.assertIsOff()
            val motion=compose.onNodeWithTag("localPreferenceReducedMotion").performScrollTo()
            if(value.reducedMotion)motion.assertIsOn() else motion.assertIsOff()
            compose.onNodeWithTag("localPreferenceSensitivity-"+value.sensitivity.name).performScrollTo().assertIsSelected()
            compose.onNodeWithText("Idioma: Português (Brasil)").performScrollTo().assertIsDisplayed()
        }
        try{
            openSettings()
            ready("Preferências carregadas")
            checkControls(initial)
            compose.onNodeWithTag("localPreferenceSound").performScrollTo().performClick()
            saved(initial.copy(sound=target.sound))
            compose.onNodeWithTag("localPreferenceReducedMotion").performScrollTo().performClick()
            saved(initial.copy(sound=target.sound,reducedMotion=target.reducedMotion))
            compose.onNodeWithTag("localPreferenceSensitivity-"+target.sensitivity.name).performScrollTo().performClick()
            saved(target)
            compose.activityRule.scenario.recreate()
            ready("Preferências carregadas")
            checkControls(target)
            compose.onNodeWithText("Voltar ao início").performClick()
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().performClick()
            compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
            compose.onNodeWithText("Calibração sintética válida").performScrollTo().assertIsDisplayed()
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("Calibrar simulador").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Simular cima").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Voltar ao início").performClick()
            openSettings()
            ready("Preferências carregadas")
            checkControls(target)
        }finally{runBlocking{store.save(initial)}}
    }

    @Test fun switchingProfileRevokesPersistedScheduleBeforeAnotherProfileCanUseIt(){
        val ctx=compose.activity.applicationContext
        val db=LocalDatabase.get(ctx)
        val first=java.util.UUID.randomUUID().toString();val second=java.util.UUID.randomUUID().toString()
        val firstName="Agenda A "+first.take(8);val secondName="Agenda B "+second.take(8)
        val vault=LightingScheduleVault(ctx)
        val defs=ctx.getSharedPreferences("residential_scene_defs",android.content.Context.MODE_PRIVATE)
        val original=defs.getStringSet("definitions",null)?.toSet()
        val records=ctx.getSharedPreferences("lighting_schedule_v1",android.content.Context.MODE_PRIVATE)
        val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val scene=ResidentialScene("Agenda perfil",SceneProvider.HA,"https://192.168.1.8",
            listOf(ResidentialStep("light.profile_fixture",true)),SceneWindow(0,1439,"UTC"),
            definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=first)
        val secret="isolated-profile-fixture".toCharArray()
        fun choose(name:String){
            compose.waitUntil(15000){compose.onAllNodes(hasText("Selecionar "+name)).fetchSemanticsNodes().size==1}
            compose.onNodeWithText("Selecionar "+name).performScrollTo().performClick()
            compose.waitUntil(15000){compose.onAllNodes(hasText("Ativo: "+name)).fetchSemanticsNodes().size==1}
        }
        try{
            runBlocking{
                db.dao().createProfile(ProfileRow(first,firstName,"LEFT"))
                db.dao().createProfile(ProfileRow(second,secondName,"RIGHT"))
            }
            vault.revoke()
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            choose(firstName)
            val now=System.currentTimeMillis()
            val tomorrow=java.time.Instant.ofEpochMilli(now).atZone(java.time.ZoneOffset.UTC).plusDays(1)
            val plan=LightingSchedule(scene,720,setOf(tomorrow.dayOfWeek.value),now,SystemClock.elapsedRealtime(),LightingScheduleVault.boot(ctx))
            assertTrue(defs.edit().putStringSet("definitions",setOf(ResidentialSceneStorage.encode(scene))).commit())
            authority.bindProfile(first)
            val grant=checkNotNull(authority.issue(authority.generation(),ProtectedScope.SCHEDULE_INSTALL,scheduleInstallTarget(plan,""),true,true))
            assertTrue(vault.installAuthorized(plan,secret,"",vault.generation(),authority,grant,authority.securityContext()){true})
            authority.revokeAll()
            val id=checkNotNull(records.getString("id",null))
            assertTrue(vault.configured())
            choose(secondName)
            compose.waitUntil(5000){!vault.configured()}
            assertNull(vault.read(id))
            assertNull(vault.claim(id,plan))
            assertFalse(vault.occurrenceGate(id,123L){true}.dispatch{fail("Old profile schedule dispatched");true})
        }finally{
            authority.revokeAll();secret.fill('\u0000');vault.revoke()
            val edit=defs.edit()
            if(original==null)edit.remove("definitions")else edit.putStringSet("definitions",original)
            edit.commit()
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id IN (?,?)",arrayOf(first,second))
        }
    }

    @Test fun profileAudioFollowsPersistedSelectionAndNeverOverridesGlobalMute(){
        val ctx=compose.activity.applicationContext
        val store=LocalPreferencesStore(ctx)
        val db=LocalDatabase.get(ctx)
        val first=java.util.UUID.randomUUID().toString();val second=java.util.UUID.randomUUID().toString()
        val firstName="Silencioso "+first.take(8);val secondName="Sonoro "+second.take(8)
        val initial=runBlocking{store.read()}
        val soundControl=hasTestTag("localSpellRecording-lumos") and hasText("Ouvir gravação individual de Lumos")
        fun choose(name:String){
            compose.waitUntil(15000){compose.onAllNodes(hasText("Selecionar "+name)).fetchSemanticsNodes().size==1}
            compose.onNodeWithText("Selecionar "+name).performScrollTo().performClick()
            compose.waitUntil(15000){compose.onAllNodes(hasText("Ativo: "+name)).fetchSemanticsNodes().size==1 &&
                compose.onAllNodes(hasText("Preferências do perfil carregadas.")).fetchSemanticsNodes().isNotEmpty()}
        }
        fun audible(enabled:Boolean){
            compose.waitUntil(15000){
                compose.onAllNodes(soundControl).fetchSemanticsNodes().size==1 &&
                    compose.onAllNodes(soundControl and isEnabled()).fetchSemanticsNodes().isNotEmpty()==enabled
            }
            val control=compose.onNode(soundControl).performScrollTo().assertIsDisplayed()
            if(enabled)control.assertIsEnabled().assertHasClickAction()
            else control.assertIsNotEnabled()
        }
        try{
            runBlocking{
                store.save(initial.copy(sound=true))
                db.dao().createProfile(ProfileRow(first,firstName,"LEFT"))
                db.dao().createProfile(ProfileRow(second,secondName,"RIGHT"))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(first,ProfilePracticePreferences(sound=false)))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(second,ProfilePracticePreferences(sound=true)))
            }
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            choose(firstName);audible(false)
            choose(secondName);audible(true)
            compose.onNodeWithText("Som neste perfil (respeita os limites gerais)").performScrollTo().assertIsOn().performClick()
            compose.waitUntil(15000){runBlocking{db.dao().practicePreferences(second)?.sound==false}}
            audible(false)
            compose.activityRule.scenario.recreate()
            compose.waitUntil(15000){compose.onAllNodes(hasText("Ativo: "+secondName)).fetchSemanticsNodes().isNotEmpty()}
            audible(false)
            compose.onNodeWithText("Som neste perfil (respeita os limites gerais)").performScrollTo().assertIsOff().performClick()
            compose.waitUntil(15000){runBlocking{db.dao().practicePreferences(second)?.sound==true}}
            audible(true)
            compose.onNodeWithText("Voltar ao início").performClick()
            compose.onNodeWithText("Configurações e diagnóstico").performScrollTo().performClick()
            compose.onNodeWithTag("localPreferenceSound").performScrollTo().assertIsOn().performClick()
            compose.waitUntil(15000){runBlocking{!store.read().sound}}
            compose.onNodeWithText("Voltar ao início").performClick()
            compose.onNodeWithText("Perfis, livro e escola").performScrollTo().performClick()
            audible(false)
        }finally{
            runBlocking{store.save(initial)}
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id IN (?,?)",arrayOf(first,second))
        }
    }

    @Test fun catalogueAndAccessiblePracticeWithMutedStaticSettingsNeverCreditExplicitChoice(){
        val ctx=compose.activity.applicationContext
        val db=LocalDatabase.get(ctx)
        val store=LocalPreferencesStore(ctx)
        val previous=runBlocking{store.read()}
        val id=java.util.UUID.randomUUID().toString()
        val nickname="Acessível "+id.take(8)
        fun present(label:String)=compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()
        fun await(label:String,enabled:Boolean=false){
            val matcher=if(enabled) hasText(label) and isEnabled() else hasText(label)
            try{
                compose.waitUntil(15000){compose.onAllNodes(matcher).fetchSemanticsNodes().size==1}
            }catch(e:Exception){
                val status=listOf("Ativo: "+nickname,"Carregando preferências do perfil.",
                    "Preferências incompatíveis; treino configurável indisponível.","Falha ao carregar perfil",
                    "Banco indisponível; dados preservados.","Preferências do perfil carregadas.")
                    .filter(::present)
                throw AssertionError("Controle esperado: "+label+"; estado do perfil: "+status.joinToString(),e)
            }
        }
        fun visible(label:String){
            await(label)
            compose.onNodeWithText(label).performScrollTo().assertIsDisplayed()
        }
        fun click(label:String){
            await(label,enabled=true)
            compose.onNodeWithText(label).performScrollTo().assertIsEnabled().assertHasClickAction().performClick()
        }
        fun noCredit(){assertEquals(0,runBlocking{db.dao().attempts(id)})}
        try{
            runBlocking{
                store.save(previous.copy(sound=false,reducedMotion=true))
                db.dao().createProfile(ProfileRow(id,nickname,"LEFT"))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(id,ProfilePracticePreferences(sound=false)))
            }
            compose.activityRule.scenario.recreate()
            click("Perfis, livro e escola")
            // The profile list and its authorized Room snapshot load asynchronously.
            click("Selecionar "+nickname)
            visible("Ativo: "+nickname)
            visible("Preferências do perfil carregadas.")
            compose.onNodeWithText("Som neste perfil (respeita os limites gerais)").performScrollTo()
                .assertHasClickAction().assertIsOff().assertHeightIsAtLeast(48.dp)
            compose.onNode(hasTestTag("localSpellRecording-lumos") and hasText("Ouvir gravação individual de Lumos")).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
            visible("Backup local cifrado")
            compose.onNodeWithText("Escolher arquivo para importar").performScrollTo().assertHasClickAction().assertHeightIsAtLeast(48.dp)
            val search=compose.onNodeWithTag("catalogueSearch")
            val heading=SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            fun spellHeading(name:String)=compose.onNode(heading.and(hasText(name)))
            fun shown(name:String){
                compose.waitUntil(15000){compose.onAllNodes(heading.and(hasText(name))).fetchSemanticsNodes().size==1}
                spellHeading(name).performScrollTo().assertIsDisplayed()
            }
            fun searchFor(query:String){search.performScrollTo().performTextReplacement(query)}
            searchFor("lúmos")
            shown("Lumos")
            shown("Lumos Maxima")
            shown("Lumos Solem")
            click("Intermediário")
            compose.onNodeWithText("Intermediário").assertIsSelected()
            spellHeading("Lumos").assertDoesNotExist()
            shown("Lumos Maxima")
            shown("Lumos Solem")
            // An empty result is a separate assertion, not an assumption about
            // the former 52-spell inventory. Keep the accent and filter checks.
            searchFor("mmbsemresultadocatalogo62")
            visible("Nenhum feitiço encontrado com estes filtros.")
            spellHeading("Lumos Maxima").assertDoesNotExist()
            spellHeading("Lumos Solem").assertDoesNotExist()
            searchFor("lúmos")
            shown("Lumos Maxima")
            shown("Lumos Solem")
            click("Básico")
            compose.onNodeWithText("Básico").assertIsSelected()
            shown("Lumos")
            spellHeading("Lumos Maxima").assertDoesNotExist()
            spellHeading("Lumos Solem").assertDoesNotExist()
            visible("Adicionar Lumos aos favoritos")
            click("Adicionar Lumos aos favoritos")
            compose.waitUntil(15000){runBlocking{db.dao().favorites(id)==listOf("lumos")}}
            click("Favoritos do perfil")
            visible("Remover Lumos dos favoritos")
            compose.onNode(hasTestTag("catalogueExplanation-lumos") and hasText("Ouvir explicação de Lumos")).performScrollTo().assertIsDisplayed().assertIsNotEnabled()
            click("Praticar Lumos")
            visible("Guia virtual: Lumos")
            click("Alternativa por botões (sem reconhecimento)")
            click("Iniciar prática do feitiço")
            click("Escolher baixo")
            visible("Escolha diferente da etapa. Tente novamente.")
            noCredit()
            click("Escolher cima")
            visible("Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico.")
            noCredit()
            compose.onNodeWithText("Parar tudo, inclusive programação").assertHasClickAction().performClick()
            noCredit()
        }finally{
            runBlocking{store.save(previous)}
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id = ?",arrayOf(id))
        }
    }

    @Test fun homeBookShortcutBringsCatalogueIntoViewWithEmergencyStopAvailable() {
        compose.onNodeWithText("Abrir Livro de Feitiços").performScrollTo().performClick()
        compose.waitForIdle()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        compose.onNode(heading.and(hasText("Livro de feitiços — catálogo inicial"))).assertIsDisplayed()
        compose.onNodeWithText("Parar tudo, inclusive programação").assertIsDisplayed().assertHasClickAction()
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
        compose.onNodeWithText("Iniciar sessão simulada").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodes(hasText("Sessão simulada iniciada")).fetchSemanticsNodes().isNotEmpty()
        }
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

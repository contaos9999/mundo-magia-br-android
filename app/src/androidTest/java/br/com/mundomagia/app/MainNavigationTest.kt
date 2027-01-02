package br.com.mundomagia.app

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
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
    @get:Rule val compose = activityRule<MainActivity>()
    private fun exists(m:SemanticsMatcher):Boolean = runCatching { compose.onAllNodes(m).fetchSemanticsNodes().size==1 }.getOrDefault(false)
    private fun tapCurrent(label:String) {
        val m=hasText(label) and hasClickAction() and isEnabled()
        compose.waitUntil(20000){exists(m)}
        val node=compose.onNode(m)
        // Dialog and fixed bottom tabs do not live inside the page scroll.
        if(exists(m and hasAnyAncestor(isDialog()))) node.assertIsDisplayed().performClick()
        else { if(!runCatching{node.assertIsDisplayed();true}.getOrDefault(false)) node.performScrollTo(); node.performClick() }
    }
    private fun tab(label:String){
        val m=hasContentDescription(label) and hasClickAction()
        compose.waitUntil(20000){exists(m)}
        compose.onNode(m).assertIsDisplayed().performClick()
    }
    /** A bare timeout hid the cause of intermittent failures: say what was on screen. */
    private fun onScreen()=runCatching{compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes()
        .flatMap{it.config[SemanticsProperties.Text]}.map{it.text}.distinct().take(40)}.getOrDefault(emptyList())
    private fun notice(label:String,substring:Boolean=false,critical:Boolean=false){
        val m=hasText(label,substring=substring)
        try{compose.waitUntil(20000){exists(m)}}catch(e:Throwable){throw AssertionError("Aviso ausente: "+label+"; na tela: "+onScreen(),e)}
        val node=compose.onNode(m)
        if(exists(m and hasAnyAncestor(isDialog()))){
            node.assertIsDisplayed()
            val action=if(critical)"Ciente do aviso" else magicNoticeKind(label).action
            val button=hasText(action) and hasClickAction() and hasAnyAncestor(isDialog())
            compose.waitUntil(10000){exists(button)}
            compose.onNode(button).assertIsDisplayed().performClick()
        }else{if(!runCatching{node.assertIsDisplayed();true}.getOrDefault(false)) node.performScrollTo().assertIsDisplayed()}
    }
    /** Acknowledges queued result windows, oldest first, until the expected one is shown. */
    private fun noticeAfterPending(label:String){
        val target=hasText(label) and hasAnyAncestor(isDialog())
        val actions=MagicNoticeKind.entries.map{it.action}.distinct()
        // The expected window may open between the look and the tap: only a window without it is closed.
        val other=hasAnyAncestor(isDialog() and hasAnyDescendant(hasText(label)).not())
        val dismissed=mutableListOf<String>()
        try{
            compose.waitUntil(20000){
                if(exists(target))true else{
                    actions.firstOrNull{action->
                        val button=hasText(action) and hasClickAction() and hasAnyAncestor(isDialog()) and other
                        exists(button)&&runCatching{compose.onNode(button).performClick()}.isSuccess
                    }?.let{dismissed.add(it)}
                    false
                }
            }
        }catch(e:ComposeTimeoutException){throw AssertionError("Aviso ausente: "+label+"; janelas confirmadas="+dismissed.size,e)}
        notice(label)
    }
    private fun backHome(){
        // The guardian area adds one level between a tool and the menu.
        repeat(2){if(exists(hasText("Voltar ao menu") and hasClickAction()))tapCurrent("Voltar ao menu")}
        for(room in listOf("Voltar ao salão","Voltar à biblioteca"))if(exists(hasText(room) and hasClickAction()))tapCurrent(room)
        if(exists(hasText("Voltar aos ajustes") and hasClickAction()))tapCurrent("Voltar aos ajustes")
        tapCurrent("Voltar ao castelo")
        compose.onNodeWithText("O castelo").assertIsDisplayed()
    }
    private fun profile(){tapCurrent("Meu perfil");tapCurrent("Meu perfil")}
    private fun simulator(){tapCurrent("Ajustes");tapCurrent("Configurações");tapCurrent("Área do responsável");tapCurrent("Simulador e calibração")}
    private fun settings(){tapCurrent("Ajustes");tapCurrent("Configurações");tapCurrent("Preferências e acessibilidade")}
    private fun practiceSettings(){tapCurrent("Treinamento");tapCurrent("Configurações de treino")}
    private fun practiceLoaded()=compose.waitUntil(20000){exists(hasText("Som ligado") and isEnabled())}
    private fun missions(){tapCurrent("Aventuras");tapCurrent("Missões e aventuras")}
    // Exercise the real accessible onClick action (not coordinates or a private controller).
    // Partially visible cards can have their physical center obscured by the bottom bar.
    // Compose's single performScrollTo can return while a clipped child remains
    // outside the viewport. Scroll the actual ancestor, never click a hidden node.
    /** ui-test prints everything inside a node it finds, on the test thread. For a page or the book grid that
     * walk races with the UI thread still drawing ("Detected multithreaded access to SnapshotStateObserver").
     * Large containers are therefore read and moved only on the UI thread. */
    private fun <T> onContainer(m:SemanticsMatcher,index:Int=0,use:(SemanticsNode)->T):T{
        val container=compose.onAllNodes(m).fetchSemanticsNodes()[index]
        return compose.runOnIdle{use(container)}
    }
    private fun scrollContainer(m:SemanticsMatcher,index:Int,delta:Float){
        onContainer(m,index){checkNotNull(it.config[SemanticsActions.ScrollBy].action)(0f,delta)}
        compose.waitForIdle()
    }
    /** Walks a lazy grid from its start until the item is composed. */
    private fun scrollGridTo(grid:SemanticsMatcher,item:SemanticsMatcher,label:String){
        // The grid prepares the next cards before showing them: a card counts only once it has a place.
        fun placed()=compose.onAllNodes(item).fetchSemanticsNodes().any{it.layoutInfo.isPlaced}
        compose.waitUntil(20000){exists(grid)}
        if(placed())return
        onContainer(grid){checkNotNull(it.config[SemanticsActions.ScrollToIndex].action)(0)}
        compose.waitForIdle()
        repeat(80){
            if(placed())return
            val before=onContainer(grid){it.config[SemanticsProperties.VerticalScrollAxisRange].value()}
            scrollContainer(grid,0,onContainer(grid){it.boundsInRoot.height*0.65f}.coerceAtLeast(48f))
            if(onContainer(grid){it.config[SemanticsProperties.VerticalScrollAxisRange].value()}==before){
                if(placed())return
                throw AssertionError("Item ausente da grade: "+label+"; na tela: "+onScreen())
            }
        }
        throw AssertionError("Item não encontrado na grade: "+label)
    }
    private fun revealCurrent(m:SemanticsMatcher,label:String):SemanticsNodeInteraction {
        val node=compose.onNode(m)
        try{compose.waitUntil(20000){exists(m)}}catch(e:Throwable){
            throw AssertionError("Controle ausente: "+label+"; na tela: "+onScreen(),e)}
        fun displayed()=runCatching{node.assertIsDisplayed();true}.getOrDefault(false)
        if(displayed())return node
        runCatching{node.performScrollTo()}
        compose.waitForIdle()
        if(displayed())return node
        val scrollMatcher=hasScrollAction() and hasAnyDescendant(m) and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        // Scrolling can take the item out of a lazy grid, so each container is followed by its own identity.
        val ancestors=compose.onAllNodes(scrollMatcher).fetchSemanticsNodes().map{it.id}
        val deadline=SystemClock.elapsedRealtime()+25000L
        val samples=mutableListOf<String>()
        for((index,id) in ancestors.withIndex()){
            val container=SemanticsMatcher("contêiner "+id){it.id==id}
            if(!runCatching{onContainer(container){it.layoutInfo.isPlaced&&!it.boundsInRoot.isEmpty}}.getOrDefault(false))continue
            fun position()=onContainer(container){it.config[SemanticsProperties.VerticalScrollAxisRange].value()}
            fun end()=onContainer(container){it.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()}
            fun scroll(delta:Float)=scrollContainer(container,0,delta)
            val initial=position()
            val endValue=end()
            if(!initial.isFinite()||!endValue.isFinite()||endValue<=0f)continue
            // Search from start in measured viewport increments, checking actual
            // visibility after every real scroll rather than trusting action return.
            if(initial>0f){scroll(-initial);if(displayed())return node}
            var stalled=0
            for(stepNumber in 0 until 60){
                if(displayed())return node
                if(SystemClock.elapsedRealtime()>deadline)break
                val before=position();val limit=end()
                if(before>=limit-1f||stalled>=3)break
                val step=(onContainer(container){it.boundsInRoot.height}*0.65f).coerceAtLeast(48f)
                scroll(minOf(step,limit-before))
                val after=position()
                stalled=if(kotlin.math.abs(after-before)<0.5f)stalled+1 else 0
            }
            samples.add("ancestor="+index+" start="+initial+" end="+position()+" max="+end())
            if(displayed())return node
        }
        throw AssertionError("Controle permanece fora da janela: "+label+"; scrollAncestors="+ancestors.size+"; "+samples.joinToString())
    }
    private fun activateCurrent(m:SemanticsMatcher,label:String){
        val node=revealCurrent(m,label)
        node.assertIsDisplayed().assertIsEnabled().assertHasClickAction().performSemanticsAction(SemanticsActions.OnClick){assertTrue(it())}
        compose.waitForIdle()
    }
    private fun showText(label:String)=revealCurrent(hasText(label),label).assertIsDisplayed()
    private fun noticeRevealed(label:String,substring:Boolean=false){
        revealCurrent(hasText(label,substring=substring),label)
        notice(label,substring=substring)
    }
    private fun clickAccessible(label:String)=activateCurrent(hasText(label) and hasClickAction() and isEnabled(),label)
    private fun tabAccessible(label:String)=activateCurrent(hasContentDescription(label) and hasClickAction() and isEnabled(),label)
    private fun homeAccessible(){
        repeat(4){
            if(exists(hasText("Treinamento") and hasClickAction()))return
            when{
                exists(hasText("Voltar ao menu") and hasClickAction())->clickAccessible("Voltar ao menu")
                exists(hasText("Voltar ao salão") and hasClickAction())->clickAccessible("Voltar ao salão")
                exists(hasText("Voltar à biblioteca") and hasClickAction())->clickAccessible("Voltar à biblioteca")
                exists(hasText("Voltar aos ajustes") and hasClickAction())->clickAccessible("Voltar aos ajustes")
                exists(hasText("Voltar ao castelo") and hasClickAction())->clickAccessible("Voltar ao castelo")
                else->throw AssertionError("Caminho de retorno ausente")
            }
        }
        compose.waitUntil(20000){exists(hasText("Treinamento") and hasClickAction())}
    }
    private fun profileAccessible(){clickAccessible("Meu perfil");clickAccessible("Meu perfil")}
    private fun simulatorAccessible(){clickAccessible("Ajustes");clickAccessible("Configurações");clickAccessible("Área do responsável");clickAccessible("Simulador e calibração")}
    private fun practiceSettingsAccessible(){clickAccessible("Treinamento");clickAccessible("Configurações de treino")}
    private fun missionsAccessible(){clickAccessible("Aventuras");clickAccessible("Missões e aventuras")}
    private fun selectAccessible(name:String, id:String, db:LocalDatabase){
        clickAccessible("Selecionar "+name)
        compose.waitUntil(20000){runBlocking{ActiveProfileSelection(compose.activity.applicationContext).restore(db)}==id}
        val selected=hasText("Ativo: "+name) and hasClickAction()
        compose.waitUntil(20000){exists(selected)}
        revealCurrent(selected,"Perfil ativo do teste").assertIsDisplayed()
    }
    private fun stopAndAcknowledge(){
        compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed().assertHasClickAction().performClick()
        notice("Sessões encerradas. Confira se os efeitos físicos cessaram.",critical=true)
    }


    @Test fun spatialMissionRespectsRealAndroidCameraDenialAndCompletesLocalFallback(){
        val instrumentation=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        val ctx=compose.activity.applicationContext
        val local=LocalPreferencesStore(ctx)
        val initial=runBlocking{local.read()}
        try{
        if(initial.reducedMotion){runBlocking{local.save(initial.copy(reducedMotion=false))};compose.activityRule.scenario.recreate()}
        val permission=android.Manifest.permission.CAMERA
        val denied=android.content.pm.PackageManager.PERMISSION_DENIED
        assertEquals("Clean emulator must not pregrant camera",denied,ctx.checkSelfPermission(permission))
        compose.onNodeWithText("O castelo").assertIsDisplayed()
        clickAccessible("Efeitos")
        clickAccessible("Realidade aumentada")
        clickAccessible("Cristais na sala")
        compose.waitUntil(20000){exists(hasText("Procurar cristais") and hasClickAction())}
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
            clickAccessible("Procurar cristais")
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
                runCatching{compose.onAllNodes(hasText(CAMERA_OFF)).fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)
            }
            noticeRevealed(CAMERA_OFF)
            assertEquals(denied,ctx.checkSelfPermission(permission))
            compose.onNodeWithText("Missão dos cristais concluída.").assertDoesNotExist()
            clickAccessible("Voltar ao menu")
            clickAccessible("Caça aos símbolos")
            for(place in hiddenSymbols(0).keys)tabAccessible("Olhar "+place.label)
            noticeRevealed("Nova conquista: você achou os três símbolos!")
            showText("3 de 3 símbolos")
            assertEquals(denied,ctx.checkSelfPermission(permission))
        }finally{
            val restored=automation.serviceInfo
            restored.flags=originalFlags
            automation.serviceInfo=restored
        }
        // Real permission denial must never be manufactured with a shell reset.
        }finally{runBlocking{local.save(initial)}}
    }

    @Suppress("DEPRECATION")
    private fun tapSystemCameraDenial(automation: UiAutomation) {
        val controllers = setOf("com.android.permissioncontroller", "com.google.android.permissioncontroller")
        val denyIds = setOf("permission_deny_button", "permission_deny_and_dont_ask_again_button",
            "permission_deny_dont_ask_again_button")
        val observedIds = sortedSetOf<String>()
        val deadline = SystemClock.elapsedRealtime() + 15000

        fun clickDenial(node: AccessibilityNodeInfo): Boolean {
            val id = node.viewIdResourceName
            if (id != null) observedIds.add(id)
            if (id?.substringAfterLast('/') in denyIds && node.isVisibleToUser && node.isEnabled && node.isClickable) {
                return node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            }
            for (index in 0 until node.childCount) {
                val child = node.getChild(index) ?: continue
                val clicked = try { clickDenial(child) } finally { child.recycle() }
                if (clicked) return true
            }
            return false
        }

        var clicked = false
        while (SystemClock.elapsedRealtime() < deadline) {
            var controllerVisible = false
            val windows = automation.windows
            try {
                for (window in windows) {
                    val root = window.root ?: continue
                    try {
                        if (root.packageName?.toString() !in controllers || !root.isVisibleToUser) continue
                        controllerVisible = true
                        if (!clicked && (window.isActive || window.isFocused)) clicked = clickDenial(root)
                    } finally { root.recycle() }
                }
            } finally {
                windows.forEach { it.recycle() }
            }
            if (clicked && !controllerVisible) return
            SystemClock.sleep(100)
        }
        if (clicked) fail("Native camera denial was accepted but PermissionController did not close")
        fail("Visible native camera denial control was not found; PermissionController resource IDs: $observedIds")
    }

    @Test fun completedAdventureOpensOnlySceneReviewAndReturnsToSavedMission() {
        val db = LocalDatabase.get(compose.activity.applicationContext)
        val id = java.util.UUID.randomUUID().toString()
        val nickname = "Aventura " + id.take(8)
        val story = AdventureBook.stories[1]
        val completeNode = story.nodes.first { it.complete }
        val progress = AdventureProgressRow(id, story.id, 1, completeNode.id, false)
        val selection=ActiveProfileSelection(compose.activity.applicationContext)
        val originalSelection=runBlocking{selection.restore(db)}
        try {
            kotlinx.coroutines.runBlocking {
                db.dao().createProfile(ProfileRow(id, nickname, "RIGHT"))
                db.dao().saveAdventure(progress)
            }
            profileAccessible()
            selectAccessible(nickname,id,db)
            homeAccessible();missionsAccessible()
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(story.title)).fetchSemanticsNodes().size == 1
            }
            clickAccessible(story.title)
            val openScenes = "Consultar cena residencial opcional"
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(openScenes)).fetchSemanticsNodes().size == 1
            }
            showText(completeNode.text)
            clickAccessible(openScenes)
            compose.onNodeWithText("Cena opcional da aventura").assertIsDisplayed()
            showText("Criar uma cena")
            compose.onNodeWithText("Usar esta cena").assertDoesNotExist()
            // Initial status is deliberately not emitted as a result window.
            compose.onNodeWithText("Nenhuma execução.").assertDoesNotExist()
            compose.onNodeWithText("Autorizar uma vez").assertDoesNotExist()
            clickAccessible("Voltar à aventura")
            compose.waitUntil(10000) {
                compose.onAllNodes(hasText(completeNode.text)).fetchSemanticsNodes().size == 1
            }
            showText(completeNode.text)
            assertEquals(progress, kotlinx.coroutines.runBlocking { db.dao().adventure(id, story.id) })
        } finally {
            selection.save(originalSelection)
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
        fun waitText(text: String) {
            compose.waitUntil(12000) {
                compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()
            }
        }
        fun enter(label: String, value: String) {
            compose.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextInput(value)
        }

        try {
            assertEquals("off", transport.read(endpoint))
            assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
            kotlinx.coroutines.runBlocking {
                db.dao().createProfile(ProfileRow(profile, nickname, "RIGHT"))
                db.dao().saveAdventure(progress)
            }
            profileAccessible()
            selectAccessible(nickname,profile,db)
            homeAccessible();missionsAccessible()
            waitText(story.title)
            clickAccessible(story.title)
            clickAccessible("Consultar cena residencial opcional")
            clickAccessible(scene.name)
            showText("Passo 5 de 5")
            assertEquals("off", transport.read(endpoint))
            // One look at the scene and a "no" send nothing.
            enter("Chave da casa (não fica guardada)", String(credential))
            clickAccessible("Usar esta cena")
            clickAccessible("Cancelar")
            assertEquals("off", transport.read(endpoint))
            clickAccessible("Usar esta cena")
            clickAccessible("Autorizar uma vez")
            waitText("Pronto! A cena funcionou.")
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
        val owner=runBlocking{ActiveProfileSelection(context).restore(LocalDatabase.get(context))}
        val fixture = ResidentialScene("Cena virtual de TV", SceneProvider.HA, "https://10.0.2.2:8444",
            listOf(ResidentialStep("light.mmb_fixture_light", true), ResidentialStep("media_player.mmb_tv", false)),
            SceneWindow(0, 1439, "UTC"),definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=owner)
        val review = "Usar esta cena"
        val confirm = "Autorizar uma vez"
        try {
            assertTrue(fixture.valid())
            assertTrue(fixture.ownedBy(owner))
            assertTrue(definitions.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(fixture))).commit())
            clickAccessible("Casa encantada");clickAccessible("Cenas mágicas")
            clickAccessible(fixture.name)
            showText("Passo 5 de 5")
            clickAccessible(review)
            showText("Autorizo expressamente desligar a TV indicada, mesmo se estiver em uso.")
            revealCurrent(hasText(confirm),confirm).assertIsDisplayed().assertIsNotEnabled()
            revealCurrent(hasText("Cancelar") and hasClickAction(),"Cancelar").assertIsDisplayed().assertIsEnabled().performClick()
            compose.onNodeWithText(confirm).assertDoesNotExist()
            clickAccessible(review)
            revealCurrent(hasText(confirm),confirm).assertIsDisplayed().assertIsNotEnabled()
            revealCurrent(hasText("Cancelar") and hasClickAction(),"Cancelar").assertIsDisplayed().assertIsEnabled().performClick()
            compose.onNodeWithText(confirm).assertDoesNotExist()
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
            simulator()
            compose.onNodeWithText("Começar a simulação").performScrollTo().performClick()
            val activeCalibration=hasText("Calibrar simulador") and isEnabled()
            compose.waitUntil(20000){exists(activeCalibration)}
            compose.onNode(activeCalibration).performScrollTo().assertIsEnabled()
            stopAndAcknowledge()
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
        compose.onNodeWithText("Efeitos").performScrollTo().performClick()
        compose.waitUntil(10000) { exists(hasText("Realidade aumentada") and hasClickAction()) }
        compose.onNode(hasText("Realidade aumentada") and hasClickAction()).performScrollTo().performClick()
        compose.waitUntil(10000) { exists(hasText("Escudo") and hasClickAction()) }
        compose.onNode(hasText("Escudo") and hasClickAction()).performScrollTo().performClick()
        val open = "Abrir a câmera"
        val close = "Fechar a câmera"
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
        compose.waitUntil(10000) { exists(hasText(open)) }
        compose.onNodeWithText(close).assertDoesNotExist()
        instrumentation.runOnMainSync { assertNull(findPreview(activity.window.decorView)) }
        // The isolated camera lab owns this emulator instance. Grant revocation is
        // left to emulator disposal because package revocation can kill this runner.
    }

    @Test fun unavailableEmbeddedMatterLeavesLocalTrainingUsable(){
        // Default APK intentionally lacks the native SDK. This is the real unavailable
        // path, not a claim that a physical hub was disconnected.
        assertFalse(NativeMatterSceneBridge.available())
        clickAccessible("Casa encantada");clickAccessible("Cenas mágicas")
        clickAccessible("Criar uma cena")
        showText("Controlador Matter")
        compose.onNodeWithText("Matter neste celular").assertDoesNotExist()
        backHome();simulator()
        compose.onNodeWithText("Começar a simulação").performScrollTo().performClick()
        compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
        notice("Calibração sintética válida")
        compose.onNodeWithText("Simular cima").performScrollTo().performClick()
        notice("reconhecido; LED virtual",substring=true)
        compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed().performClick()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
    }

    @Test fun simulatedWandCalibratesAndRendersGestureWithoutPhysicalPairing() {
        simulator()
        compose.onNodeWithText("Começar a simulação").performScrollTo().performClick()
        compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
        notice("Calibração sintética válida")
        compose.onNodeWithText("Simular cima").performScrollTo().performClick()
        notice("reconhecido; LED virtual",substring=true)
        compose.onNodeWithText("Testar toque incompleto").performScrollTo().performClick()
        notice("Gesto desconhecido ou abaixo da sensibilidade")
    }

    @Test fun virtualProtocolBoxAbsenceAndDisconnectKeepSimulationLocal() {
        simulator()
        fun tap(label:String)=compose.onNodeWithText(label).performScrollTo().performClick()
        fun shown(label:String)=notice(label)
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
        stopAndAcknowledge()
        tap("Laboratório de protocolo simulado")
        compose.onNodeWithText("Testar LED do protocolo virtual").assertIsNotEnabled()
        compose.onNodeWithText("LED do protocolo virtual confirmado").assertDoesNotExist()
    }

    @Test fun settingsPersistThroughActivityRecreationAndSimulationNeverRestoresSession() {
        val store=LocalPreferencesStore(compose.activity.applicationContext)
        val initial=runBlocking{store.read()}
        val target=initial.copy(sound=!initial.sound,reducedMotion=!initial.reducedMotion,
            sensitivity=Sensitivity.entries.first{it!=initial.sensitivity})
        fun openSettings()=settings()
        fun ready(label:String) {
            compose.waitUntil(20000){exists(hasTestTag("localPreferenceSound") and isEnabled())}
            if(exists(hasText(label) and hasAnyAncestor(isDialog())))notice(label)
        }
        fun saved(value:LocalPreferences){
            compose.waitUntil(20000){runBlocking{store.read()}==value}
            notice("Preferências salvas")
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
            backHome()
            simulator()
            compose.onNodeWithText("Começar a simulação").performScrollTo().performClick()
            compose.onNodeWithText("Calibrar simulador").performScrollTo().performClick()
            notice("Calibração sintética válida")
            compose.activityRule.scenario.recreate()
            compose.onNodeWithText("Calibrar simulador").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Simular cima").performScrollTo().assertIsNotEnabled()
            backHome()
            openSettings()
            ready("Preferências carregadas")
            checkControls(target)
        }finally{runBlocking{store.save(initial)}}
    }

    /** A new activity would end the connection of the wand. */
    @Test fun darkModeAndLetterSizeKeepTheSameScreenAndTheWand(){
        fun shell(command:String)=android.os.ParcelFileDescriptor.AutoCloseInputStream(
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command)).bufferedReader().use{it.readText().trim()}
        val first=compose.activity
        val scale=shell("settings get system font_scale")
        val night=shell("cmd uimode night").substringAfter(": ","auto")
        fun dark()=first.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK==android.content.res.Configuration.UI_MODE_NIGHT_YES
        try{
            val before=dark()
            shell("cmd uimode night "+if(before)"no" else "yes")
            compose.waitUntil(20000){dark()!=before}
            shell("settings put system font_scale 1.15")
            compose.waitUntil(20000){first.resources.configuration.fontScale==1.15f}
            compose.waitForIdle()
            compose.activityRule.scenario.onActivity{assertSame(first,it);assertFalse(it.isDestroyed)}
        }finally{
            shell("cmd uimode night "+night)
            shell(if(scale.toFloatOrNull()==null)"settings delete system font_scale" else "settings put system font_scale "+scale)
        }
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
            profile()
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
            // Opening the app again with the same profile keeps the marked hour.
            compose.activityRule.scenario.recreate()
            compose.waitUntil(20000){compose.onAllNodes(hasText("Ativo: "+firstName)).fetchSemanticsNodes().size==1}
            assertTrue(vault.configured())
            checkNotNull(vault.read(id)).secret.fill('\u0000')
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
            compose.waitUntil(15000){compose.onAllNodes(hasText("Ativo: "+name)).fetchSemanticsNodes().size==1 }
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
                store.save(initial.copy(sound=true,spellSound=true))
                db.dao().createProfile(ProfileRow(first,firstName,"LEFT"))
                db.dao().createProfile(ProfileRow(second,secondName,"RIGHT"))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(first,ProfilePracticePreferences(sound=false)))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(second,ProfilePracticePreferences(sound=true)))
            }
            compose.activityRule.scenario.recreate()
            profile()
            choose(firstName);backHome();practiceSettings();practiceLoaded()
            compose.onNodeWithText("Som ligado").performScrollTo().assertIsOff()
            backHome();simulator();audible(false)
            backHome();profile();choose(secondName);backHome();practiceSettings();practiceLoaded()
            compose.onNodeWithText("Som ligado").performScrollTo().assertIsOn()
            backHome();simulator();audible(true)
            backHome();practiceSettings()
            practiceLoaded()
            compose.onNodeWithText("Som ligado").performScrollTo().assertIsOn().performClick()
            compose.waitUntil(15000){runBlocking{db.dao().practicePreferences(second)?.sound==false}}
            noticeAfterPending("Preferências salvas.");backHome();simulator();audible(false)
            compose.activityRule.scenario.recreate()
            audible(false)
            backHome();profile()
            compose.waitUntil(20000){exists(hasText("Ativo: "+secondName))}
            backHome();practiceSettings()
            val restoredSound=hasText("Som ligado") and isEnabled()
            compose.waitUntil(20000){exists(restoredSound)}
            assertEquals(false,runBlocking{db.dao().practicePreferences(second)?.sound})
            compose.onNode(restoredSound).performScrollTo().assertIsOff().performClick()
            compose.waitUntil(15000){runBlocking{db.dao().practicePreferences(second)?.sound==true}}
            noticeAfterPending("Preferências salvas.");backHome();simulator();audible(true)
            backHome();settings()
            if(exists(hasText("Preferências carregadas") and hasAnyAncestor(isDialog())))notice("Preferências carregadas")
            compose.onNodeWithTag("localPreferenceSound").performScrollTo().assertIsOn().performClick()
            compose.waitUntil(15000){runBlocking{!store.read().sound}}
            noticeAfterPending("Preferências salvas");backHome();simulator()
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
        fun present(label:String)=runCatching{compose.onAllNodes(hasText(label)).fetchSemanticsNodes().isNotEmpty()}.getOrDefault(false)
        fun await(label:String,enabled:Boolean=false){
            val matcher=if(enabled) hasText(label) and isEnabled() else hasText(label)
            try{
                compose.waitUntil(20000){exists(matcher)}
            }catch(e:Throwable){
                val status=listOf("Ativo: "+nickname,"Carregando preferências do perfil.",
                    "Preferências incompatíveis; treino configurável indisponível.","Falha ao carregar perfil",
                    "Banco indisponível; dados preservados.","Preferências do perfil carregadas.")
                    .filter(::present)
                throw AssertionError("Controle esperado: "+label+"; estado do perfil: "+status.joinToString(),e)
            }
        }
        fun visible(label:String){
            await(label)
            showText(label)
        }
        fun click(label:String){
            await(label,enabled=true)
            clickAccessible(label)
        }
        fun noCredit(){assertEquals(0,runBlocking{db.dao().attempts(id)})}
        val selection=ActiveProfileSelection(ctx)
        val originalSelection=runBlocking{selection.restore(db)}
        try{
            runBlocking{
                store.save(previous.copy(sound=false,reducedMotion=true))
                db.dao().createProfile(ProfileRow(id,nickname,"LEFT"))
                db.dao().savePracticePreferences(ProfilePracticeRepository.row(id,ProfilePracticePreferences(sound=false)))
            }
            compose.activityRule.scenario.recreate()
            profileAccessible()
            selectAccessible(nickname,id,db)
            homeAccessible();practiceSettingsAccessible();practiceLoaded()
            showText("Som ligado")
                .assertHasClickAction().assertIsOff().assertHeightIsAtLeast(48.dp)
            homeAccessible();simulatorAccessible()
            revealCurrent(hasTestTag("localSpellRecording-lumos") and hasText("Ouvir gravação individual de Lumos"),"Gravação Lumos").assertIsDisplayed().assertIsNotEnabled()
            homeAccessible();clickAccessible("Ajustes");clickAccessible("Configurações");clickAccessible("Área do responsável");clickAccessible("Backup e restauração")
            visible("Cópia dos perfis")
            clickAccessible("Trazer de volta")
            showText("Escolher o arquivo").assertHasClickAction().assertHeightIsAtLeast(48.dp)
            clickAccessible("Livro de feitiços")
            val search=compose.onNodeWithTag("catalogueSearch")
            val heading=hasClickAction()
            fun spellHeading(name:String)=compose.onNode(heading.and(hasText(name)))
            fun shown(name:String){
                scrollGridTo(hasTestTag("catalogueLazyGrid"),heading.and(hasText(name)),name)
                revealCurrent(heading.and(hasText(name)),name).assertIsDisplayed()
            }
            fun searchFor(query:String){revealCurrent(hasTestTag("catalogueSearch"),"Pesquisa do catálogo").performTextReplacement(query)}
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
            visible("Não achei esse feitiço. Toque em Todos para ver o livro inteiro.")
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
            clickAccessible("Lumos")
            visible("Adicionar Lumos aos favoritos")
            click("Adicionar Lumos aos favoritos")
            compose.waitUntil(15000){runBlocking{db.dao().favorites(id)==listOf("lumos")}}
            clickAccessible("Voltar ao livro de feitiços")
            click("Favoritos do perfil")
            shown("Lumos");clickAccessible("Lumos")
            visible("Remover Lumos dos favoritos")
            revealCurrent(hasTestTag("catalogueExplanation-lumos") and hasText("Ouvir explicação de Lumos"),"Explicação de Lumos").assertIsDisplayed().assertIsNotEnabled()
            click("Praticar Lumos")
            visible("Desenhe Lumos")
            click("Alternativa por botões (sem reconhecimento)")
            click("Começar")
            click("Escolher baixo")
            noticeRevealed("Escolha diferente da etapa. Tente novamente.")
            noCredit()
            click("Escolher cima")
            noticeRevealed("Revisão por botões concluída. Nenhum reconhecimento de gesto nem efeito físico.")
            noCredit()
            compose.onNodeWithContentDescription("Parada de emergência").assertHasClickAction().performClick()
            noCredit()
        }finally{
            runBlocking{store.save(previous)}
            selection.save(originalSelection)
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id = ?",arrayOf(id))
        }
    }


    @Test fun compactEmergencyStopRemainsReachableOnHomeAndSecurityScreen() {
        val stop="Parada de emergência"
        compose.onNodeWithContentDescription(stop).assertIsDisplayed().assertHasClickAction().assertHeightIsAtLeast(48.dp)
        tapCurrent("Ajustes")
        tapCurrent("Configurações")
        tapCurrent("Segurança e volume")
        compose.onNodeWithContentDescription(stop).assertIsDisplayed().assertHasClickAction().performClick()
        compose.onNode(hasText("Parada de emergência") and hasAnyAncestor(isDialog())).assertIsDisplayed()
        notice("Sessões encerradas. Confira se os efeitos físicos cessaram.",critical=true)
    }

    @Test fun homeBookShortcutBringsCatalogueIntoViewWithEmergencyStopAvailable() {
        tapCurrent("Livro de feitiços");tapCurrent("Abrir o livro")
        compose.waitForIdle()
        val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
        compose.onNode(heading.and(hasText("Escolha um feitiço"))).assertIsDisplayed()
        compose.onNodeWithContentDescription("Parada de emergência").assertIsDisplayed().assertHasClickAction()
    }

    @Test fun returningHomeStopsSimulationAndKeepsEmergencyStopReachable() {
        val school = "Simulador e calibração"
        val stop = "Parada de emergência"
        fun openSchool() = simulatorAccessible()
        fun assertHeading(title: String) {
            val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
            val node=compose.onNode(heading.and(hasText(title)))
            if(!runCatching{node.assertIsDisplayed();true}.getOrDefault(false))node.performScrollTo().assertIsDisplayed()
        }

        assertHeading("O castelo")
        openSchool()
        assertHeading(school)
        compose.onNodeWithText("Começar a simulação").performScrollTo().assertIsDisplayed().performClick()
        compose.waitUntil(5000) {
            compose.onAllNodes(hasText("Sessão simulada iniciada")).fetchSemanticsNodes().isNotEmpty()
        }
        notice("Sessão simulada iniciada")
        compose.onNodeWithContentDescription(stop).assertIsDisplayed()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        homeAccessible()

        assertHeading("O castelo")
        openSchool()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
        compose.onNodeWithText("Começar a simulação").performScrollTo().performClick()
        stopAndAcknowledge()
        compose.onNodeWithText("Calibrar simulador").assertIsNotEnabled()
    }
}

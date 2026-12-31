package br.com.mundomagia.app

import android.bluetooth.BluetoothManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.security.MessageDigest
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeNotNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Follows the guides of the house, the televisions and the wand on the real screens, without any real device. */
@RunWith(AndroidJUnit4::class)
class HomeGuidesTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val journey = GestureGameJourneySupport(compose)
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val epoch = mutableIntStateOf(authority.generation())
    private val scenes = context.getSharedPreferences("residential_scene_defs", Context.MODE_PRIVATE)
    private val rooms = context.getSharedPreferences("virtual_scenes_v1", Context.MODE_PRIVATE)
    private var hadScenes: Set<String>? = null
    private var hadRooms: Set<String>? = null

    @Before fun prepare() {
        hadScenes = scenes.getStringSet("definitions", null)?.toSet(); hadRooms = rooms.getStringSet("scenes", null)?.toSet()
        scenes.edit().remove("definitions").commit(); rooms.edit().putStringSet("scenes", emptySet()).commit()
    }

    @After fun forget() {
        authority.revokeAll()
        scenes.edit().apply { hadScenes?.let { putStringSet("definitions", it) } ?: remove("definitions") }.commit()
        rooms.edit().apply { hadRooms?.let { putStringSet("scenes", it) } ?: remove("scenes") }.commit()
    }

    private fun stop() { epoch.intValue = authority.revokeAll() }
    private fun show(content: @Composable () -> Unit) = compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } } }
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun wait(m: SemanticsMatcher) = compose.waitUntil(20_000) { exists(m) }
    private fun tap(m: SemanticsMatcher) { wait(m and hasClickAction()); compose.onNode(m and hasClickAction()).performScrollTo().performClick() }
    /** The question opens in its own window, which does not scroll. */
    private fun answer(text: String) { wait(hasText(text) and hasClickAction()); compose.onNode(hasText(text) and hasClickAction()).performClick() }
    private fun type(label: String, text: String) { compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text) }
    private fun hasState(value: String) = SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, value)

    @Test fun touchingTheRoomChangesItAndItCanComeBackOrBeKept() {
        show { VirtualHomePanel(::stop, authority, epoch.intValue) }
        val lamp = hasContentDescription("Lâmpada"); val tv = hasContentDescription("Televisão")
        compose.onNode(lamp).assert(hasState("Apagada"))
        tap(lamp); wait(lamp and hasState("Acesa"))
        compose.onNodeWithText("Força da luz: 80%").assertExists()
        tap(tv); wait(tv and hasState("Ligada"))
        compose.onNode(lamp).assert(hasState("Acesa"))
        journey.click("Voltar como estava")
        wait(tv and hasState("Desligada"))
        journey.click("Guardar"); journey.acknowledge("Quarto guardado!")
        assertEquals(1, rooms.getStringSet("scenes", emptySet())!!.size)
        tap(lamp); wait(lamp and hasState("Apagada"))
        tap(hasText("Meu quarto") and !hasSetTextAction())
        wait(lamp and hasState("Acesa"))
        tap(hasContentDescription("Apagar Meu quarto")); wait(hasText("Tem certeza?")); answer("Não")
        assertEquals(1, rooms.getStringSet("scenes", null)!!.size)
        tap(hasContentDescription("Apagar Meu quarto")); answer("Sim, apagar"); journey.acknowledge("Quarto apagado.")
        assertEquals(0, rooms.getStringSet("scenes", null)!!.size)
    }

    @Test fun oneQuestionLeadsToEveryKindOfLamp() {
        var asked = false
        show { LampPanel(null, epoch.intValue, ::stop, authority) { asked = true } }
        val back = "Escolher outra lâmpada"
        wait(hasText("Qual lâmpada você tem?"))
        tap(hasText("Está no Google Home")); wait(hasText("Este aplicativo veio sem o Google Home.")); journey.click(back)
        tap(hasText("É nova, na caixa")); wait(hasText("Juntar a lâmpada"))
        // Nothing starts before the adult's consent.
        compose.onNode(hasText("Juntar a lâmpada") and hasClickAction()).assertIsNotEnabled()
        journey.click(back)
        tap(hasText("É Philips Hue")); journey.click("Ir para Cenas mágicas"); assertTrue(asked); journey.click(back)
        for (name in listOf("Home Assistant", "Controlador Matter", "Matter neste celular")) {
            tap(hasText("É de outro jeito", substring = false) or hasText(name))
            if (exists(hasText("Como ela está ligada?"))) tap(hasText(name))
            wait(hasText(back)); journey.click(back)
            wait(hasText("Como ela está ligada?"))
        }
    }

    @Test fun aSceneIsBuiltStepByStepAndErasedOnlyAfterTheQuestion() {
        show { ResidentialScenePanel(authority, epoch.intValue, ::stop) }
        journey.click("Criar uma cena")
        wait(hasText("Passo 1 de 5")); tap(hasText("Home Assistant"))
        wait(hasText("Passo 2 de 5"))
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
        type("Endereço (https)", "https://192.168.1.8"); type("Nome do aparelho", "light.sala")
        journey.click("Juntar à cena"); journey.click("Continuar")
        wait(hasText("Passo 3 de 5")); compose.onAllNodesWithText("Uma hora depois").onFirst().performScrollTo().performClick()
        journey.click("Continuar"); wait(hasText("Passo 4 de 5"))
        // A scene that lights a lamp only offers the spells that light it.
        wait(hasText("Lumos", substring = true)); assertFalse(exists(hasText("Nox", substring = true)))
        journey.click("Continuar")
        wait(hasText(HomeSentences.scene(listOf(ResidentialStep("light.sala", true)), null, "09:00", "22:00")))
        type("Nome da cena", "Hora do conto")
        compose.waitUntil(20_000) { !exists(hasText("Não dá para mudar a cena agora.")) }
        assertFalse(exists(hasText("PIN", substring = true)))
        journey.click("Guardar a cena")
        journey.acknowledge("Cena guardada! Se havia um horário marcado, ele foi cancelado.")
        val kept = ResidentialSceneStorage.decode(scenes.getStringSet("definitions", null)!!.single())
        assertEquals("Hora do conto", kept.name); assertEquals(540, kept.window.startMinute)
        assertEquals(listOf(ResidentialStep("light.sala", true)), kept.steps)
        journey.click("Ver todas as cenas")
        wait(hasText("Criar uma cena")); tap(hasText("Hora do conto"))
        journey.click("Apagar esta cena"); wait(hasText("Tem certeza?")); answer("Não")
        assertEquals(1, scenes.getStringSet("definitions", null)!!.size)
        journey.click("Apagar esta cena"); answer("Sim, apagar")
        journey.acknowledge("Cena apagada. Se havia um horário marcado, ele foi cancelado.")
        assertTrue(scenes.getStringSet("definitions", null).isNullOrEmpty())
    }

    @Test fun everyEndOfAMarkedHourIsSaidInPlainWords() {
        val records = listOf("Última ocorrência: estado confirmado.", "Ocorrência não confirmada; programação revogada, sem repetição.",
            "Falha; programação revogada, sem repetição.", "Autorização expirada ou relógio/reinício detectado.",
            "Cena ausente ou inválida; programação revogada.", "Programação inválida; autorização removida.")
        for (record in records) {
            val said = scheduleWords(record)
            assertNotEquals(record, said)
            assertFalse(said, said.contains("programação") || said.contains("Ocorrência") || said.contains("autorização"))
        }
    }

    @Test fun anHourIsMarkedInStepsAndStillAsksAnAdult() {
        val scene = ResidentialScene("Luz da noite", SceneProvider.HA, "https://192.168.1.8", listOf(ResidentialStep("light.quarto", true)), SceneWindow(0, 1439, "UTC"))
        assertTrue(scenes.edit().putStringSet("definitions", setOf(ResidentialSceneStorage.encode(scene))).commit())
        show { LightingSchedulePanel(authority, epoch.intValue, ::stop) {} }
        wait(hasText("Luz da noite"))
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
        tap(hasText("Luz da noite")); journey.click("Continuar")
        journey.click("Uma hora depois"); journey.click("5 minutos depois"); journey.click("Continuar")
        for (day in listOf("Sábado", "Domingo")) tap(hasText(day))
        journey.click("Continuar")
        wait(hasText(HomeSentences.schedule(scene.steps.single(), "20:05", setOf(1, 2, 3, 4, 5))))
        journey.click("Marcar o horário")
        wait(hasText("Um adulto confirma"))
        assertFalse(LightingScheduleVault(context).configured())
    }

    @Test fun aTelevisionOnlyOpensItsControlsAfterAddressAndCertificate() {
        val held = HeldCertificate.Builder().commonName("TV fixture").rsa2048().build()
        val code = MessageDigest.getInstance("SHA-256").digest(held.certificate.encoded).joinToString("") { "%02x".format(it.toInt() and 255) }
        val shown = mutableStateOf("lg")
        show { when (shown.value) {
            "lg" -> LgWakePanel(epoch.intValue, ::stop, authority)
            "atv" -> AtvNativePanel(epoch.intValue, ::stop, authority, "192.168.1.21")
            else -> NativeTvProbePanel(epoch.intValue, ::stop, authority, address = "192.168.1.21")
        } }
        wait(hasText("Passo 1 de 3"))
        compose.onNodeWithText("Continuar").assertIsNotEnabled()
        // Only an address of the house is accepted.
        type("Número da TV", "8.8.8.8"); compose.onNodeWithText("Continuar").assertIsNotEnabled()
        compose.onNode(hasSetTextAction()).performTextReplacement("192.168.1.20")
        for ((which, action) in listOf("lg" to "Desligar a TV", "atv" to "Ver se está ligada", "samsung" to "Ver se está ligada")) {
            compose.runOnIdle { shown.value = which }
            wait(hasText("Passo 1 de 3")); journey.click("Continuar"); wait(hasText("Passo 2 de 3"))
            type("Código SHA-256 conferido", "0".repeat(64)); type("Certificado da TV (PEM)", held.certificatePem())
            wait(hasText("Ainda não combinou. Confira os dois."))
            compose.onNode(hasSetTextAction() and hasText("0".repeat(64))).performTextReplacement(code)
            wait(hasText("Combinou! É a nossa TV."))
            journey.click("Continuar"); wait(hasText("Passo 3 de 3"))
            // Commands wait for the adult to mark the consent; only looking at a Samsung is free.
            compose.onNode(hasText(action) and hasClickAction()).run { if (which == "samsung") assertIsEnabled() else assertIsNotEnabled() }
        }
    }

    @Test fun announcedTelevisionsAreRecognizedByBrandOnlyInsideTheHouse() {
        val ip = "192.168.1.30"
        assertEquals(FoundTv(NativeTvBrand.ANDROID_TV, "Sala", ip), TvFinder.identify(TvFinder.GOOGLE, "Sala", null, ip))
        assertEquals(NativeTvBrand.SAMSUNG, TvFinder.identify(TvFinder.SAMSUNG, "Quarto", null, ip)?.brand)
        assertEquals(NativeTvBrand.LG_WEBOS, TvFinder.identify(TvFinder.AIRPLAY, "webOS", "LG Electronics", ip)?.brand)
        assertEquals("TV Samsung", TvFinder.identify(TvFinder.AIRPLAY, " \n", "Samsung", ip)?.name)
        assertNull("Uma caixa de som não é uma TV", TvFinder.identify(TvFinder.AIRPLAY, "Som", null, ip))
        assertNull(TvFinder.identify(TvFinder.GOOGLE, "Fora", null, "8.8.8.8"))
    }

    @Test fun choosingTheBrandOpensItsGuideWithoutSearching() {
        var chosen: Pair<NativeTvBrand, String>? = null
        show { TvFinderPanel(epoch.intValue, ::stop, authority) { brand, ip -> chosen = brand to ip } }
        tap(hasText("TV LG"))
        compose.runOnIdle { assertEquals(NativeTvBrand.LG_WEBOS to "", chosen) }
    }

    @Test fun theHouseLightNeverSaysMoreThanTheReading() {
        assertEquals(HomeHealth.RED, ResidentialDiagnostic.health(null))
        val now = mutableStateOf<HomeHealth?>(null)
        show { HealthLight(now.value) }
        for ((health, words) in listOf(HomeHealth.GREEN to "Verde", HomeHealth.YELLOW to "Amarelo", HomeHealth.RED to "Vermelho")) {
            compose.runOnIdle { now.value = health }
            wait(hasText(words, substring = true))
        }
    }

    @Test fun yourWandComesFirstAndUnnamedDevicesStayFolded() {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        assumeNotNull(adapter)
        fun device(n: Int, name: String?) = BleLab.Peripheral(adapter!!.getRemoteDevice("02:00:00:00:00:0$n"), name, -60)
        val wand = device(3, "MCW-1234")
        var chosen: BleLab.Peripheral? = null
        show { NearbyDevicesList(listOf(device(1, null), device(2, "Fone"), wand, device(4, "MCB-1")), true) { chosen = it } }
        compose.onNodeWithText("Sua caixa").assertExists()
        compose.onNodeWithText("Aparelho sem nome").assertDoesNotExist()
        journey.click("Outros aparelhos: 2")
        compose.onNodeWithText("Fone").assertExists(); compose.onNodeWithText("Aparelho sem nome").assertExists()
        tap(hasText("Sua varinha"))
        compose.runOnIdle { assertSame(wand, chosen) }
    }
}

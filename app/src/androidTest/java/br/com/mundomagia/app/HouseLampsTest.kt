package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import javax.net.ssl.SSLServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.awaitCancellation
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The easy ways of the lamps: the key once, one tap to choose, one tap to light. */
@RunWith(AndroidJUnit4::class)
class HouseLampsTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val profile = "casa-de-teste"
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime).apply { bindProfile(profile) }
    private val epoch = mutableIntStateOf(authority.generation())
    private val asked = AtomicInteger()

    @After fun forget() { authority.revokeAll(); LampBook(context, profile).save(null) }
    private fun show(content: @Composable () -> Unit) = compose.setContent {
        CompositionLocalProvider(LocalDeviceOwner provides DeviceOwner { asked.incrementAndGet(); DeviceOwnerAnswer.CONFIRMED }) { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { content() } } }
    }
    private fun stop() { epoch.intValue = authority.revokeAll() }
    private fun wait(text: String) = compose.waitUntil(30_000) { compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { compose.waitUntil(30_000) { compose.onAllNodes(hasText(text) and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick() }
    /** Reads a notice and closes it, as a person does: the next one waits for that. */
    private fun read(notice: String) {
        wait(notice); compose.onNode(hasClickAction() and (hasText("Entendi") or hasText("OK") or hasText("Fechar"))).performClick()
        compose.waitUntil(30_000) { compose.onAllNodesWithText(notice, substring = true).fetchSemanticsNodes().isEmpty() }
    }
    private fun answer(text: String) { wait(text); compose.onNode(hasText(text) and hasClickAction()).performClick() }

    @Test fun onlyLampsAreOfferedAndTheListBelongsToOneProfile() {
        val lamps = HouseLamp.fromStates("""[{"entity_id":"light.sala","attributes":{"friendly_name":"Sala"}},{"entity_id":"switch.portao"},{"entity_id":"light.quarto_azul","attributes":{}},{"entity_id":"light.X/../y"},{"entity_id":"light.sala"}]""")
        assertEquals(listOf(HouseLamp("light.quarto_azul", "quarto azul"), HouseLamp("light.sala", "Sala")), lamps)
        val book = LampBook(context, profile)
        assertTrue(book.save(LampHouse("https://192.168.1.9:8123", lamps))); assertEquals(lamps, book.read()?.lamps)
        assertNull(LampBook(context, "outro").read())
        assertTrue(book.save(LampHouse("https://8.8.8.8", lamps))); assertNull("Only an address of the house opens", book.read())
    }

    @Test fun aHouseWithoutALockIsShownButNeverReceivesTheKey() {
        assertEquals("https://192.168.1.9:8123", FoundHouse.identify("Casa", listOf("https://192.168.1.9:8123"), "192.168.1.9", 8123).base)
        assertEquals("https://192.168.1.9:8123", FoundHouse.identify("Casa", listOf("https://casa.example.org"), "192.168.1.9", 8123).base)
        assertNull(FoundHouse.identify("Casa", listOf("http://192.168.1.9:8123", null), "192.168.1.9", 8123).base)
        assertNull(FoundHouse.identify("Casa", emptyList(), "192.168.1.9", 8123).base)
        assertEquals("Casa", FoundHouse.identify(" \n", emptyList(), null, 1).name)
    }

    @Test fun theKeyIsPastedOnceAndThenALampIsOneTap() {
        val local = checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress })
        val held = HeldCertificate.Builder().commonName("Casa").addSubjectAlternativeName(checkNotNull(local.hostAddress)).rsa2048().build()
        val server = HandshakeCertificates.Builder().heldCertificate(held).build().sslContext().serverSocketFactory.createServerSocket(0, 8, local) as SSLServerSocket
        val state = AtomicReference("off"); val heard = CopyOnWriteArrayList<String>()
        val worker = thread {
            while (!server.isClosed) try {
                server.accept().use { socket ->
                    val input = socket.getInputStream().bufferedReader(Charsets.ISO_8859_1); val first = input.readLine() ?: return@use
                    var size = 0; var key = false
                    while (true) { val line = input.readLine().orEmpty(); if (line.isEmpty()) break; if (line.startsWith("Content-Length:", true)) size = line.substringAfter(':').trim().toInt(); if (line == "Authorization: Bearer chave-de-teste") key = true }
                    repeat(size) { input.read() }
                    heard += first.substringBeforeLast(' ')
                    if ("turn_on" in first) state.set("on")
                    val sala = """{"entity_id":"light.sala","state":"${state.get()}","attributes":{"friendly_name":"Sala"}}"""
                    val body = when { first.startsWith("POST") -> "[]"; first.startsWith("GET /api/states/light.sala ") -> sala; else -> """[$sala,{"entity_id":"light.cozinha","state":"off","attributes":{"friendly_name":"Cozinha"}},{"entity_id":"lock.porta","state":"locked"}]""" }
                    socket.getOutputStream().write("HTTP/1.1 ${if (key) "200 OK" else "401 Unauthorized"}\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()); socket.getOutputStream().flush()
                }
            } catch (_: Exception) { }
        }
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(held.certificate).build()
        try {
            show { HouseLampsPanel(epoch.intValue, ::stop, authority, tls) }
            compose.onNode(hasText("Endereço da casa (https)") and hasSetTextAction()).performScrollTo().performTextInput("https://${local.hostAddress}:${server.localPort}")
            val key = compose.onNode(hasText("Cole a chave da casa") and hasSetTextAction()); key.performScrollTo().performTextInput("errada")
            tap("Mostrar as lâmpadas"); read("A casa não aceitou")
            key.performTextClearance(); key.performTextInput("chave-de-teste"); tap("Mostrar as lâmpadas"); read("Achei 2 lâmpadas"); wait("Quais lâmpadas?")
            compose.onNodeWithText("porta", substring = true).assertDoesNotExist()
            tap("Cozinha"); tap("Usar estas lâmpadas"); read("Pronto! Agora é só tocar"); wait("As luzes da casa")
            assertEquals(1, asked.get()); assertEquals(listOf("light.sala"), LampBook(context, profile).read()?.lamps?.map { it.entity })
            for (name in listOf("known_lamps", "ha_credentials_private_v1")) assertFalse(context.getSharedPreferences(name, Context.MODE_PRIVATE).all.values.any { "chave-de-teste" in it.toString() })
            heard.clear(); tap("Sala"); answer("Deixar como está"); assertTrue(heard.isEmpty())
            tap("Sala"); answer("Acender"); read("Sala acendeu!")
            assertEquals(1, heard.count { it == "POST /api/services/light/turn_on" }); assertEquals("No fingerprint to light a lamp", 1, asked.get())
            tap("Ajustes da casa  +"); tap("Esquecer a casa"); answer("Sim, esquecer"); read("Esqueci a casa"); wait("Procurar minha casa")
            assertEquals(2, asked.get()); assertNull(LampBook(context, profile).read())
        } finally { server.close(); worker.join(5_000) }
    }

    @Test fun googleAsksPermissionOnlyWhenMissingAndEachOrderIsConfirmed() {
        var allowed = false; var requests = 0; var on = false; val sent = CopyOnWriteArrayList<NativeLightCommand>()
        val google = object : NativeHomeLightAccess {
            override suspend fun requestAccess(): Boolean { requests++; allowed = true; return true }
            override suspend fun discover() = if (allowed) listOf(NativeHomeLight("1", "Abajur")) else emptyList()
            override suspend fun read(id: String) = NativeLightState(on, 100, true)
            override suspend fun send(id: String, command: NativeLightCommand, level: Int?): Boolean { sent += command; on = command != NativeLightCommand.OFF; return true }
        }
        show { NativeHomeLightPanel(google, epoch.intValue, ::stop, authority) }
        tap("Mostrar minhas lâmpadas"); read("Toque em uma lâmpada"); wait("Abajur"); assertEquals(1, requests)
        tap("Procurar de novo"); read("Toque em uma lâmpada"); wait("Abajur"); assertEquals(1, requests)
        tap("Abajur"); answer("Deixar como está"); assertTrue(sent.isEmpty())
        tap("Abajur"); answer("Acender"); wait("Abajur está acesa!"); assertEquals(listOf(NativeLightCommand.ON), sent.toList())
    }

    /** The Google screen covers this one: the stop is right, and the lamps appear on the way back without a second question. */
    @Test fun comingBackFromGoogleShowsTheLampsWithoutAskingAgain() {
        var allowed = false; var requests = 0
        val google = object : NativeHomeLightAccess {
            override suspend fun requestAccess(): Boolean { requests++; awaitCancellation() }
            override suspend fun discover() = if (allowed) listOf(NativeHomeLight("1", "Abajur")) else emptyList()
            override suspend fun read(id: String) = NativeLightState(false, 100, true)
            override suspend fun send(id: String, command: NativeLightCommand, level: Int?) = true
        }
        val phone = object : LifecycleOwner { override val lifecycle = LifecycleRegistry(this) }
        fun move(to: Lifecycle.State) = compose.runOnUiThread { phone.lifecycle.currentState = to }
        move(Lifecycle.State.RESUMED)
        show { CompositionLocalProvider(LocalLifecycleOwner provides phone) { NativeHomeLightPanel(google, epoch.intValue, ::stop, authority) } }
        for (permitted in listOf(false, true)) {
            tap("Mostrar minhas lâmpadas"); wait("O Google vai perguntar")
            move(Lifecycle.State.CREATED); compose.runOnUiThread { stop() }; compose.waitForIdle(); allowed = permitted; move(Lifecycle.State.RESUMED)
            read(if (permitted) "Toque em uma lâmpada" else "Não achei lâmpadas")
        }
        wait("Abajur"); assertEquals(2, requests)
    }

    @Test fun aStopBetweenStepsEndsTheWholeRequest() {
        val steps = RequestSteps(authority)
        repeat(2) { steps.finish(checkNotNull(steps.issue(ProtectedScope.GOOGLE_HOME_DISCOVER, "lamps"))) }
        val last = checkNotNull(steps.issue(ProtectedScope.GOOGLE_HOME_DISCOVER, "lamps"))
        authority.revokeAll(); steps.finish(last)
        assertNull(steps.issue(ProtectedScope.GOOGLE_HOME_DISCOVER, "lamps"))
        assertNotNull(RequestSteps(authority).issue(ProtectedScope.GOOGLE_HOME_DISCOVER, "lamps"))
    }
}

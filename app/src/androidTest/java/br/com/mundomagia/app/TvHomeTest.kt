package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import java.io.EOFException
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import kotlin.concurrent.thread
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The whole way of a television, from the number to the power button, against televisions made for the test. */
@RunWith(AndroidJUnit4::class)
class TvHomeTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("known_tvs", Context.MODE_PRIVATE)
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val epoch = mutableIntStateOf(authority.generation())
    private var had: String? = null
    private val local: InetAddress = checkNotNull(NetworkInterface.getNetworkInterfaces().toList().flatMap { it.inetAddresses.toList() }
        .filterIsInstance<Inet4Address>().firstOrNull { it.isSiteLocalAddress && !it.isLoopbackAddress })
    private val ip = checkNotNull(local.hostAddress)

    @Before fun prepare() { had = prefs.getString("list", null); prefs.edit().remove("list").commit() }
    @After fun restore() {
        authority.revokeAll()
        TvBook(context).all().forEach { tv -> tv.target?.let { TvCredentialVault(context).revoke(it, true) } }
        prefs.edit().apply { had?.let { putString("list", it) } ?: remove("list") }.commit()
    }

    private fun identity(name: String) = HeldCertificate.Builder().commonName(name).rsa2048().build()
    private fun print(held: HeldCertificate) = MessageDigest.getInstance("SHA-256").digest(held.certificate.encoded).joinToString("") { "%02x".format(it.toInt() and 255) }
    private fun known(brand: NativeTvBrand, address: String, held: HeldCertificate) = KnownTv(brand, "Sala", address, print(held), held.certificatePem())

    /** A television: [talk] runs for each connection that trusts it. */
    private inner class FakeTv(brand: NativeTvBrand, held: HeldCertificate, private val talk: (SSLSocket, String) -> Unit) : AutoCloseable {
        val refused = java.util.concurrent.atomic.AtomicInteger()
        private val server = HandshakeCertificates.Builder().heldCertificate(held).build().sslContext().serverSocketFactory.createServerSocket(brand.port, 4, local) as SSLServerSocket
        private val worker = thread {
            while (!server.isClosed) {
                val socket = try { server.accept() as SSLSocket } catch (_: Exception) { break }
                try { socket.use { it.soTimeout = 10_000; it.startHandshake(); talk(it, headers(it.inputStream)) } } catch (_: Exception) { refused.incrementAndGet() }
            }
        }
        override fun close() { server.close(); worker.join(12_000) }
    }

    @Test fun theListKeepsOnlyTelevisionsOfTheHouseAndOnePerAddress() {
        val book = TvBook(context); val first = identity("a"); val second = identity("b")
        assertTrue(book.save(known(NativeTvBrand.LG_WEBOS, "192.168.1.20", first).copy(name = " Sala\n", macs = listOf("02:00:00:00:00:01"))))
        assertEquals("Sala", book.all().single().name); assertEquals(listOf("02:00:00:00:00:01"), book.all().single().macs)
        // A certificate that is not the one of the fingerprint, or an address outside the house, is not kept.
        assertFalse(book.save(known(NativeTvBrand.LG_WEBOS, "192.168.1.21", first).copy(certificate = second.certificatePem())))
        assertFalse(book.save(known(NativeTvBrand.LG_WEBOS, "8.8.8.8", first)))
        // The same television in a new address, then another one in that address.
        assertTrue(book.save(known(NativeTvBrand.LG_WEBOS, "192.168.1.30", first))); assertEquals("192.168.1.30", book.all().single().ip)
        assertTrue(book.save(known(NativeTvBrand.LG_WEBOS, "192.168.1.30", second))); assertEquals(print(second), book.all().single().fingerprint)
        assertTrue(book.forget(book.all().single())); assertTrue(book.all().isEmpty())
        prefs.edit().putString("list", "quebrado").commit(); assertTrue(book.all().isEmpty())
    }

    @Test fun theFirstMeetingReadsTheIdentityAndSendsNothing() {
        val held = identity("TV"); val heard = CopyOnWriteArrayList<String>()
        FakeTv(NativeTvBrand.SAMSUNG, held) { _, text -> heard += text }.use { tv ->
            val seen = checkNotNull(TvFirstMeeting.read(NativeTvBrand.SAMSUNG, ip) { true })
            assertEquals(print(held), seen.fingerprint)
            assertNotNull(PinnedTvTrust.parse(checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG, ip, seen.fingerprint)), seen.certificate))
            assertNull(TvFirstMeeting.read(NativeTvBrand.SAMSUNG, ip) { false }); assertNull(TvFirstMeeting.read(NativeTvBrand.SAMSUNG, "8.8.8.8") { true })
            compose.waitUntil(10_000) { tv.refused.get() == 1 }
        }
        assertTrue("Nothing is said before the identity is kept: $heard", heard.isEmpty())
    }

    @Test fun aSamsungGivesItsKeyOnceAndOnlyTurnsOffWhenItSaysItIsOn() {
        val held = identity("Samsung"); val target = checkNotNull(known(NativeTvBrand.SAMSUNG, ip, held).target)
        val trust = PinnedTvTrust(target, held.certificate); val keys = CopyOnWriteArrayList<String>(); val power = java.util.concurrent.atomic.AtomicReference("on")
        val name = Base64.getEncoder().encodeToString("Mundo Magia BR".toByteArray())
        FakeTv(NativeTvBrand.SAMSUNG, held) { socket, text ->
            if (text.startsWith("GET /api/v2/ ")) {
                val body = """{"device":{"type":"Samsung SmartTV","PowerState":"${power.get()}","wifiMac":"02:00:00:00:00:02"}}"""
                socket.outputStream.write("HTTP/1.1 200 OK\r\nContent-Length: ${body.length}\r\nConnection: close\r\n\r\n$body".toByteArray()); socket.outputStream.flush()
            } else {
                upgrade(socket, text); keys += if ("token=123" in text) "com chave" else "sem chave"
                write(socket, """{"event":"ms.channel.connect","data":{"id":"a","token":"123","clients":[{"id":"a","attributes":{"name":"$name"}}]}}""")
                runCatching { read(socket.inputStream) }.getOrNull()?.let { keys += JSONObject(it).getJSONObject("params").getString("DataOfCmd"); power.set("standby") }
            }
        }.use {
            val watch = { _: () -> Unit -> AutoCloseable { } }
            assertEquals("123", SamsungRemote.pair(target, trust, { true }, { it() }, watch)?.concatToString())
            assertEquals(listOf("02:00:00:00:00:02"), SamsungRemote.device(target, trust) { true }?.let(SamsungRemote::addresses))
            assertEquals(SamsungCommandResult.OFF_REPORTED, SamsungRemote.off(target, trust, "123".toCharArray(), true, { true }, { it() }, watch))
            // The key works both ways, so a television that is off gets nothing.
            assertEquals(SamsungCommandResult.NOT_SENT, SamsungRemote.off(target, trust, "123".toCharArray(), true, { true }, { it() }, watch))
            assertEquals(listOf("sem chave", "com chave", "KEY_POWER"), keys.toList())
        }
    }

    @Test fun anLgIsMetAcceptedTurnedOffAndBlockedWhenItsIdentityChanges() {
        val held = identity("LG"); val orders = CopyOnWriteArrayList<String>()
        fun lg(one: HeldCertificate) = FakeTv(NativeTvBrand.LG_WEBOS, one) { socket, text ->
            upgrade(socket, text)
            while (true) {
                val order = JSONObject(read(socket.inputStream)); orders += order.getString("id")
                write(socket, when (order.getString("id")) {
                    "register_0" -> { order.getJSONObject("payload").optString("client-key").ifBlank { null }?.let { orders += it }; """{"id":"register_0","type":"registered","payload":{"client-key":"chave-da-tv"}}""" }
                    "state_1" -> """{"id":"state_1","type":"response","payload":{"returnValue":true,"state":"Active"}}"""
                    "net_3" -> """{"id":"net_3","type":"response","payload":{"returnValue":true,"wifiInfo":{"macAddress":"02:00:00:00:00:03"},"wiredInfo":{"macAddress":"nada"}}}"""
                    else -> """{"id":"${order.getString("id")}","type":"response","payload":{"returnValue":true}}"""
                })
            }
        }
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { TvHomePanel(epoch.intValue, { epoch.intValue = authority.revokeAll() }, authority) } } }
        lg(held).use {
            tap("Escrever o número da TV  +"); tap("TV LG")
            val number = compose.onNode(hasText("Número da TV") and hasSetTextAction())
            number.performScrollTo().performTextInput("8.8.8.8"); compose.onNodeWithText("Usar este número").assertIsNotEnabled()
            compose.onNode(hasSetTextAction()).performTextReplacement(ip); tap("Usar este número")
            wait("Esta é a TV da nossa casa?"); tap("Sim, conectar")
            read("Pronto! A TV agora é nossa amiga."); wait("Desligar a TV")
            assertEquals(listOf("register_0", "state_1", "net_3"), orders.toList()); orders.clear()
            assertEquals(listOf("02:00:00:00:00:03"), TvBook(context).all().single().macs)
            assertFalse("The key never stays in the list", prefs.getString("list", "").orEmpty().contains("chave-da-tv"))
            tap("Desligar a TV"); wait("Tem certeza?"); answer("Não"); assertTrue(orders.isEmpty())
            tap("Desligar a TV"); wait("Tem certeza?"); answer("Sim, desligar"); read("A TV aceitou. Olhe se ela desligou.")
            assertEquals(listOf("register_0", "chave-da-tv", "state_1", "off_2"), orders.toList()); orders.clear()
        }
        lg(identity("Impostora")).use {
            tap("Ver se está ligada"); read("esta TV não é a mesma de antes")
            assertTrue("Nothing goes to another device: $orders", orders.isEmpty())
        }
        tap("Ajustes de TV LG  +"); tap("Esquecer esta TV"); wait("Tem certeza?"); answer("Sim, esquecer"); read("Esqueci esta TV."); wait("Procurar minha TV")
        assertTrue(TvBook(context).all().isEmpty())
    }

    private fun shown(text: String) = compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()
    /** A wait that ends badly tells what was on the screen instead. */
    private fun wait(text: String) = try { compose.waitUntil(30_000) { shown(text) } } catch (late: ComposeTimeoutException) {
        val screen = compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text)).fetchSemanticsNodes().flatMap { it.config[SemanticsProperties.Text] }.map { it.text }
        throw AssertionError("Expected \"$text\" on $screen", late)
    }
    private fun tap(text: String) { wait(text); compose.waitUntil(30_000) { compose.onAllNodes(hasText(text) and hasClickAction() and isEnabled()).fetchSemanticsNodes().isNotEmpty() }; compose.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick() }
    /** Reads a notice and closes it, as a person does: the next one waits for that. */
    private fun read(notice: String) { wait(notice); answer("Entendi"); compose.waitUntil(30_000) { !shown(notice) } }
    private fun answer(text: String) = compose.onNode(hasText(text) and hasClickAction()).performClick()

    private fun headers(input: InputStream) = buildString { while (!endsWith("\r\n\r\n")) { check(length < 16_384); append(input.read().also { if (it < 0) throw EOFException() }.toChar()) } }
    private fun upgrade(socket: SSLSocket, text: String) {
        val key = text.lines().first { it.startsWith("Sec-WebSocket-Key:", true) }.substringAfter(':').trim()
        val accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").toByteArray()))
        socket.outputStream.write("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: $accept\r\n\r\n".toByteArray()); socket.outputStream.flush()
    }
    private fun read(input: InputStream): String {
        fun next() = input.read().also { if (it < 0) throw EOFException() }
        if (next() and 15 != 1) throw EOFException()
        val size = (next() and 127).let { if (it == 126) (next() shl 8) or next() else it }
        val mask = ByteArray(4) { next().toByte() }
        return ByteArray(size) { i -> (next() xor (mask[i % 4].toInt() and 255)).toByte() }.decodeToString()
    }
    private fun write(socket: SSLSocket, text: String) {
        val data = text.toByteArray()
        socket.outputStream.write((if (data.size < 126) byteArrayOf(0x81.toByte(), data.size.toByte()) else byteArrayOf(0x81.toByte(), 126, (data.size ushr 8).toByte(), data.size.toByte())) + data); socket.outputStream.flush()
    }
}

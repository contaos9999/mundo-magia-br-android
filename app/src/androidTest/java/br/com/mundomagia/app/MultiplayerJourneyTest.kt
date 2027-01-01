package br.com.mundomagia.app

import androidx.compose.ui.semantics.SemanticsActions
import kotlinx.coroutines.launch
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.net.InetAddress
import java.net.Proxy
import java.net.Socket
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.tls.HandshakeCertificates
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** One complete duel through the screens of each way to play, with the score checked at the end. */
@RunWith(AndroidJUnit4::class)
class MultiplayerJourneyTest {
    @get:Rule val compose = screenRule()
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val journey = GestureGameJourneySupport(compose)
    private val db = LocalDatabase.get(context)
    private val ana = ProfileRow(UUID.randomUUID().toString(), "Ana Teste", "RIGHT")
    private val beto = ProfileRow(UUID.randomUUID().toString(), "Beto Teste", "RIGHT")
    private val space = "duelo-" + UUID.randomUUID()

    /** Who starts always attacks. By the rules: 100, 80, 60, back to 70, 50, 42 behind the shield, 22, 2, 0. */
    private val moves = listOf("Ataque", "Ataque", "Ataque", "Cura", "Ataque", "Escudo", "Ataque", "Ataque", "Ataque", "Ataque", "Ataque", "Ataque", "Ataque")

    @Before fun prepare() {
        runBlocking { db.dao().createProfile(ana); db.dao().createProfile(beto) }
    }

    @After fun forget() {
        for (id in listOf(ana.id, beto.id)) {
            db.openHelper.writableDatabase.execSQL("DELETE FROM duel_results WHERE firstId = ? OR secondId = ?", arrayOf(id, id))
            db.openHelper.writableDatabase.execSQL("DELETE FROM profiles WHERE id = ?", arrayOf(id))
            context.deleteSharedPreferences("lan_rank_$id")
        }
        context.deleteSharedPreferences(space)
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
            for (id in listOf(ana.id, beto.id)) deleteEntry("mundomagia.lan.rank.$id")
        }
    }

    private fun at(side: String, m: SemanticsMatcher) = m and hasAnyAncestor(hasTestTag(side))
    private fun exists(m: SemanticsMatcher) = compose.onAllNodes(m).fetchSemanticsNodes().isNotEmpty()
    private fun wait(m: SemanticsMatcher, limit: Long = 20_000) = try { compose.waitUntil(limit) { exists(m) } } catch (e: ComposeTimeoutException) {
        // Says which screen was open instead, for each phone. The invite is a secret and never goes to a log.
        val seen = listOf("casa", "visita").associateWith { side ->
            compose.onAllNodes(hasAnyAncestor(hasTestTag(side))).fetchSemanticsNodes()
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }.filter { it.length < 200 && "|" !in it && !it.startsWith("Convite: ") }
        }
        throw AssertionError("Não apareceu: ${m.description}; na tela: $seen", e)
    }
    /** Two phones share one page here: what appears on the first pushes the second down, even between finding a button and
     * touching it. The action goes to the button itself, not to the place where it was, and only when it is enabled. */
    private fun tap(m: SemanticsMatcher) {
        val ready = m and hasClickAction() and isEnabled()
        wait(ready); compose.onNode(ready).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
    }
    private fun type(m: SemanticsMatcher, text: String) { wait(m and hasSetTextAction()); compose.onNode(m and hasSetTextAction()).performScrollTo().performTextInput(text) }
    private fun textOf(m: SemanticsMatcher) = compose.onNode(m).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString("") { it.text }

    @Test fun twoPeopleFinishADuelOnTheSamePhoneWithTheRightScore() {
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val epoch = mutableIntStateOf(authority.generation())
        fun stop() { epoch.intValue = authority.revokeAll() }
        compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
            LocalArenaEntry(epoch.intValue, ::stop, androidx.activity.compose.LocalActivity.current as ComponentActivity, authority, { epoch.intValue = authority.bindProfile(it) })
        } } }
        wait(hasText("Passo 1 de 2"))
        tap(hasText("Ana Teste"))
        wait(hasText("Passo 2 de 2"))
        tap(hasText("Beto Teste"))
        journey.click("Iniciar duelo")
        moves.forEachIndexed { turn, move ->
            wait(hasText("Passe o celular para " + if (turn % 2 == 0) "Ana Teste" else "Beto Teste"))
            assertTrue("Os movimentos só aparecem para quem pegou o celular", !exists(hasText("Ataque")))
            journey.click("Sou eu! Vamos lá")
            if (turn == 0) journey.click("Jogar com botões")
            journey.click(move)
        }
        // The scene and the window both tell who won.
        val won = "Ana Teste venceu"
        compose.waitUntil(20_000) { compose.onAllNodesWithText(won).fetchSemanticsNodes().size == 2 }
        compose.onNodeWithText(magicNoticeKind(won).action).performClick()
        compose.onNodeWithText(won).assertExists()
        compose.onNodeWithText("20 de vida").assertExists()
        compose.onNodeWithText("0 de vida").assertExists()
        wait(hasText("Ana Teste: 3 pontos"))
        compose.onNodeWithText("Beto Teste: 0 pontos").assertExists()
        compose.onNodeWithText("Duelar de novo").performScrollTo().assertIsEnabled()
    }

    private class InsideThisDevice : LanScope {
        override val local = "127.0.0.1"
        override val port = 0
        override fun active() = true
        override fun peer(address: InetAddress) = address.isLoopbackAddress
        override fun bind(socket: Socket) = Unit
    }

    @Test fun aDuelThatJustEndedIsNotMistakenForALostNetwork() = kotlinx.coroutines.runBlocking {
        var inUse = true; var available = true; var lost = 0
        suspend fun watchThen(change: () -> Unit) = kotlinx.coroutines.coroutineScope {
            inUse = true; available = true; lost = 0
            val watch = launch { watchLan({ inUse }, { available }) { lost++ } }
            // The change happens during the wait, before the screen is drawn again.
            kotlinx.coroutines.delay(100); change()
            kotlinx.coroutines.withTimeout(5_000) { watch.join() }
        }
        watchThen { inUse = false; available = false }
        assertEquals("O fim do duelo não é queda do Wi-Fi", 0, lost)
        watchThen { available = false }
        assertEquals("A queda do Wi-Fi continua encerrando o duelo", 1, lost)
    }

    @Test fun twoScreensFinishANetworkDuelAndBothKeepTheSameScore() {
        class Side(val name: String) {
            val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
            val epoch = mutableIntStateOf(authority.generation())
            val speech = LocalSpeechLab(context, authority)
            lateinit var ble: BleLab
            fun stop() { epoch.intValue = authority.revokeAll() }
        }
        val sides = listOf(Side("casa"), Side("visita"))
        InstrumentationRegistry.getInstrumentation().runOnMainSync { sides.forEach { it.ble = BleLab(context, it.authority) } }
        try {
            compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) {
                sides.forEach { s -> Column(Modifier.testTag(s.name)) {
                    LanDuelPanel(s.epoch.intValue, s::stop, s.authority, { s.epoch.intValue = s.authority.bindProfile(it) }, s.ble, s.speech,
                        network = { InsideThisDevice() }) {}
                } }
            } } }
            listOf("casa" to "Ana Teste", "visita" to "Beto Teste").forEach { (side, player) ->
                tap(at(side, hasText(player)))
                tap(at(side, hasText(if (side == "casa") "Criar" else "Entrar")))
                if (side == "casa") wait(at("casa", hasContentDescription("Código do convite")))
            }
            tap(at("casa", hasText("Ver o convite escrito")))
            val invite = textOf(at("casa", hasText("MMB-LAN3|", substring = true)))
            tap(at("visita", hasText("Usar o convite escrito")))
            type(at("visita", hasText("Convite escrito")), invite)
            tap(at("visita", hasText("Entrar no duelo")))
            moves.forEachIndexed { turn, move ->
                val playing = if (turn % 2 == 0) "casa" else "visita"
                wait(at(playing, hasText("Agora é a sua vez!")))
                if (turn < 2) tap(at(playing, hasText("Jogar com botões")))
                tap(at(playing, hasText(move)))
            }
            wait(at("casa", hasText("Ana Teste venceu")))
            wait(at("visita", hasText("Seu amigo venceu")))
            // Each screen tells its own player once; the two windows may come in any order.
            val done = "O duelo terminou! Resultado salvo nos dois celulares."
            compose.waitUntil(20_000) { compose.onAllNodesWithText(done).fetchSemanticsNodes().size == 2 }
            repeat(2) { compose.onAllNodesWithText(magicNoticeKind(done).action).onLast().performClick(); compose.waitForIdle() }
            compose.onAllNodesWithText(done).assertCountEquals(0)
            for (side in listOf("casa", "visita")) {
                compose.onNode(at(side, hasText("20 de vida"))).assertExists()
                compose.onNode(at(side, hasText("0 de vida"))).assertExists()
                tap(at(side, hasText("Ver meus resultados")))
            }
            wait(at("casa", hasText("1 duelo · Você: 3 pontos · Amigo: 0 pontos")))
            wait(at("visita", hasText("1 duelo · Você: 0 pontos · Amigo: 3 pontos")))
        } finally {
            compose.runOnIdle { sides.forEach { it.ble.disconnect(); it.speech.close(); it.authority.revokeAll() } }
        }
    }

    @Test fun twoScreensFinishAPrivateRoomDuelOnTheRealServer() {
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val certificate = assets.open("mmb-room-fixture.pem").use { CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate }
        val roomKey = assets.open("mmb-room-fixture-key.txt").bufferedReader().use { it.readText().trim() }
        // An emulator without a network reaches the same server through "adb reverse" at 127.0.0.1.
        val server = "https://" + (InstrumentationRegistry.getArguments().getString("mmbRoomHost") ?: "10.0.2.2") + ":8443/"
        val tls = HandshakeCertificates.Builder().addTrustedCertificate(certificate).build()
        // The journey is about the duel. A slow emulator may take longer than the 8 seconds the app gives to each answer.
        val http = OkHttpClient.Builder().sslSocketFactory(tls.sslSocketFactory(), tls.trustManager).proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false).callTimeout(18, TimeUnit.SECONDS).build()
        val authorities = listOf("casa", "visita").associateWith { ProtectedSessionAuthority(SystemClock::elapsedRealtime).apply { bindProfile(it) } }
        val epochs = authorities.mapValues { mutableIntStateOf(it.value.generation()) }
        val answers = ArrayDeque(listOf(DeviceOwnerAnswer.REFUSED))
        var asked = 0
        val owner = DeviceOwner { asked++; answers.removeFirstOrNull() ?: DeviceOwnerAnswer.CONFIRMED }
        try {
            compose.setContent { MaterialTheme { CompositionLocalProvider(LocalDeviceOwner provides owner) { Column(Modifier.verticalScroll(rememberScrollState())) {
                authorities.forEach { (side, authority) -> Column(Modifier.testTag(side)) {
                    PrivateRoomPanel(epochs.getValue(side).intValue, { epochs.getValue(side).intValue = authority.revokeAll() }, authority,
                        server, transport = { PrivateRoomTransport(http, it) })
                } }
            } } } }
            fun allow(side: String) {
                tap(at(side, hasText("Autorizo somente este duelo privado")))
            }
            tap(at("casa", hasText("Criar")))
            type(at("casa", hasText("Chave do responsável")), roomKey)
            allow("casa")
            tap(at("casa", hasText("Criar sala")))
            // The phone did not recognize its owner: no room is opened.
            journey.acknowledge(DeviceOwnerAnswer.REFUSED.message)
            compose.onNode(at("casa", hasText("Ver se o amigo entrou"))).assertDoesNotExist()
            // What was typed stays, so the next try is one tap.
            tap(at("casa", hasText("Criar sala")))
            journey.acknowledge("Sala pronta!")
            wait(at("casa", hasText("Ver se o amigo entrou")))
            val number = textOf(at("casa", hasText("Número da sala: ", substring = true))).removePrefix("Número da sala: ")
            val invite = textOf(at("casa", hasText("Convite: ", substring = true))).removePrefix("Convite: ")
            tap(at("visita", hasText("Entrar")))
            type(at("visita", hasText("Número da sala")), number)
            type(at("visita", hasText("Convite")), invite)
            allow("visita")
            tap(at("visita", hasText("Entrar na sala")))
            journey.acknowledge("Sala pronta!")
            tap(at("casa", hasText("Ver se o amigo entrou")))
            moves.forEachIndexed { turn, move ->
                val playing = if (turn % 2 == 0) "casa" else "visita"
                if (turn > 0) tap(at(playing, hasText("Ver a jogada do amigo")))
                wait(at(playing, hasText("Agora é a sua vez!")))
                if (turn < 2) tap(at(playing, hasText("Jogar com botões")))
                tap(at(playing, hasText(move)))
                // The friend looks only after the server took this move; looking earlier shows the old turn and nothing else comes.
                if (turn < moves.lastIndex) wait(at(playing, hasText("Agora é a vez do seu amigo.")))
            }
            wait(at("casa", hasText("Você venceu")))
            tap(at("visita", hasText("Ver a jogada do amigo")))
            wait(at("visita", hasText("Seu amigo venceu")))
            for (side in listOf("casa", "visita")) {
                compose.onNode(at(side, hasText("20 de vida"))).assertExists()
                compose.onNode(at(side, hasText("0 de vida"))).assertExists()
            }
        } finally {
            compose.runOnIdle { authorities.values.forEach { it.revokeAll() } }
            http.dispatcher.executorService.shutdown(); http.connectionPool.evictAll()
        }
    }

    @Test fun thePrivateRoomOnlyAppearsAfterAnAdultSetsTheServer() {
        val store = RoomServerStore(context, "$space-servidor")
        var answer = DeviceOwnerAnswer.REFUSED
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        fun shown() = visibleSubFeatures("MULTIPLAYER", store.read()).any { it.id == "private_room" }
        assertEquals(restorationSubFeatures("MULTIPLAYER").size - 1, visibleSubFeatures("MULTIPLAYER", null).size)
        try {
            compose.setContent { MaterialTheme { CompositionLocalProvider(LocalDeviceOwner provides DeviceOwner { answer }) { Column(Modifier.verticalScroll(rememberScrollState())) { RoomServerPanel(store) {} } } } }
            assertTrue(!shown())
            type(hasText("Endereço do servidor (https)"), "http://sala.example")
            journey.click("Salvar servidor")
            journey.acknowledge("Endereço inválido. Ele começa com https.")
            compose.onNode(hasText("Endereço do servidor (https)") and hasSetTextAction()).performTextReplacement("https://sala.example")
            for (denied in listOf(DeviceOwnerAnswer.REFUSED, DeviceOwnerAnswer.NO_LOCK)) {
                answer = denied
                journey.click("Salvar servidor")
                journey.acknowledge(denied.message)
                assertNull(store.read())
            }
            answer = DeviceOwnerAnswer.CONFIRMED
            journey.click("Salvar servidor")
            journey.acknowledge("Servidor salvo.")
            assertEquals("https://sala.example/", store.read())
            assertTrue(shown())
            journey.click("Remover servidor")
            journey.acknowledge("Servidor removido.")
            assertTrue(!shown())
        } finally { authority.revokeAll(); context.deleteSharedPreferences("$space-servidor") }
    }
}

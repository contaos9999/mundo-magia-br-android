package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The connection of the wand from the first touch to the end, with a simulated wand and no password anywhere. */
@RunWith(AndroidJUnit4::class)
class WandConnectionTest {
    @get:Rule val compose = screenRule()
    private val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
    private val wand = PretendWand()

    private fun <T> onMain(action: () -> T): T {
        var result: Result<T>? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(action) }
        return checkNotNull(result).getOrThrow()
    }
    private fun await(what: String, ms: Long = 10_000, ready: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + ms
        while (!onMain(ready)) { assertTrue("Tempo esgotado: $what", SystemClock.elapsedRealtime() < end); SystemClock.sleep(20) }
    }
    private fun connected(backgroundMs: Long = 120_000, bluetoothOn: () -> Boolean = { true }): BleLab {
        val lab = onMain { PretendWand.lab(authority, wand, backgroundMs, bluetoothOn).also { it.open(PretendWand.choice(), false) } }
        await("conectar") { lab.caster.subscribed }
        return lab
    }
    private fun use(lab: BleLab, body: () -> Unit) = try { body() } finally { onMain { lab.disconnect() } }

    @Test fun everythingTheWandTellsArrivesWithoutAnySession() {
        val lab = connected()
        use(lab) {
            await("informações") { lab.caster.facts.size == 4 && lab.caster.batteryPercent == 82 && lab.linkRssi == -52 }
            onMain {
                assertFalse("Informação não abre sessão", lab.caster.authorized)
                assertEquals("2.5.1", lab.caster.firmware)
                assertEquals("Loyal", WandModel.name(lab.caster.facts[WandInfoStep.MODEL]))
                assertEquals(PretendWand.SERIAL, lab.caster.facts[WandInfoStep.SERIAL])
                assertEquals(PretendWand.BOX, lab.caster.facts[WandInfoStep.BOX_ADDRESS])
                assertEquals(247, lab.caster.negotiatedMtu)
                wand.last.say(0x10, 0b0101)
                assertEquals(5, lab.caster.contactMask)
                wand.last.say(1)
                assertEquals("A varinha recebe resposta sem sessão", 1, wand.last.wrote(1))
                assertEquals(listOf(WandEventCause.CONNECTED), lab.events.map { it.cause })
                val report = wandReport(lab.reading(), lab.drops, lab.events)
                assertTrue(report.contains("2.5.1") && report.contains("82%"))
                assertFalse(report.contains(PretendWand.SERIAL) || report.contains(PretendWand.BOX) || report.contains("02:00:00") || report.contains("MCW"))
            }
        }
    }

    @Test fun aRefusedOrSilentAnswerNeverEndsTheConnection() {
        wand.refuseBattery = true; wand.answersMtu = false
        wand.silent += setOf(WandInfoStep.MODEL, WandInfoStep.PRODUCT, WandInfoStep.SERIAL)
        val lab = connected()
        use(lab) {
            // Each silent fact is asked twice, two seconds apart.
            await("última pergunta", 25_000) { lab.caster.facts.containsKey(WandInfoStep.BOX_ADDRESS) }
            onMain {
                assertEquals(1, wand.calls.size); assertEquals(0, lab.drops)
                assertNull(lab.caster.batteryPercent); assertNull(lab.caster.negotiatedMtu)
                assertEquals("2.5.1", lab.caster.firmware)
                assertEquals(setOf(WandInfoStep.BOX_ADDRESS), lab.caster.facts.keys)
                assertEquals(2, wand.last.wrote(0x0e, 4))
            }
        }
    }

    @Test fun aFallenConnectionReturnsByItselfAndRepeatsNoCommand() {
        val lab = connected()
        use(lab) {
            await("informações") { lab.caster.facts.size == 4 && !lab.caster.busy }
            val led = CasterProtocol.ledProbe()
            val first = wand.last
            onMain {
                assertTrue(lab.caster.openSession())
                lab.caster.ledProbe()
                assertEquals(1, first.writes.count { it.contentEquals(led) })
                first.fall(8)
                assertTrue(lab.reconnecting); assertNull(lab.caster.kind); assertTrue(first.closed)
                assertEquals("Os dados da última conexão continuam à vista", "2.5.1", checkNotNull(lab.reading()).firmware)
            }
            await("voltar sozinha") { wand.calls.size == 2 && lab.caster.facts.size == 4 }
            onMain {
                assertFalse(lab.reconnecting); assertEquals(1, lab.drops)
                assertFalse("A volta não autoriza comandos antigos", lab.caster.authorized)
                assertEquals(0, wand.last.writes.count { it.contentEquals(led) })
                // The retired attempt has no voice any more.
                first.fall(8); first.say(0x10, 15)
                assertEquals(CasterKind.WAND, lab.caster.kind); assertNull(lab.caster.contactMask)
                assertEquals(listOf(WandEventCause.CONNECTED, WandEventCause.OUT_OF_REACH, WandEventCause.CONNECTED), lab.events.map { it.cause })
            }
        }
    }

    @Test fun emergencyAndDisconnectEndEverythingForGood() {
        val lab = connected()
        use(lab) {
            onMain { wand.last.fall(8); assertTrue(lab.reconnecting); lab.disconnect(WandEventCause.EMERGENCY) }
            SystemClock.sleep(1_500)
            onMain {
                assertEquals("A emergência cancela a volta sozinha", 1, wand.calls.size)
                assertFalse(lab.reconnecting || lab.canReconnect); assertTrue(lab.acquisitionIdle())
                assertEquals(WandEventCause.EMERGENCY, lab.events.last().cause)
                lab.open(PretendWand.choice(), false)
            }
            await("conectar de novo") { lab.caster.subscribed }
            onMain { lab.requestDisconnect() }
            await("desconectar") { lab.caster.kind == null }
            SystemClock.sleep(1_500)
            onMain { assertEquals(2, wand.calls.size); assertEquals(WandEventCause.USER, lab.events.last().cause) }
        }
    }

    @Test fun anotherPageOrProfileKeepsTheConnectionAndEndsTheCommands() {
        val lab = connected()
        use(lab) {
            onMain {
                assertTrue(lab.caster.openSession())
                authority.bindProfile("outro-perfil"); lab.endSession()
                assertFalse(lab.caster.authorized)
                assertEquals(CasterKind.WAND, lab.caster.kind); assertFalse(wand.last.closed)
                assertTrue("O novo perfil usa a mesma conexão", lab.caster.openSession())
                assertEquals(1, wand.calls.size)
            }
        }
    }

    @Test fun theBackgroundWaitsAndThenLetsTheWandRest() {
        val lab = connected(backgroundMs = 700)
        use(lab) {
            onMain { lab.onBackground() }; SystemClock.sleep(200); onMain { lab.onForeground() }
            SystemClock.sleep(900)
            onMain { assertEquals("Uma saída curta não desconecta", CasterKind.WAND, lab.caster.kind); lab.onBackground() }
            await("descanso") { lab.caster.kind == null }
            onMain {
                assertEquals(WandEventCause.BACKGROUND, lab.events.last().cause)
                assertTrue(lab.canReconnect); assertFalse(lab.reconnecting); assertEquals(0, lab.drops)
                lab.onForeground(); lab.reconnect()
            }
            await("voltar com um toque") { lab.caster.subscribed }
        }
    }

    @Test fun aStuckLineAndBluetoothOffAreNoticed() {
        var on = true
        val lab = connected(bluetoothOn = { on })
        use(lab) {
            await("informações") { lab.caster.facts.size == 4 }
            wand.refuseWrites = true
            repeat(4) { await("linha livre") { !lab.caster.busy }; onMain { if (wand.calls.size == 1 && !lab.reconnecting) lab.caster.firmwareQuery() } }
            onMain { assertTrue(lab.reconnecting); assertEquals(WandEventCause.STUCK, lab.events.last().cause); wand.refuseWrites = false }
            await("linha nova") { lab.caster.subscribed && wand.calls.size == 2 }
            onMain { on = false }
            await("Bluetooth desligado") { lab.caster.kind == null }
            onMain { assertEquals(WandEventCause.BLUETOOTH_OFF, lab.events.last().cause); assertFalse(lab.reconnecting) }
        }
    }

    @Test fun anotherDeviceIsLeftWithAClearMessage() {
        wand.recognized = false
        val lab = onMain { PretendWand.lab(authority, wand).also { it.open(PretendWand.choice(), false) } }
        await("aparelho estranho") { wand.last.closed }
        onMain {
            assertEquals("Este aparelho não é a varinha nem a caixa. Escolha outro.", lab.state)
            assertTrue(wand.last.writes.isEmpty()); assertFalse(lab.reconnecting || lab.canReconnect); assertTrue(lab.acquisitionIdle())
        }
    }

    @Test fun aWandPageOpensItsOwnUseAndOpensItAgainAfterAFall() {
        val lab = connected()
        val page = mutableStateOf(true)
        use(lab) {
            compose.setContent { if (page.value) WandSession(lab.caster) }
            compose.waitUntil(10_000) { lab.caster.authorized }
            compose.runOnIdle { authority.revokeAll() }
            compose.waitUntil(10_000) { lab.caster.authorized }
            compose.runOnIdle { wand.last.fall(19) }
            compose.waitUntil(15_000) { wand.calls.size == 2 && lab.caster.authorized }
            compose.runOnIdle { page.value = false }
            compose.waitUntil(10_000) { !lab.caster.authorized }
            compose.runOnIdle { assertEquals(CasterKind.WAND, lab.caster.kind); assertFalse(wand.last.closed) }
        }
    }

    @Test fun thePanelShowsAllAndHidesTheNumbersUntilAsked() {
        val lab = connected()
        use(lab) {
            await("informações") { lab.caster.facts.size == 4 && lab.caster.batteryPercent != null && lab.linkRssi != null }
            compose.setContent { MaterialTheme { Column(Modifier.verticalScroll(rememberScrollState())) { WandInformationPanel(lab) } } }
            for (text in listOf("Minha varinha", "82%", "2.5.1", "Loyal", "MCW-01", "Nenhum ainda", "Dados técnicos do Bluetooth  +", "Histórico da conexão  +"))
                compose.onAllNodesWithText(text).onFirst().performScrollTo().assertExists()
            compose.onNodeWithText(PretendWand.SERIAL).assertDoesNotExist()
            compose.onNodeWithText(PretendWand.BOX).assertDoesNotExist()
            compose.onNodeWithText("•••• 5678").assertExists()
            compose.onNodeWithText("Mostrar os números").performScrollTo().performClick()
            compose.onNodeWithText(PretendWand.SERIAL).assertExists()
            compose.onNodeWithText("Esconder os números").performScrollTo().performClick()
            compose.onNodeWithText(PretendWand.SERIAL).assertDoesNotExist()
            compose.onNodeWithText("Histórico da conexão  +").performScrollTo().performClick()
            compose.onNodeWithText("Copiar relatório").performScrollTo().performClick()
            compose.onNodeWithText("Relatório copiado. Agora é só colar onde quiser.").assertExists()
        }
    }

    @Test fun theHistoryKeepsTheLastFiftyAndSurvivesADamagedFile() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "wand-log-" + UUID.randomUUID(); val file = File(context.noBackupFilesDir, name)
        try {
            file.writeText("linha estragada\n" + WandEvent(5, WandEventCause.CONNECTED).encode())
            val log = WandLog(context, name)
            assertEquals(1, log.events.size)
            repeat(60) { i -> onMain { log.add(WandEvent(10L + i, WandEventCause.OUT_OF_REACH, i, -70, 50, 8)) } }
            val end = SystemClock.elapsedRealtime() + 20_000
            // Plain reading: a second AtomicFile reader would remove the copy still being written.
            fun written() = runCatching { WandHistory(file.readLines()).events().lastOrNull()?.at }.getOrNull()
            while (written() != 69L) { assertTrue(SystemClock.elapsedRealtime() < end); SystemClock.sleep(50) }
            assertEquals((20L..69L).toList(), WandLog(context, name).events.map { it.at })
        } finally { file.delete(); File(context.noBackupFilesDir, "$name.new").delete(); File(context.noBackupFilesDir, "$name.bak").delete() }
    }
}

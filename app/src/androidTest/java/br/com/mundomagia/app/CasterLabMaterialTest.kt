package br.com.mundomagia.app

import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class CasterLabMaterialTest {
    private class Link : CasterGattLink {
        override val driver = DriverRegistry.builtIn.candidates().single { it.kind == CasterKind.WAND }
        override val hasBattery = false
        val writes = mutableListOf<ByteArray>()
        var accept = true
        override fun address() = "02:00:00:00:00:01"
        override fun subscribe() = true
        override fun readBattery() = false
        override fun write(value: ByteArray): Boolean {
            if (!accept) return false
            writes.add(value.copyOf())
            return true
        }
    }

    private class Fixture {
        val authority = ProtectedSessionAuthority(SystemClock::elapsedRealtime)
        val profile = UUID.randomUUID().toString()
        var aborted = 0
        val lab: CasterLab = CasterLab(authority, { true }, ::close)

        private fun close() {
            aborted++
            lab.reset()
        }

        fun bind(link: Link, mtu: Int, profileId: String = profile) {
            lab.reset()
            authority.bindProfile(profileId)
            val context = authority.securityContext()
            lab.attach(link, mtu)
            assertTrue(lab.grant(lab.connectionToken, context))
            lab.subscribe()
            lab.onSubscribed(link, true)
            assertTrue(lab.subscribed)
        }
    }

    private fun onMain(action: () -> Unit) {
        var failure: Throwable? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try { action() } catch (error: Throwable) { failure = error }
        }
        failure?.let { throw it }
    }

    private fun awaitOnMain(timeoutMs: Long, ready: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            var done = false
            onMain { done = ready() }
            if (done) return
            SystemClock.sleep(20)
        }
        fail("Tempo excedido aguardando transição do laboratório")
    }

    @Test fun negotiatedLimitAndRetiredNotificationsUseTheApplicationGate() = onMain {
        val retired = Link()
        val active = Link()
        val fullMtu = Link()
        val batch = byteArrayOf(0x2c, 0, 0, 19) + ByteArray(19 * 12)
        val fixture = Fixture()
        val lab = fixture.lab
        try {
            fixture.bind(retired, 235)
            fixture.bind(active, 234)
            assertEquals(234, lab.negotiatedMtu)
            lab.onNotification(retired, byteArrayOf(1))
            assertTrue(active.writes.isEmpty())
            lab.onNotification(active, byteArrayOf(1))
            assertArrayEquals(byteArrayOf(1), active.writes.single())
            lab.onWritten(retired, true)
            assertTrue(lab.busy)
            lab.onWritten(active, true)
            for (packet in listOf(byteArrayOf(2), byteArrayOf(1, 7, 9), byteArrayOf(1))) lab.onNotification(active, packet)
            assertEquals(1, active.writes.size)
            for ((link, count) in listOf(active to 0, fullMtu to 19)) {
                if (link === fullMtu) fixture.bind(link, 235)
                lab.onNotification(link, byteArrayOf(0x10, 15))
                assertTrue(lab.beginExample())
                lab.onWritten(link, true)
                lab.onNotification(link, batch)
                assertEquals(count, lab.capturedCount)
                lab.discardExample()
                lab.onWritten(link, true)
            }
        } finally { lab.reset() }
    }

    @Test fun revocationDuringRecoveryPreventsRestartAndKeepsTheConnection() {
        val link = Link()
        lateinit var fixture: Fixture
        lateinit var authorize: ((() -> Unit) -> Boolean)
        onMain {
            fixture = Fixture()
            fixture.bind(link, 235)
            val lab = fixture.lab
            authorize = checkNotNull(lab.modelWriteGate(fixture.profile, lab.connectionToken))
            assertTrue(lab.beginExample())
            lab.onWritten(link, true)
        }
        try {
            awaitOnMain(4_000) { link.writes.size == 2 }
            onMain {
                assertArrayEquals(byteArrayOf(0x31), link.writes[1])
                assertFalse(fixture.lab.capturing)
                fixture.lab.onWritten(link, true)
                fixture.authority.revokeAll()
            }
            awaitOnMain(2_000) { !fixture.lab.authorized }
            SystemClock.sleep(350)
            onMain {
                assertEquals(2, link.writes.size)
                assertEquals("O fim da sessão não derruba a varinha", 0, fixture.aborted)
                assertEquals(CasterKind.WAND, fixture.lab.kind)
            }
            val app = ApplicationProvider.getApplicationContext<Context>()
            val vault = PhysicalModelVault(app, fixture.profile)
            val sample = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 2048.0), 5.0)
            try {
                assertFalse(vault.saveCalibration(sample, authorize))
                assertNull(vault.readCalibration())
            } finally { app.deleteSharedPreferences("physical_model_" + fixture.profile) }
        } finally { onMain { fixture.lab.reset() } }
    }

    @Test fun aSilentReplyIsToleratedAndASilentCommandReplacesTheLink() {
        val old = Link()
        val current = Link()
        lateinit var fixture: Fixture
        onMain {
            fixture = Fixture()
            fixture.bind(old, 235)
            fixture.lab.onNotification(old, byteArrayOf(1))
            assertTrue(fixture.lab.busy)
        }
        try {
            awaitOnMain(7_000) { !fixture.lab.busy }
            onMain {
                assertEquals("Uma resposta perdida não derruba a varinha", 0, fixture.aborted)
                assertTrue(fixture.lab.authorized)
                fixture.lab.ledProbe()
                assertTrue(fixture.lab.busy)
            }
            awaitOnMain(7_000) { fixture.aborted == 1 }
            onMain {
                fixture.bind(current, 235)
                val lab = fixture.lab
                lab.onNotification(current, byteArrayOf(1))
                lab.onWritten(old, true)
                assertTrue(lab.busy)
                lab.onWritten(current, true)
                assertFalse(lab.busy)
                assertEquals(1, current.writes.size)
            }
        } finally { onMain { fixture.lab.reset() } }
    }

    @Test fun aTouchDuringAQuietAnswerWaitsForItAndTheMotionButtonFollowsTheSensor() = onMain {
        val link = Link()
        val fixture = Fixture()
        val lab = fixture.lab
        try {
            fixture.bind(link, 235)
            lab.onNotification(link, byteArrayOf(1))
            assertTrue(lab.busy)
            assertFalse("Uma resposta automática não apaga os botões", lab.occupied)
            lab.whenFree(lab::startImu)
            assertEquals(1, link.writes.size)
            assertFalse(lab.streaming)
            lab.onWritten(link, true)
            assertEquals("O toque vale assim que a linha fica livre", 2, link.writes.size)
            assertTrue(lab.streaming)
            assertFalse(lab.capturing)
            lab.onWritten(link, true)
            assertTrue(lab.streaming)
            lab.stopImu(); lab.onWritten(link, true)
            assertFalse(lab.streaming)
            // A touch still waiting dies with the session: nothing is sent later.
            val sent = link.writes.size
            lab.firmwareQuery()
            assertTrue(lab.busy)
            lab.whenFree(lab::ledProbe)
            lab.revoke()
            lab.onWritten(link, true)
            assertEquals(sent + 1, link.writes.size)
        } finally { lab.reset() }
    }

    @Test fun aMotionStopWithoutAnswerIsAskedAgainUntilTheWandIsStill() {
        val link = Link()
        lateinit var fixture: Fixture
        onMain {
            fixture = Fixture(); fixture.bind(link, 235)
            fixture.lab.startInformation(); fixture.lab.startImu(); fixture.lab.onWritten(link, true)
            fixture.authority.revokeAll()
        }
        try {
            // The first stop is lost; information keeps the line and asks again.
            awaitOnMain(9_000) { link.writes.count { it.contentEquals(byteArrayOf(0x31)) } == 2 }
            onMain {
                fixture.lab.onWritten(link, true)
                assertEquals(0, fixture.aborted)
                assertTrue(fixture.lab.openSession()); assertTrue(fixture.lab.beginExample())
            }
        } finally { onMain { fixture.lab.reset() } }
    }

    @Test fun fourSilencesInARowReplaceTheLine() {
        val link = Link()
        lateinit var fixture: Fixture
        onMain { fixture = Fixture(); fixture.bind(link, 235); link.accept = false; repeat(3) { fixture.lab.firmwareQuery() }
            assertEquals(0, fixture.aborted); fixture.lab.firmwareQuery(); assertEquals(1, fixture.aborted) }
    }

    @Test fun aChallengeWaitsForTheLineAndIsAnsweredWithoutASession() = onMain {
        val link = Link()
        val fixture = Fixture()
        try {
            fixture.bind(link, 235)
            fixture.lab.revoke()
            fixture.lab.firmwareQuery()
            fixture.lab.onNotification(link, byteArrayOf(1))
            assertEquals(1, link.writes.size)
            fixture.lab.onWritten(link, true)
            assertArrayEquals(byteArrayOf(1), link.writes[1])
            assertFalse(fixture.lab.authorized)
        } finally { fixture.lab.reset() }
    }

    @Test fun authorizedDisconnectStopsTheStreamThenClearsTheObservedProbe() = onMain {
        val fixture = Fixture()
        val link = Link()
        fixture.bind(link, 235)
        val lab = fixture.lab
        try {
            lab.setLedObserved(true)
            assertFalse(lab.effectCapabilities.led)
            lab.onNotification(link, byteArrayOf(0, 1, 2))
            lab.ledProbe()
            lab.onWritten(link, true)
            assertTrue(lab.ledProbeAccepted)
            assertFalse(lab.effectCapabilities.led)
            lab.setLedObserved(true)
            assertTrue(lab.effectCapabilities.led)
            lab.setMotorObserved(true)
            assertFalse(lab.effectCapabilities.vibration)
            lab.startImu()
            lab.onWritten(link, true)
            assertTrue(lab.closeGracefully())
            assertArrayEquals(byteArrayOf(0x31), link.writes[2])
            lab.onWritten(link, true)
            assertArrayEquals(byteArrayOf(0x40), link.writes[3])
            lab.onWritten(link, true)
            assertEquals(1, fixture.aborted)
            assertFalse(lab.authorized)
            assertFalse(lab.effectCapabilities.led)
        } finally { lab.reset() }
    }

    @Test fun refusedPhysicalWriteClearsAuthorizationAndDoesNotReplay() = onMain {
        val fixture = Fixture()
        val link = Link()
        fixture.bind(link, 235)
        val lab = fixture.lab
        try {
            lab.onNotification(link, byteArrayOf(0, 1, 2))
            lab.ledProbe()
            lab.onWritten(link, false)
            assertEquals(1, fixture.aborted)
            assertFalse(lab.authorized)
            assertFalse(lab.ledProbeAccepted)
            lab.onWritten(link, true)
            lab.onNotification(link, byteArrayOf(1))
            assertEquals(1, link.writes.size)
        } finally { lab.reset() }
    }

    @Test fun finalizedGestureQueuesCanonicalReceiptAndOneAuthorizedEffect() {
        val fixture = Fixture()
        val link = Link()
        val lab = fixture.lab
        val calibration = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 1000.0), 10.0)
        val start = SystemClock.elapsedRealtime()
        val binding = WandBinding(fixture.profile, UUID.randomUUID().toString())
        lateinit var attempt: GestureSpellSession
        lateinit var model: PhysicalTemplateModel
        lateinit var feature: TimedImuFeature
        onMain {
            fixture.bind(link, 235)
            lab.onNotification(link, byteArrayOf(0, 1, 2))
            lab.ledProbe()
            lab.onWritten(link, true)
            lab.setLedObserved(true)
            val raw = List(36) { index -> ImuSample((index - 4).coerceAtLeast(0) * 100, 0, 0, 0, 0, 1000) }
            val capture = IndexedImuCapture()
            val base = SystemClock.elapsedRealtime() + 3_000
            raw.chunked(12).forEachIndexed { index, packet ->
                capture.append(CasterReport.Imu(index * 12, packet), true, base + index * 120)
            }
            feature = checkNotNull(capture.finishTimed(calibration))
            model = PhysicalTemplateModel(1, LabGesture.entries.associateWith {
                if (it == LabGesture.UP) feature.feature else ImuFeature(List(96) { -.9 })
            }, calibration)
            attempt = checkNotNull(lab.openGestureSession(binding, model, null))
        }
        try {
            awaitOnMain(20_000) { SystemClock.elapsedRealtime() >= feature.lastPacketAt && SystemClock.elapsedRealtime() - start >= 2_500 }
            onMain {
                assertEquals(LabGesture.UP, attempt.imu(feature, model, SystemClock.elapsedRealtime()))
                val receipts = mutableListOf<String>()
                assertEquals("lumos", lab.finishOfficialGesture(attempt, binding, model.version) { receipts.add(it.spellId) })
                assertEquals(listOf("lumos"), receipts)
                assertEquals(2, link.writes.size)
                assertEquals(0x68, link.writes[1].first().toInt())
                lab.onWritten(link, true)
                assertNull(lab.finishOfficialGesture(attempt, binding, model.version) { receipts.add(it.spellId) })
                assertEquals(1, receipts.size)
                assertEquals(2, link.writes.size)
            }
        } finally { onMain { lab.reset() } }
    }

    @Test fun repeatedProfileAndLinkChangesNeverTransferGrantsOrCaptureHeaders() {
        val fixture = Fixture()
        val other = UUID.randomUUID().toString()
        var retired: Link? = null
        var oldGate: ((() -> Unit) -> Boolean)? = null
        repeat(32) { i ->
            onMain {
                val link = Link()
                val profile = if (i % 2 == 0) fixture.profile else other
                fixture.bind(link, 235, profile)
                val lab = fixture.lab
                retired?.let { lab.onNotification(it, byteArrayOf(1)) }
                oldGate?.let { assertFalse(it { fail("Uma sessão aposentada não pode enfileirar gravação") }) }
                assertTrue(link.writes.isEmpty())
                assertTrue(lab.lastStreamHeaders.isEmpty())
                lab.startImu()
                lab.onWritten(link, true)
                lab.onNotification(link, byteArrayOf(0x2c, 0, 0, 1) + ByteArray(12))
                lab.stopImu()
                lab.onWritten(link, true)
                assertEquals(1, lab.lastStreamHeaders.single().sampleCount)
                oldGate = checkNotNull(lab.modelWriteGate(profile, lab.connectionToken))
                retired = link
                lab.reset()
                assertTrue(lab.acquisitionIdle())
                assertTrue(lab.lastStreamHeaders.isEmpty())
            }
        }
    }
}

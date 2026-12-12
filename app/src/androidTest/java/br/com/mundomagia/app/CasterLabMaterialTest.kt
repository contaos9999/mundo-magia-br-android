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
        override fun address() = "02:00:00:00:00:01"
        override fun subscribe() = true
        override fun readBattery() = false
        override fun write(value: ByteArray): Boolean {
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

        fun bind(link: Link, mtu: Int) {
            lab.reset()
            authority.bindProfile(profile)
            val context = authority.securityContext()
            lab.attach(link, context, mtu)
            assertTrue(lab.grant(lab.connectionToken, true, context))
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

    @Test fun revocationDuringRecoveryPreventsRestartAndQueuedModelWrites() {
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
            awaitOnMain(2_000) { fixture.aborted == 1 }
            SystemClock.sleep(350)
            onMain { assertEquals(2, link.writes.size) }
            val app = ApplicationProvider.getApplicationContext<Context>()
            val vault = PhysicalModelVault(app, fixture.profile)
            val sample = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 2048.0), 5.0)
            try {
                assertFalse(vault.saveCalibration(sample, authorize))
                assertNull(vault.readCalibration())
            } finally { app.deleteSharedPreferences("physical_model_" + fixture.profile) }
        } finally { onMain { fixture.lab.reset() } }
    }

    @Test fun writeTimeoutClosesTheLinkAndRetiresItsLateCallback() {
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
}

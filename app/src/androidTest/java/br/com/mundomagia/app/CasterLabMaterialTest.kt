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

        fun bind(link: Link, mtu: Int, profileId: String = profile) {
            lab.reset()
            authority.bindProfile(profileId)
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

    /** Both actual app GATT consumer (fixture link) and simulator consume the same raw sequence.
     * No Bluetooth hardware or real-world action is claimed. */
    @Test fun sameSensorFixturesReachSharedConsumerWithoutChangingOrigin() = onMain {
        val fixture=Fixture()
        val link=Link()
        val virtual=VirtualCasterTransport()
        val capture=IndexedImuCapture()
        val observations=mutableListOf<CasterSensorEvent>()
        var contacts=false
        val sink=CasterSensorConsumer { event ->
            assertEquals(Source.SIMULATED,event.source)
            assertEquals(1,event.schemaVersion)
            assertEquals(virtual.connection,event.connection)
            observations.add(event)
            when(val report=event.report){
                is CasterReport.Touch -> contacts=report.all
                is CasterReport.Imu -> capture.append(report,contacts,event.receivedAtMs)
                else -> error("Unexpected fixture event")
            }
        }
        fun packet(index:Int):ByteArray {
            val buffer=java.nio.ByteBuffer.allocate(4+12*12).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            buffer.put(0x2c.toByte()).putShort(index.toShort()).put(12.toByte())
            repeat(12){ for(value in listOf(3,-7,4,0,0,1000)) buffer.putShort(value.toShort()) }
            return buffer.array()
        }
        fun action(action:LabAction,time:Long){
            assertTrue(virtual.submit(action,time,0))
            assertEquals(VirtualCompletion.COMPLETED,virtual.advance(time))
        }
        try {
            fixture.bind(link,235)
            val lab=fixture.lab
            assertTrue(virtual.connect(CasterKind.WAND))
            action(LabAction.SUBSCRIBE,SystemClock.elapsedRealtime())
            val touch=byteArrayOf(0x10,15)
            val at=SystemClock.elapsedRealtime()
            lab.onNotification(link,touch,at)
            assertTrue(virtual.deliverFrame(virtual.connection,touch,at,sink))
            assertTrue(lab.beginExample())
            lab.onWritten(link,true)
            action(LabAction.IMU_START,SystemClock.elapsedRealtime())
            repeat(3){ i ->
                SystemClock.sleep(120)
                val time=SystemClock.elapsedRealtime()
                val bytes=packet(i*12)
                lab.onNotification(link,bytes,time)
                assertTrue(virtual.deliverFrame(virtual.connection,bytes,time,sink))
                assertEquals((i+1)*12,lab.capturedCount)
                assertEquals(lab.capturedCount,capture.count())
                assertEquals(time,observations.last().receivedAtMs)
            }
            val realFixture=checkNotNull(lab.finishCalibration())
            val simulated=checkNotNull(capture.finishStationary())
            assertEquals(realFixture,simulated)
            assertEquals(listOf(3.0,-7.0,4.0),simulated.gyroBias)
            assertEquals(4,observations.size)
            lab.onWritten(link,true)
            val old=virtual.connection
            virtual.disconnect()
            assertFalse(virtual.deliverFrame(old,touch,SystemClock.elapsedRealtime(),sink))
            assertEquals(4,observations.size)
            // Malformed frames cannot be delivered; duplicate sample indices invalidate both captures.
            assertTrue(virtual.connect(CasterKind.WAND))
            action(LabAction.SUBSCRIBE,SystemClock.elapsedRealtime())
            action(LabAction.IMU_START,SystemClock.elapsedRealtime())
            val second=IndexedImuCapture()
            val secondSink=CasterSensorConsumer { event ->
                assertEquals(Source.SIMULATED,event.source)
                val imu=event.report as CasterReport.Imu
                second.append(imu,true,event.receivedAtMs)
            }
            val now=SystemClock.elapsedRealtime()
            assertFalse(virtual.deliverFrame(virtual.connection,byteArrayOf(0x2c),now,secondSink))
            assertTrue(lab.beginExample())
            lab.onWritten(link,true)
            repeat(2){
                val time=SystemClock.elapsedRealtime()
                val bytes=packet(0)
                lab.onNotification(link,bytes,time)
                assertTrue(virtual.deliverFrame(virtual.connection,bytes,time,secondSink))
            }
            assertEquals(0,lab.capturedCount)
            assertEquals(0,second.count())
            assertNull(lab.finishCalibration())
            assertNull(second.finishStationary())
            assertEquals(ImuRejection.DUPLICATE,lab.lastCaptureMetrics?.rejection)
            assertEquals(ImuRejection.DUPLICATE,second.metrics().rejection)
        } finally { virtual.disconnect(); fixture.lab.reset() }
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

package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class CasterLinkLimitsTest {
    @Test fun onlyAnExpectedChallengeCanProduceAThrottledReply() {
        val gate = CasterKeepalive()
        val challenge = CasterReport.KeepaliveChallenge
        assertEquals(challenge, CasterProtocol.decode(CasterKind.WAND, byteArrayOf(1)))
        assertEquals(CasterReport.ChallengeResponse, CasterProtocol.decode(CasterKind.WAND, byteArrayOf(1, 4, 9)))
        assertNull(CasterProtocol.decode(CasterKind.WAND, byteArrayOf(1, 4)))
        assertNull(CasterProtocol.decode(CasterKind.WAND, byteArrayOf(2, 4)))
        assertNull(CasterProtocol.decode(CasterKind.BOX, byteArrayOf(1)))
        assertContentEquals(byteArrayOf(1), CasterProtocol.keepalive(CasterKind.WAND))
        assertNull(CasterProtocol.keepalive(CasterKind.BOX))
        assertFalse(gate.shouldReply(challenge, 3000, 2000))
        assertFalse(gate.shouldReply(challenge, 1000, 2000))
        assertTrue(gate.shouldReply(challenge, 2000, 2000))
        repeat(10) { assertFalse(gate.shouldReply(challenge, 2500, 2500)) }
        assertFalse(gate.shouldReply(CasterReport.KeepalivePong, 3000, 3000))
        assertFalse(gate.shouldReply(CasterReport.ChallengeResponse, 3000, 3000))
        assertTrue(gate.shouldReply(challenge, 3000, 3000))
        gate.reset()
        assertTrue(gate.shouldReply(challenge, 3100, 3100))
    }

    @Test fun mtuUsesAttOverheadAndMacroSplitsOnlyAtCommandBoundaries() {
        val batch = byteArrayOf(0x2c, 0, 0, 19) + ByteArray(19 * 12)
        assertEquals(235, CasterAtt.IMU_BATCH_MTU)
        assertEquals(20, CasterAtt.payload(22))
        assertEquals(231, CasterAtt.payload(234))
        assertEquals(232, CasterAtt.payload(235))
        assertEquals(512, CasterAtt.payload(517))
        assertEquals(19, assertIs<CasterReport.Imu>(CasterProtocol.decode(CasterKind.WAND, batch)).samples.size)
        val led = CasterMacroCommand.Led(1, 8, 16, 32, 100)
        val frames = CasterMacro.frames(List(3) { led } + CasterMacroCommand.Clear, 20)
        assertEquals(listOf(15, 9), frames.map { it.size })
        assertContentEquals(byteArrayOf(0x68, 0x22, 1, 8, 16, 32, 100, 0, 0x20), frames.last())
        assertFails { CasterMacro.frames(listOf(led.copy(red = 255)), 20) }
        assertFails { CasterMacro.frames(List(4) { CasterMacroCommand.Vibrate(800) }, 20) }
    }

    @Test fun unsuccessfulOrStaleMtuCallbacksCannotCompleteAnotherLink() {
        val slot = GattOperationSlot()
        val old = Any()
        val current = Any()
        val timedOut = assertNotNull(slot.begin(old, GattOperation.NEGOTIATE_MTU))
        assertTrue(slot.expire(timedOut))
        assertNotNull(slot.begin(current, GattOperation.NEGOTIATE_MTU))
        assertFalse(slot.expire(timedOut))
        assertFalse(slot.complete(old, GattOperation.NEGOTIATE_MTU))
        assertFalse(slot.complete(current, GattOperation.WRITE_COMMAND))
        assertTrue(slot.complete(current, GattOperation.NEGOTIATE_MTU))
        assertFalse(slot.complete(current, GattOperation.NEGOTIATE_MTU))
        assertNull(CasterAtt.effectiveMtu(235, false))
        assertNull(CasterAtt.effectiveMtu(518, true))
        assertEquals(185, CasterAtt.effectiveMtu(185, true))
    }

    @Test fun notificationOverflowAndUnresponsiveRecoveryAreTerminal() {
        val budget = CasterNotificationBudget(2)
        repeat(2) { assertEquals(CasterNotificationAdmission.ACCEPT, budget.enter()) }
        assertEquals(CasterNotificationAdmission.OVERFLOW, budget.enter())
        repeat(2) { budget.leave() }
        assertEquals(CasterNotificationAdmission.CLOSED, budget.enter())
        val watchdog = ImuStreamWatchdog()
        watchdog.start(1000)
        watchdog.packet(2000)
        watchdog.packet(1500)
        assertEquals(ImuSilence.WAIT, watchdog.poll(3499))
        assertEquals(ImuSilence.RECOVER, watchdog.poll(3500))
        watchdog.start(4000, recovery = true)
        assertEquals(ImuSilence.CLOSE, watchdog.poll(5500))
        assertEquals(ImuSilence.WAIT, watchdog.poll(6000))
        watchdog.start(6000)
        assertEquals(ImuSilence.RECOVER, watchdog.poll(7500))
    }

    @Test fun longCaptureAcceptsWrapButReportsCorruptionWithoutRecoveringItsSamples() {
        val c = IndexedImuCapture()
        var receivedAt = 1000L
        var index = 65530
        repeat(116) { i ->
            val batch = List(19) { ImuSample(i + 10, 0, 0, 0, 0, 2048) }
            c.append(CasterReport.Imu(index, batch), true, receivedAt)
            index = (index + 19) and 65535
            receivedAt += 86
        }
        assertEquals(2204, c.count())
        assertEquals(221, c.metrics().observedHz)
        assertEquals(0L, c.metrics().arrivalJitterMs)
        assertNotNull(c.finish())
        assertNull(c.finish())

        val broken = IndexedImuCapture()
        val still = listOf(ImuSample(0, 0, 0, 0, 0, 2048))
        broken.append(CasterReport.Imu(65535, still), true, 1000)
        broken.append(CasterReport.Imu(1, still), true, 1010)
        assertEquals(ImuRejection.GAP, broken.metrics().rejection)
        assertEquals(1, broken.metrics().missingSamples)
        broken.append(CasterReport.Imu(0, still), true, 1020)
        assertEquals(0, broken.count())
    }

    @Test fun diagnosticHeadersExposeCounterEvidenceWithoutKeepingVectorsOrStaleReceipts() {
        val trace = ImuHeaderTrace()
        val batch = List(19) { ImuSample(1, 2, 3, 4, 5, 6) }
        trace.reset(1000)
        trace.record(CasterReport.Imu(65535, batch), 999)
        trace.record(CasterReport.Imu(65535, batch), 1000)
        trace.record(CasterReport.Imu(0, batch), 1087)
        assertEquals(listOf(ImuReceiptHeader(0, 65535, 19), ImuReceiptHeader(87, 0, 19)), trace.snapshot())
        repeat(200) { trace.record(CasterReport.Imu(it, batch), 1100 + it.toLong()) }
        assertEquals(128, trace.snapshot().size)
        assertTrue(trace.truncated)
        trace.reset(2000)
        assertEquals(emptyList(), trace.snapshot())
        assertFalse(trace.truncated)
    }

    @Test fun prolongedTrafficRespectsTheSameBoundsAcrossDiscardedLinks() {
        val slot = GattOperationSlot()
        val keepalive = CasterKeepalive()
        val retired = Any()
        assertNotNull(slot.begin(retired, GattOperation.WRITE_COMMAND))
        slot.clear()
        val challenge = CasterReport.KeepaliveChallenge
        repeat(3) { cycle ->
            val link = Any()
            val budget = CasterNotificationBudget()
            assertNotNull(slot.begin(link, GattOperation.WRITE_COMMAND))
            assertFalse(slot.complete(retired, GattOperation.WRITE_COMMAND))
            assertTrue(slot.complete(link, GattOperation.WRITE_COMMAND))
            keepalive.reset()
            var replies = 0
            repeat(12_000) { i ->
                val now = (cycle * 12_000L + i) * 50
                assertEquals(CasterNotificationAdmission.ACCEPT, budget.enter())
                if (keepalive.shouldReply(challenge, now, now)) replies++
                budget.leave()
            }
            assertEquals(800, replies)
        }
    }
}

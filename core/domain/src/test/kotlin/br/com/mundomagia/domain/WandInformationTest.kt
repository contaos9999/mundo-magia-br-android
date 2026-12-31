package br.com.mundomagia.domain

import kotlin.test.*
import org.junit.Test

class WandInformationTest {
    @Test fun asksEveryFactOnceWhenTheWandAnswers() {
        val plan = WandInfoPlan(CasterKind.WAND)
        val asked = mutableListOf<WandInfoStep>()
        var now = 0L
        repeat(6) { val step = assertNotNull(plan.due(now)); asked += step; assertNull(plan.due(now + 10)); plan.answered(step, now + 20); now += 50 }
        assertEquals(WandInfoStep.forKind(CasterKind.WAND), asked)
        assertNull(plan.due(now))
        assertNull(plan.due(20 + WandInfoPlan.BATTERY_MS - 1))
        assertEquals(WandInfoStep.BATTERY, plan.due(20 + WandInfoPlan.BATTERY_MS))
    }

    @Test fun silenceIsAskedTwiceAndNeverStopsTheOthers() {
        val plan = WandInfoPlan(CasterKind.WAND)
        val asked = mutableListOf<WandInfoStep>()
        for (now in 0L..40_000L step 100L) plan.due(now)?.let(asked::add)
        assertEquals(WandInfoStep.forKind(CasterKind.WAND).flatMap { listOf(it, it) }, asked)
        // A silent battery is tried again a minute later, not forgotten.
        assertEquals(WandInfoStep.BATTERY, plan.due(70_000))
    }

    @Test fun anAbsentFactDoesNotHoldTheQueue() {
        val plan = WandInfoPlan(CasterKind.BOX)
        assertEquals(WandInfoStep.BATTERY, plan.due(0)); plan.absent(WandInfoStep.BATTERY)
        assertEquals(WandInfoStep.FIRMWARE, plan.due(1))
    }

    @Test fun requestsOnlyReadAndNeverCalibrateOrUnlock() {
        val requests = WandInfoStep.entries.mapNotNull { it.request()?.toList() }
        assertEquals(WandInfoStep.entries.size - 1, requests.size)
        assertTrue(requests.all { it.first().toInt() in setOf(0x00, 0x09, 0x0e, 0x10, 0x13) })
    }

    @Test fun decodesProductSerialAndPairedBox() {
        fun decode(vararg b: Int) = CasterProtocol.decode(CasterKind.WAND, b.map(Int::toByte).toByteArray())
        val serial = assertIs<CasterReport.Product>(decode(0x0e, 0x01, 0x78, 0x56, 0x34, 0xf2))
        assertEquals(WandInfoStep.SERIAL to 0xf2345678L.toString(), serial.step to serial.value)
        val model = assertIs<CasterReport.Product>(decode(0x0e, 0x04, *"WBDFA".map(Char::code).toIntArray()))
        assertEquals(WandInfoStep.MODEL, model.step)
        assertEquals(WandInfoStep.MODEL, WandInfoStep.answeredBy(model))
        val box = assertIs<CasterReport.BoxAddress>(decode(0x09, 1, 2, 3, 4, 5, 6))
        assertEquals("06:05:04:03:02:01", box.value)
        assertNull(assertIs<CasterReport.BoxAddress>(decode(0x09, 0, 0, 0, 0, 0, 0)).value)
        for (bad in listOf(intArrayOf(0x09, 1, 2), intArrayOf(0x0e), intArrayOf(0x0e, 0x01, 1), intArrayOf(0x0e, 0x04, 0x07))) assertNull(decode(*bad))
    }

    @Test fun unknownModelIsNotGuessedAndIdentifiersStartHidden() {
        assertEquals("Defiant", WandModel.name("WBDFA"))
        assertNull(WandModel.name("ZZZZZ")); assertNull(WandModel.name("D")); assertNull(WandModel.name(null))
        assertEquals("•••• 4321", maskedIdentifier("987654321")); assertEquals("••••", maskedIdentifier("123"))
    }

    @Test fun fiveAttemptsWithLongerWaitsAndAFreshCountAfterAStableLink() {
        val retry = WandReconnect()
        assertEquals(WandReconnect.WAITS, List(5) { retry.lost(0) }); assertNull(retry.lost(0))
        retry.reset(); assertEquals(1_000L, retry.lost(0))
        // A link that falls at once keeps counting: it cannot loop forever.
        retry.connected(1_000); assertEquals(2_000L, retry.lost(2_000))
        retry.connected(10_000); assertEquals(1_000L, retry.lost(10_000 + WandReconnect.STABLE_MS))
    }

    @Test fun historyKeepsTheLastFiftyAndSurvivesACorruptLine() {
        val history = WandHistory()
        repeat(60) { history.add(WandEvent(it.toLong(), WandEventCause.OUT_OF_REACH, it, -70, 55, 8)) }
        assertEquals(50, history.events().size); assertEquals(10L, history.events().first().at)
        assertEquals(history.events(), WandHistory(history.encode() + "lixo" + "1|NAO_EXISTE||||").events())
        val bare = WandEvent(1, WandEventCause.USER)
        assertEquals(bare, WandEvent.decode(bare.encode()))
    }

    @Test fun theReasonComesFromTheStatusAndTheSignal() {
        assertEquals(WandEventCause.TURNED_OFF, WandEventCause.ofLoss(19, -90))
        assertEquals(WandEventCause.WEAK_SIGNAL, WandEventCause.ofLoss(8, -90))
        assertEquals(WandEventCause.OUT_OF_REACH, WandEventCause.ofLoss(8, -60))
        assertEquals(WandEventCause.CONNECT_FAILED, WandEventCause.ofLoss(133, null))
    }
}

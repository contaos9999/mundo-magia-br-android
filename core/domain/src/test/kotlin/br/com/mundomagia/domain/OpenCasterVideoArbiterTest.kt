package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class OpenCasterVideoArbiterTest {
    private val preview = OpenCasterVideoArbiter.Priority.PREVIEW
    private val duel = OpenCasterVideoArbiter.Priority.DUEL
    private val spell = OpenCasterVideoArbiter.Priority.SPELL
    @Test fun priorityPreemptsOnlyAfterSynchronousStop() {
        val a = OpenCasterVideoArbiter(); var stops = 0
        val p = assertNotNull(a.acquire(preview) { stops++ })
        val d = assertNotNull(a.acquire(duel) { stops++ })
        assertEquals(1, stops); assertFalse(a.current(p)); assertTrue(a.current(d))
        val s = assertNotNull(a.acquire(spell) {})
        assertEquals(2, stops); assertTrue(a.current(s))
    }
    @Test fun equalAndLowerPriorityCannotInterrupt() {
        val a = OpenCasterVideoArbiter(); val s = a.acquire(spell) { error("unexpected stop") }
        assertNull(a.acquire(spell) {}); assertNull(a.acquire(duel) {}); assertTrue(a.current(s))
    }
    @Test fun staleReleaseCannotEndNewLease() {
        val a = OpenCasterVideoArbiter(); val p = a.acquire(preview) {}; val s = a.acquire(spell) {}
        a.release(p); assertTrue(a.current(s)); a.release(s); assertFalse(a.current(s))
        assertNotNull(a.acquire(preview) {})
    }
    @Test fun failedStopBlocksReplacement() {
        val a = OpenCasterVideoArbiter(); val p = a.acquire(preview) { error("renderer failure") }
        assertNull(a.acquire(spell) {}); assertTrue(a.current(p)); a.release(p)
        assertNotNull(a.acquire(spell) {})
    }
    @Test fun reentrantAcquireDuringStopIsRejected() {
        val a = OpenCasterVideoArbiter(); var nested: OpenCasterVideoArbiter.Lease? = null
        a.acquire(preview) { nested = a.acquire(spell) {} }
        val d = a.acquire(duel) {}; assertNull(nested); assertTrue(a.current(d))
    }
    @Test fun crossThreadUseFailsClosed() {
        val a = OpenCasterVideoArbiter(); var failed = false
        val t = Thread { failed = runCatching { a.acquire(spell) {} }.isFailure }; t.start(); t.join()
        assertTrue(failed)
    }
}

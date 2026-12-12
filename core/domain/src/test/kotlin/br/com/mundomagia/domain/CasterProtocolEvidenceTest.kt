package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class CasterProtocolEvidenceTest {
    @Test fun continuationNeedsEvidenceAndStopsOnFailureOrRevocation() {
        val led = CasterMacroCommand.Led(0, 15, 20, 25, 80)
        val commands = List(4) { led } + CasterMacroCommand.Clear
        val expected = CasterMacro.frames(commands, 20)
        assertEquals(2, expected.size)
        assertNull(CasterMacro.sequence(commands, 20))
        val allowed = assertNotNull(CasterMacro.sequence(commands, 20, verifiedContinuation = true))
        assertContentEquals(expected[0], allowed.next())
        assertNull(allowed.next())
        assertTrue(allowed.acknowledge(true))
        assertContentEquals(expected[1], allowed.next())
        assertFalse(allowed.acknowledge(true))
        assertNull(allowed.next())
        for (revoked in listOf(false, true)) {
            val interrupted = assertNotNull(CasterMacro.sequence(commands, 20, verifiedContinuation = true))
            assertNotNull(interrupted.next())
            if (revoked) interrupted.cancel() else assertFalse(interrupted.acknowledge(false))
            assertFalse(interrupted.acknowledge(true))
            assertNull(interrupted.next())
        }
    }

    @Test fun reconnectDiagnosticsStayBoundedOverRepeatedTransportFailures() {
        val initial = CasterConnectionDiagnostics()
        var counters = initial
        repeat(4000) { index ->
            val reason = CasterLinkFailure.entries[index % CasterLinkFailure.entries.size]
            counters = counters.failed(reason).reconnected()
        }
        assertEquals(255, counters.reconnectAttempts)
        assertEquals(CasterLinkFailure.entries.toSet(), counters.failures.keys)
        assertTrue(counters.failures.values.all { it == 255 })
        assertEquals(0, initial.reconnectAttempts)
        assertTrue(initial.failures.isEmpty())
    }
}

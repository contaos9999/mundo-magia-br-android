package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class MatterTrustWindowTest {
    @Test fun certificateExpiryAndClockRegressionCloseSession(){
        val w=MatterTrustWindow(100_000,10_000,400_000)
        assertTrue(w.isCurrent(100_000,10_000))
        assertTrue(w.isCurrent(399_999,309_999))
        assertFalse(w.isCurrent(400_000,310_000))
        assertFalse(w.isCurrent(99_999,10_000))
        assertFalse(w.isCurrent(100_000,9_999))
        assertFalse(w.isCurrent(130_001,10_000))
        assertTrue(w.isCurrent(130_000,10_000))
        assertFalse(w.isCurrent(100_000,40_001))
        assertFalse(w.isCurrent(Long.MAX_VALUE,Long.MAX_VALUE))
        assertFalse(MatterTrustWindow(100_000,10_000,Long.MAX_VALUE).isCurrent(400_001,310_001))
        assertFails{MatterTrustWindow(100,10,100)}
        assertFails{MatterTrustWindow(-1,0,100)}
    }
}

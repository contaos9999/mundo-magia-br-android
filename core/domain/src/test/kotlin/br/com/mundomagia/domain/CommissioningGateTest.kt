package br.com.mundomagia.domain
import kotlin.test.*
import org.junit.Test
class CommissioningGateTest {
    @Test fun consentExpiryReplayAndRevocation(){
        val gate=CommissioningGate()
        assertFalse(gate.arm(false,true,100))
        assertFalse(gate.consume(100))
        assertFalse(gate.arm(true,false,100))
        assertTrue(gate.arm(true,true,100))
        assertTrue(gate.consume(150))
        assertFalse(gate.consume(151))
        assertTrue(gate.arm(true,true,100))
        assertFalse(gate.consume(15101))
        assertTrue(gate.arm(true,true,100))
        gate.revoke();assertFalse(gate.consume(101))
    }
}

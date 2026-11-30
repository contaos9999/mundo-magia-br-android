package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class ScanGuardTest {
 @Test fun retriesRegistrationOnlyOnce() {
   val g=ScanGuard();assertTrue(g.begin(1000));assertFalse(g.shouldRetry(3));assertTrue(g.shouldRetry(2));assertFalse(g.shouldRetry(2))
   assertFalse(g.begin(15999));assertTrue(g.begin(16000));assertTrue(g.shouldRetry(2))
 }
 @Test fun rejectsRapidOrBackwardsStarts() {
   val g=ScanGuard();assertTrue(g.begin(20000));assertFalse(g.begin(20001));assertFalse(g.begin(19999));assertTrue(g.begin(35000))
 }
 @Test fun diagnosticNamesRegistrationFailure() { assertTrue(ScanGuard.message(2).contains("registro"));assertTrue(ScanGuard.message(6).contains("30 segundos")) }
}

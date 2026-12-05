package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class LabSecurityTest {
 @Test fun denyByDefaultAndBindToConnection(){
   val p=LabSecurity();val token=p.bind(CasterKind.WAND)
   assertFalse(p.allow(LabAction.BATTERY,Source.REAL,0,false))
   assertFalse(p.grant(token,false,0));assertTrue(p.grant(token,true,0))
   assertTrue(p.allow(LabAction.BATTERY,Source.REAL,1,false))
   assertFalse(p.allow(LabAction.LED_PROBE,Source.REAL,1,false))
   assertFalse(p.allow(LabAction.HOME,Source.REAL,1,true))
   assertFalse(p.allow(LabAction.VOLUME,Source.REAL,1,true))
   assertFalse(p.allow(LabAction.LED_PROBE,Source.SIMULATED,1,true))
   p.bind(CasterKind.BOX);assertFalse(p.grant(token,true,2))
   assertFalse(p.allow(LabAction.BATTERY,Source.REAL,2,false))
 }
 @Test fun expiryRevocationRateLimitAndCapabilities(){
   val p=LabSecurity();val token=p.bind(CasterKind.WAND);assertTrue(p.grant(token,true,100))
   assertTrue(p.allow(LabAction.LED_PROBE,Source.REAL,100,true))
   assertFalse(p.allow(LabAction.VIBRATION,Source.REAL,101,true))
   assertTrue(p.allow(LabAction.VIBRATION,Source.REAL,2600,true))
   assertFalse(p.allow(LabAction.BOX_STATUS,Source.REAL,2601,true))
   assertFalse(p.active(300100));p.revoke();assertFalse(p.active(100))
   val box=p.bind(CasterKind.BOX);assertTrue(p.grant(box,true,1))
   assertFalse(p.allow(LabAction.VIBRATION,Source.REAL,2,true))
   assertFalse(p.allow(LabAction.IMU_START,Source.REAL,2,true))
   assertTrue(p.allow(LabAction.BOX_STATUS,Source.REAL,2,true))
 }
 @Test fun pinFormatAndLockout(){
   assertTrue(PinRules.valid("123456".toCharArray()));assertFalse(PinRules.valid("12345".toCharArray()));assertFalse(PinRules.valid("12345a".toCharArray()))
   assertEquals(0L,PinRules.lockout(4));assertEquals(60000L,PinRules.lockout(5))
   assertTrue(PinRules.blocked(10,100,0));assertTrue(PinRules.blocked(10,0,20));assertFalse(PinRules.blocked(100,100,20))
 }
 @Test fun monotonicPinLockoutCannotBeSkippedByWallClockChangesOrRestart(){
   assertTrue(PinRules.blockedMonotonic(10_999,10_000,70_000,7,7))
   assertFalse(PinRules.blockedMonotonic(70_000,10_000,70_000,7,7))
   assertTrue(PinRules.blockedMonotonic(59_999,100_000,160_000,8,7))
   assertFalse(PinRules.blockedMonotonic(60_000,100_000,160_000,8,7))
   assertTrue(PinRules.blockedMonotonic(60_000,100_000,160_000,7,7))
   assertTrue(PinRules.blockedMonotonic(59_999,100_000,160_000,-1,-1))
   assertFalse(PinRules.blockedMonotonic(60_000,100_000,160_000,-1,-1))
   assertTrue(PinRules.blockedMonotonic(100,100,100,7,7))
 }
}

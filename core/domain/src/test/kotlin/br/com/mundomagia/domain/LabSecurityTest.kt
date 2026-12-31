package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class LabSecurityTest {
 @Test fun denyByDefaultAndBindToConnection(){
   val p=LabSecurity();val token=p.bind(CasterKind.WAND)
   assertFalse(p.allow(LabAction.BATTERY,Source.REAL,0,false))
   assertTrue(p.open(token,0))
   assertTrue(p.allow(LabAction.BATTERY,Source.REAL,1,false))
   assertFalse(p.allow(LabAction.LED_PROBE,Source.REAL,1,false))
   assertFalse(p.allow(LabAction.HOME,Source.REAL,1,true))
   assertFalse(p.allow(LabAction.VOLUME,Source.REAL,1,true))
   assertFalse(p.allow(LabAction.LED_PROBE,Source.SIMULATED,1,true))
   p.bind(CasterKind.BOX);assertFalse(p.open(token,2))
   assertFalse(p.allow(LabAction.BATTERY,Source.REAL,2,false))
 }
 @Test fun revocationRateLimitAndCapabilities(){
   val p=LabSecurity();val token=p.bind(CasterKind.WAND);assertTrue(p.open(token,100))
   assertTrue(p.allow(LabAction.LED_PROBE,Source.REAL,100,true))
   assertFalse(p.allow(LabAction.VIBRATION,Source.REAL,101,true))
   assertTrue(p.allow(LabAction.VIBRATION,Source.REAL,2600,true))
   assertFalse(p.allow(LabAction.BOX_STATUS,Source.REAL,2601,true))
   assertTrue(p.active(3_600_000));p.revoke();assertFalse(p.active(100))
   val box=p.bind(CasterKind.BOX);assertTrue(p.open(box,1))
   assertFalse(p.allow(LabAction.VIBRATION,Source.REAL,2,true))
   assertFalse(p.allow(LabAction.IMU_START,Source.REAL,2,true))
   assertTrue(p.allow(LabAction.BOX_STATUS,Source.REAL,2,true))
 }
}

package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class SpellLightTest {
 private val target=LightTarget.parse(LightProvider.MATTER_VIA_HOME_ASSISTANT,"https://192.168.1.2","light.sala")!!
 @Test fun targetValidation(){
    assertNull(LightTarget.parse(LightProvider.HOME_ASSISTANT,"https://192.168.1.2","media_player.tv"))
    assertNull(LightTarget.parse(LightProvider.PHILIPS_HUE,"http://192.168.1.2","bad"))
    assertNotNull(LightTarget.parse(LightProvider.PHILIPS_HUE,"https://192.168.1.2","12345678-1234-1234-1234-123456789abc"))
 }
 @Test fun oneShotAndRejectSimulationWrongSpellAndExpiry(){
    val s=ArmedLightSession(target,100,LightOperation.ON)
    val e=VoiceLightEvent("e","lumos",.96,Source.REAL,110)
    assertNull(s.consume(e.copy(source=Source.SIMULATED),111,true,true))
    assertNull(s.consume(e.copy(spellId="nox"),111,true,true))
    assertNull(s.consume(e.copy(confidence=.94),111,true,true))
    assertNull(s.consume(e,111,false,true));assertNull(s.consume(e,111,true,false))
    assertNull(s.consume(e,20100,true,true))
    assertEquals(LightOperation.ON,s.consume(e,111,true,true))
    assertNull(s.consume(e.copy(id="f"),112,true,true))
    val t=ArmedLightSession(target,100,LightOperation.ON);t.revoke();assertNull(t.consume(e,111,true,true))
 }
 @Test fun concurrentConsumptionAndRevocationRemainOneShot(){
    val event=VoiceLightEvent("e","lumos",.96,Source.REAL,110)
    val pool=java.util.concurrent.Executors.newFixedThreadPool(8)
    try {
        repeat(100){
            val armed=ArmedLightSession(target,100,LightOperation.ON)
            val start=java.util.concurrent.CountDownLatch(1)
            val results=(1..8).map{pool.submit<LightOperation?>{start.await();armed.consume(event,111,true,true)}}
            start.countDown()
            assertEquals(1,results.count{it.get(5,java.util.concurrent.TimeUnit.SECONDS)==LightOperation.ON})
        }
        val armed=ArmedLightSession(target,100,LightOperation.ON)
        val start=java.util.concurrent.CountDownLatch(1)
        val attempts=(1..8).map{pool.submit<LightOperation?>{start.await();armed.consume(event,111,true,true)}}
        armed.revoke();start.countDown()
        attempts.forEach{assertNull(it.get(5,java.util.concurrent.TimeUnit.SECONDS))}
    } finally {pool.shutdownNow()}
 }
 @Test fun revocationDuringReadbackCannotConfirm(){
    var authorized=true
    var writes=0
    val adapter=object:LightAdapter{
        override fun set(target:LightTarget,on:Boolean):Boolean{writes++;return true}
        override fun read(target:LightTarget):Boolean{authorized=false;return true}
    }
    val result=LightDispatch.execute(target,LightOperation.ON,adapter){authorized}
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,result.result)
    assertNull(result.state)
    assertEquals(1,writes)
 }
 @Test fun transportOneWriteAndReadback(){
    var writes=0;var read=false
    val a=object:LightAdapter{override fun set(target:LightTarget,on:Boolean):Boolean{writes++;return true};override fun read(target:LightTarget)=read}
    assertEquals(HomeResult.BLOCKED,LightDispatch.execute(target,LightOperation.ON,a){false}.result);assertEquals(0,writes)
    assertEquals(HomeResult.REQUESTED_UNCONFIRMED,LightDispatch.execute(target,LightOperation.ON,a){true}.result);assertEquals(1,writes)
    read=true;assertEquals(HomeResult.CONFIRMED,LightDispatch.execute(target,LightOperation.ON,a){true}.result);assertEquals(2,writes)
 }
}

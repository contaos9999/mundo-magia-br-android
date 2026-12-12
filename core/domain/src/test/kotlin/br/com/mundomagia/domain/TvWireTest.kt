package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class TvWireTest{
 @Test fun authenticatesAndRejectsReplayTampering(){
    val key=TvWire.randomBytes(16);val c=TvWire.randomBytes(16)
    assertContentEquals(key,TvWire.parseKey(TvWire.keyText(key)))
    assertTrue(TvWire.validProof(key,c,TvWire.proof(key,c)))
    assertFalse(TvWire.validProof(key,TvWire.randomBytes(16),TvWire.proof(key,c)))
    val k=TvWire.sessionKey(key,c);val f=TvFrame(100,80,1,0);val p=TvWire.seal(k,0,f)
    assertEquals(TvWire.FRAME_BYTES,p.size);assertEquals(f,TvWire.open(k,0,p))
    assertFails{TvWire.open(k,1,p)}
    assertFails{TvWire.open(k,0,p.copyOf().also{it[it.lastIndex]=(it.last().toInt() xor 1).toByte()})}
    assertNull(TvWire.privateIp("8.8.8.8"));assertEquals("192.168.1.10",TvWire.privateIp("192.168.1.10"))
 }
}

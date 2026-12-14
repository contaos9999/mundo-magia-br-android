package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class WakePacketTest {
    @Test fun packetAndSameSubnetOnly(){
        val packet=WakePacket.build("02:11:22:33:44:55")!!
        assertEquals(102,packet.size)
        assertTrue(packet.take(6).all{it==0xff.toByte()})
        assertEquals(packet.slice(6..11),packet.slice(96..101))
        assertNull(WakePacket.build("ff:ff:ff:ff:ff:ff"))
        assertNull(WakePacket.build("00:00:00:00:00:00"))
        assertNull(WakePacket.build("01:22:33:44:55:66"))
        val local=byteArrayOf(192.toByte(),168.toByte(),1,10)
        val same=byteArrayOf(192.toByte(),168.toByte(),1,20)
        val other=byteArrayOf(192.toByte(),168.toByte(),2,20)
        assertContentEquals(byteArrayOf(192.toByte(),168.toByte(),1,255.toByte()),WakePacket.broadcast(local,same,24)!!)
        assertNull(WakePacket.broadcast(local,other,24))
        assertNull(WakePacket.broadcast(local,local,24))
        assertNull(WakePacket.broadcast(local,same,8))
    }
}

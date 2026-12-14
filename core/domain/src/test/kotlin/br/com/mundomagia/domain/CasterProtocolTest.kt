package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class CasterProtocolTest {
    @Test fun identifiersAndBattery() {
        assertEquals("57420001-587e-48a0-974c-544d6163c577",CasterKind.WAND.uuid(1).toString())
        assertEquals("57420003-587e-48a0-974c-54686f72c577",CasterKind.BOX.uuid(3).toString())
        assertEquals(100,CasterProtocol.battery(byteArrayOf(100)))
        assertNull(CasterProtocol.battery(byteArrayOf(101)))
        assertNull(CasterProtocol.battery(byteArrayOf()))
        assertNull(CasterProtocol.battery(byteArrayOf(50,0)))
    }
    @Test fun wandNotifications() {
        assertEquals(CasterReport.Touch(15),CasterProtocol.decode(CasterKind.WAND,byteArrayOf(0x10,15)))
        assertNull(CasterProtocol.decode(CasterKind.WAND,byteArrayOf(0x10)))
        assertEquals(CasterReport.NativeSpell("Lumos"),CasterProtocol.decode(CasterKind.WAND,byteArrayOf(0x24,0,0,5)+"Lumos".toByteArray()))
        assertNull(CasterProtocol.decode(CasterKind.WAND,byteArrayOf(0x24,0,0,6)+"Lumos".toByteArray()))
        val packet=byteArrayOf(0x2c,0x34,0x12,1,0xff.toByte(),0xff.toByte(),2,0,3,0,4,0,5,0,6,0)
        assertEquals(CasterReport.Imu(0x1234,listOf(ImuSample(-1,2,3,4,5,6))),CasterProtocol.decode(CasterKind.WAND,packet))
        assertNull(CasterProtocol.decode(CasterKind.WAND,packet.copyOf(15)))
        assertNull(CasterProtocol.decode(CasterKind.WAND,packet+byteArrayOf(0)))
        assertNull(CasterProtocol.decode(CasterKind.BOX,packet))
    }
    @Test fun boxAndEffects() {
        assertEquals(CasterReport.BoxStatus(true,true,null),CasterProtocol.decode(CasterKind.BOX,byteArrayOf(0x10,3)))
        assertEquals(CasterReport.BoxStatus(null,null,true),CasterProtocol.decode(CasterKind.BOX,byteArrayOf(0x13,1)))
        assertNull(CasterProtocol.decode(CasterKind.BOX,byteArrayOf(0x13,2)))
        assertNull(CasterProtocol.vibrate(CasterKind.BOX))
        assertNull(CasterProtocol.startImu(CasterKind.BOX))
        assertNull(CasterProtocol.boxRequest(CasterKind.WAND,0x10))
        assertNull(CasterProtocol.boxRequest(CasterKind.BOX,0xfe))
        assertContentEquals(byteArrayOf(0x68,0x50,0x20,0x03),CasterProtocol.vibrate(CasterKind.WAND))
        assertContentEquals(byteArrayOf(0x68,0x22,0,32,32,32,0,0,0x10,0xf4.toByte(),1,0x20),CasterProtocol.ledProbe())
        assertEquals(CasterReport.Firmware("1.2.3"),CasterProtocol.decode(CasterKind.WAND,byteArrayOf(0,1,2,3)))
    }
}

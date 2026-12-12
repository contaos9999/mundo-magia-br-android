package br.com.mundomagia.domain
import java.io.*
import java.math.BigInteger
import java.security.MessageDigest
import org.junit.Test
import kotlin.test.*

class AtvProtocolTest{
    @Test fun boundedFramesPairingAndNonTogglePower(){
        val data=AtvProtocol.bytes(41,ByteArray(200){42})
        val out=ByteArrayOutputStream();AtvProtocol.send(out,data)
        assertContentEquals(data,AtvProtocol.frame(ByteArrayInputStream(out.toByteArray())))
        assertFails{AtvProtocol.frame(ByteArrayInputStream(byteArrayOf(0)))}
        assertFails{AtvProtocol.frame(ByteArrayInputStream(byteArrayOf(5,1)))}
        assertFails{AtvProtocol.ack(AtvProtocol.number(1,2)+AtvProtocol.number(2,402)+data,41)}
        assertContentEquals(ByteArray(0),AtvProtocol.ack(AtvProtocol.pairing(31,byteArrayOf()),31))
        for(wake in listOf(false,true)){
            val key=AtvProtocol.decode(AtvProtocol.child(AtvProtocol.decode(AtvProtocol.power(wake)),10)!!)
            assertEquals(if(wake)224L else 223L,AtvProtocol.value(key,1))
            assertEquals(3L,AtvProtocol.value(key,2))
        }
        val digest=MessageDigest.getInstance("SHA-256").digest(byteArrayOf(1,2,3,4,0x12,0x34))
        val code="%02x1234".format(digest[0].toInt() and 255)
        assertContentEquals(digest,AtvProtocol.secret(BigInteger.ONE,BigInteger.TWO,BigInteger.valueOf(3),BigInteger.valueOf(4),code)!!)
        assertNull(AtvProtocol.secret(BigInteger.ONE,BigInteger.TWO,BigInteger.valueOf(3),BigInteger.valueOf(4),"xx1234"))
    }
}

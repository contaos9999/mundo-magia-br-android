package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class MatterProvisioningInputTest {
    private val p=MatterProvisioningInput
    private fun tlv(t:Int,vararg a:Int)=byteArrayOf(t.toByte(),a.size.toByte(),*a.map{it.toByte()}.toByteArray())
    private fun dataset(channel:Int=16,mask:Int=0x1fffe0)=tlv(0,0,0,channel)+tlv(1,0x12,0x34)+tlv(2,*IntArray(8){it+1})+tlv(3,65)+tlv(4,*IntArray(16){it+1})+tlv(5,*IntArray(16){it+2})+tlv(7,0xfd,1,2,3,4,5,6,7)+tlv(12,2,0xa0,0xf7,0xf8)+tlv(14,0,0,0,0,0,1,0,0)+tlv(53,0,4,mask ushr 24 and 255,mask ushr 16 and 255,mask ushr 8 and 255,mask and 255)
    @Test fun asciiWifiCredentialsRespectJniAndNetworkLimits(){
        assertTrue(p.wifi("Lab","12345678".toCharArray()))
        assertTrue(p.wifi("A".repeat(32),CharArray(0)))
        for(s in listOf("","A".repeat(33),"A\u0000","café"))assertFalse(p.wifi(s,CharArray(0)))
        for(password in listOf("1234567","a".repeat(64),"1234567\n","1234567é"))assertFalse(p.wifi("Lab",password.toCharArray()))
    }
    @Test fun threadRequiresCompleteActiveDatasetAndCorrectWireMask(){
        val raw=dataset()
        assertTrue(p.thread(raw));assertTrue(p.thread(dataset(11)));assertTrue(p.thread(dataset(26)))
        assertFalse(p.thread(dataset(10)));assertFalse(p.thread(dataset(27)))
        assertFalse(p.thread(dataset(16,1 shl 16)));assertTrue(p.thread(dataset(16,1 shl 15)))
        for(bad in listOf(raw+tlv(0,0,0,16),raw+tlv(51,0,0,0,0,0,0,0,1),raw.copyOf(raw.size-1),raw.copyOf(raw.size-8),ByteArray(255),byteArrayOf(0,0)))assertFalse(p.thread(bad))
    }
    @Test fun advertisementRequiresFullQrIdentity(){
        val ad=byteArrayOf(0,0,15,0x86.toByte(),0x12,7,0,0)
        assertTrue(p.matchingAdvertisement(ad,3840,4742,7))
        assertFalse(p.matchingAdvertisement(ad,3841,4742,7))
        assertFalse(p.matchingAdvertisement(ad,3840,4743,7))
        assertFalse(p.matchingAdvertisement(ad,3840,4742,8))
        assertFalse(p.matchingAdvertisement(ad.copyOf(7),3840,4742,7))
        assertFalse(p.matchingAdvertisement(ad.clone().apply{this[2]=31},3840,4742,7))
        assertFalse(p.matchingAdvertisement(ad.clone().apply{this[0]=1},3840,4742,7))
    }
}

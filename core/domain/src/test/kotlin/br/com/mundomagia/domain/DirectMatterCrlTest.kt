package br.com.mundomagia.domain

import java.math.BigInteger
import java.util.Base64
import org.junit.Test
import kotlin.test.*

class DirectMatterCrlTest {
    // Synthetic, public test certificate and signed CRL. No private keys or trust anchors for production.
    private val issuer=DirectMatterCrl.certificate(Base64.getDecoder().decode("MIIBnjCCAUOgAwIBAgIBATAKBggqhkjOPQQDAjAkMSIwIAYDVQQDDBlNTUIgcnVudGltZSBDUkwgdGVzdCBvbmx5MB4XDTI1MTIyNzAwMDAwMFoXDTI2MDEwNjAwMDAwMFowJDEiMCAGA1UEAwwZTU1CIHJ1bnRpbWUgQ1JMIHRlc3Qgb25seTBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABEE2r74eblZxLggpT5vbe8TTkLNltae27BKtY7lG7CIgOFfy926FV2Sd9orupsNLf20Nm0pa0T8VGHt4tRcATRijZjBkMBIGA1UdEwEB/wQIMAYBAf8CAQEwDgYDVR0PAQH/BAQDAgEGMB0GA1UdDgQWBBR/qkmGf4k0fTFFy3XsndDZUh+0vzAfBgNVHSMEGDAWgBR/qkmGf4k0fTFFy3XsndDZUh+0vzAKBggqhkjOPQQDAgNJADBGAiEA5dZ3etov0D/11GuxgY12K3z0crsZaLJz72HQeFR4eQYCIQD4RqxTzDzJDD3jhgQwXYsoO0G8jKYxybl1t43yRUUdfA=="))
    private val raw=Base64.getDecoder().decode("MIH0MIGaAgEBMAoGCCqGSM49BAMCMCQxIjAgBgNVBAMMGU1NQiBydW50aW1lIENSTCB0ZXN0IG9ubHkXDTI1MTIzMTAwMDAwMFoXDTI2MDEwMjAwMDAwMFowFDASAgF7Fw0yNTEyMzEyMjAwMDBaoC8wLTAfBgNVHSMEGDAWgBR/qkmGf4k0fTFFy3XsndDZUh+0vzAKBgNVHRQEAwIBBzAKBggqhkjOPQQDAgNJADBGAiEAgqBp7tpQVMHVvAn1qx91BdSY5FYcWFOoukOsySXD7FACIQDV644MqDTPXtQvJ8OnHPLlweCNkwrXYCL1eDRuHkkQgw==")
    private val now=1767225600000L
    @Test fun signedDirectListAndExclusiveExpiry(){
        val proof=DirectMatterCrl.verify(raw,issuer,now)
        assertEquals(BigInteger.valueOf(7),proof.stamp.number)
        assertTrue(proof.contains(BigInteger.valueOf(123)))
        assertFalse(proof.contains(BigInteger.valueOf(124)))
        assertEquals(setOf(BigInteger.valueOf(123)),proof.serials())
        assertTrue(proof.fresh(now))
        assertFalse(proof.fresh(proof.stamp.nextUpdate))
        assertFails{DirectMatterCrl.verify(raw,issuer,proof.stamp.nextUpdate)}
        assertFails{DirectMatterCrl.verify(raw,issuer,proof.stamp.thisUpdate-1)}
    }
    @Test fun alteredDataAndRollbackAreRejected(){
        val proof=DirectMatterCrl.verify(raw,issuer,now)
        val changed=raw.clone().apply{this[lastIndex]=(last().toInt() xor 1).toByte()}
        assertFails{DirectMatterCrl.verify(changed,issuer,now)}
        assertFails{DirectMatterCrl.verify(raw+byteArrayOf(0),issuer,now)}
        assertFails{DirectMatterCrl.verify(raw,issuer,now,proof.stamp.copy(number=proof.stamp.number+BigInteger.ONE))}
        assertFails{DirectMatterCrl.verify(raw,issuer,now,proof.stamp.copy(digest="different"))}
        assertFails{DirectMatterCrl.verify(raw,issuer,now,proof.stamp.copy(thisUpdate=now+1))}
        assertEquals(proof.stamp,DirectMatterCrl.verify(raw,issuer,now,proof.stamp).stamp)
    }
}

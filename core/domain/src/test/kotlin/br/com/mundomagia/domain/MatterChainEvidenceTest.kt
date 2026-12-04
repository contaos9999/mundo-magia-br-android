package br.com.mundomagia.domain

import java.util.Base64
import org.junit.Test
import kotlin.test.*

class MatterChainEvidenceTest {
    // Signed synthetic public certificates and CRLs; not production trust material.
    private val rows=mapOf(
        "dac.der" to "MIIBtzCCAV2gAwIBAgIBAzAKBggqhkjOPQQDAjApMREwDwYDVQQDDAhUZXN0IFBBSTEUMBIGCisGAQQBgqJ8AgEMBDEyMzQwHhcNMjUxMjI5MDAwMDAwWhcNMjYwMTA0MDAwMDAwWjA/MREwDwYDVQQDDAhUZXN0IERBQzEUMBIGCisGAQQBgqJ8AgEMBDEyMzQxFDASBgorBgEEAYKifAICDAQwMDA3MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEc5Bz0+wEnQc+Nsxd3ZOjKplD3lYquGKRYA+xdFws8cCZvnOHyDAtvI/V2XATE1MMsV6hqDoWH4nRRVrhQUQaTaNgMF4wDAYDVR0TAQH/BAIwADAOBgNVHQ8BAf8EBAMCB4AwHQYDVR0OBBYEFDsYbYgs0YUb9xs8s7uzri3ziSguMB8GA1UdIwQYMBaAFCIILCWBMRhmU0GMdvfIeIlz4+sHMAoGCCqGSM49BAMCA0gAMEUCIQChPWIO23J6/p4/Dyma+NnOis0J7l71HDlL9NFA/dqJ0gIgJN+kT76LclTfwzNwHrSmKdr0B38DcHn6DU6udDF9AVk=",
        "pai-revoked.crl" to "MIH4MIGfAgEBMAoGCCqGSM49BAMCMCkxETAPBgNVBAMMCFRlc3QgUEFJMRQwEgYKKwYBBAGConwCAQwEMTIzNBcNMjUxMjMxMDAwMDAwWhcNMjYwMTAyMDAwMDAwWjAUMBICAQMXDTI1MTIzMTIyMDAwMFqgLzAtMB8GA1UdIwQYMBaAFCIILCWBMRhmU0GMdvfIeIlz4+sHMAoGA1UdFAQDAgEHMAoGCCqGSM49BAMCA0gAMEUCIQD1v7fzFLN4GwBqpqZAaHP+cSGRzgVw+3mzEqIJq6ZbhAIgfDRhy4h5Pn3WhS8/qNzjLRhtjIi5j5avgI9AvY21rFQ=",
        "pai.crl" to "MIHiMIGJAgEBMAoGCCqGSM49BAMCMCkxETAPBgNVBAMMCFRlc3QgUEFJMRQwEgYKKwYBBAGConwCAQwEMTIzNBcNMjUxMjMxMDAwMDAwWhcNMjYwMTAyMDAwMDAwWqAvMC0wHwYDVR0jBBgwFoAUIggsJYExGGZTQYx298h4iXPj6wcwCgYDVR0UBAMCAQcwCgYIKoZIzj0EAwIDSAAwRQIhAIT2hRj9MDmsAVnDqi62/AAIfpMJDEM5S1W6gknt5Qh6AiADy86tFpDsa9bMUfqXOJYYcZxleld8nzwNM1TMa18JcA==",
        "pai.der" to "MIIBkjCCATegAwIBAgIBAjAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhUZXN0IFBBQTAeFw0yNTEyMjkwMDAwMDBaFw0yNjAxMDQwMDAwMDBaMCkxETAPBgNVBAMMCFRlc3QgUEFJMRQwEgYKKwYBBAGConwCAQwEMTIzNDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABMDvxhGQsvmI3nmbBkaqGvBgPjTQKQf6g62lDoyZSLnEPX/rXlYL+B+v0lUbc7nAIZsSnBPJcNXx3vukpBZrrIejZjBkMBIGA1UdEwEB/wQIMAYBAf8CAQAwDgYDVR0PAQH/BAQDAgEGMB0GA1UdDgQWBBQiCCwlgTEYZlNBjHb3yHiJc+PrBzAfBgNVHSMEGDAWgBTAu0hISRpdJkMtQPKCvxL88OTYujAKBggqhkjOPQQDAgNJADBGAiEAp287BmOWyX7H/lWEsOGl6cPT63Vim8yBfWAeFeh+4zQCIQDQ03iBlx620H5AaC4iD3lHBjwN3vHwOp3hcjCwLUKzpQ==",
        "root-revoked.crl" to "MIHhMIGJAgEBMAoGCCqGSM49BAMCMBMxETAPBgNVBAMMCFRlc3QgUEFBFw0yNTEyMzEwMDAwMDBaFw0yNjAxMDIwMDAwMDBaMBQwEgIBAhcNMjUxMjMxMjIwMDAwWqAvMC0wHwYDVR0jBBgwFoAUwLtISEkaXSZDLUDygr8S/PDk2LowCgYDVR0UBAMCAQcwCgYIKoZIzj0EAwIDRwAwRAIgMWDfC3AxiQ2+ycPzoifPRr7S7Kw9Lcflspv5xxGUPb4CIHcQf5A7qa1I5OwyjzuKZxt5kjUCvDkHOXETS3OZEhB3",
        "root.crl" to "MIHLMHMCAQEwCgYIKoZIzj0EAwIwEzERMA8GA1UEAwwIVGVzdCBQQUEXDTI1MTIzMTAwMDAwMFoXDTI2MDEwMjAwMDAwMFqgLzAtMB8GA1UdIwQYMBaAFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MAoGA1UdFAQDAgEHMAoGCCqGSM49BAMCA0gAMEUCIAOVTT62XKRzB9QJ2h9mr4TaKnMSQWeeSnn1S2RvGEPiAiEAvSjMbD5jMW0p5LEm8UJWqYKzzeIWo1DiM1848bbwZS4=",
        "root.der" to "MIIBejCCASGgAwIBAgIBATAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhUZXN0IFBBQTAeFw0yNTEyMjkwMDAwMDBaFw0yNjAxMDQwMDAwMDBaMBMxETAPBgNVBAMMCFRlc3QgUEFBMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEliwCVuU+wmdX9zDSWYv64QY6zGpUL6mUttfCSmH8Dxv11XhUy3+z55H0j3jMQiB8/P0E/id6xJ/H/26cyoRzI6NmMGQwEgYDVR0TAQH/BAgwBgEB/wIBATAOBgNVHQ8BAf8EBAMCAQYwHQYDVR0OBBYEFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MB8GA1UdIwQYMBaAFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MAoGCCqGSM49BAMCA0cAMEQCIBxDX++7oUrfCAtvxRf0vdcRTsFn9z+1DBQGlnp/IAeKAiA1MSERApEldKPMX+uC100VmQNJBcqS61k4+1ReeZjhLA==",
        "wrong.der" to "MIIBvTCCAWKgAwIBAgIBBDAKBggqhkjOPQQDAjApMREwDwYDVQQDDAhUZXN0IFBBSTEUMBIGCisGAQQBgqJ8AgEMBDEyMzQwHhcNMjUxMjI5MDAwMDAwWhcNMjYwMTA0MDAwMDAwWjBEMRYwFAYDVQQDDA1Xcm9uZyBWSUQgREFDMRQwEgYKKwYBBAGConwCAQwEMTIzNTEUMBIGCisGAQQBgqJ8AgIMBDAwMDcwWTATBgcqhkjOPQIBBggqhkjOPQMBBwNCAARzkHPT7ASdBz42zF3dk6MqmUPeViq4YpFgD7F0XCzxwJm+c4fIMC28j9XZcBMTUwyxXqGoOhYfidFFWuFBRBpNo2AwXjAMBgNVHRMBAf8EAjAAMA4GA1UdDwEB/wQEAwIHgDAdBgNVHQ4EFgQUOxhtiCzRhRv3Gzyzu7OuLfOJKC4wHwYDVR0jBBgwFoAUIggsJYExGGZTQYx298h4iXPj6wcwCgYIKoZIzj0EAwIDSQAwRgIhAOaXTpFHjjgiHpaj0FMM+xyKdRdXOYp3AOypjBhffIngAiEA6+MuZkPfs4l+U+faVRY31D0qbQQRWZbf1NXo2Soos6s="
    )
    @Test fun exactDeviceChainAndClockAreRequired(){
        val now=1767225600000L;val elapsed=100L
        fun raw(n:String)=Base64.getDecoder().decode(rows.getValue(n))
        val root=DirectMatterCrl.certificate(raw("root.der"));val pai=DirectMatterCrl.certificate(raw("pai.der"))
        val rp=DirectMatterCrl.verify(raw("root.crl"),root,now);val pp=DirectMatterCrl.verify(raw("pai.crl"),pai,now)
        fun review(r:DirectMatterCrl.Proof=rp,p:DirectMatterCrl.Proof=pp)=MatterChainEvidence.fromReviewedDirectChain(root,pai,r,p,0x1234,7,now,elapsed)
        val e=review();val d=raw("dac.der");val i=raw("pai.der")
        assertTrue(e.checkDevice(d,i,now,elapsed));assertFalse(e.checkDevice(raw("wrong.der"),i,now,elapsed));assertFalse(e.checkDevice(d,d,now,elapsed))
        assertFalse(e.checkDevice(d,i,now+300001,elapsed+300001));assertFalse(e.checkDevice(d,i,now+31000,elapsed));assertFalse(e.checkDevice(d,i,now-1,elapsed))
        assertFails{review(DirectMatterCrl.verify(raw("root-revoked.crl"),root,now))}
        assertFalse(review(p=DirectMatterCrl.verify(raw("pai-revoked.crl"),pai,now)).checkDevice(d,i,now,elapsed))
        assertFails{review(pp,rp)}
        val id=DirectMatterCrl.subjectKeyId(root).chunked(2).map{it.toInt(16).toByte()}.toByteArray()
        assertContentEquals(raw("root.der"),e.rootFor(id,now,elapsed));assertNull(e.rootFor(ByteArray(20),now,elapsed))
    }
}

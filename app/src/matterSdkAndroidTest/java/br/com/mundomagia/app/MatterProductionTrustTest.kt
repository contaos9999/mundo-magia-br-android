package br.com.mundomagia.app

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.DirectMatterCrl
import br.com.mundomagia.domain.MatterRevocationLedger
import java.net.Inet4Address
import java.net.InetAddress
import java.security.KeyStore
import java.util.Base64
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MatterProductionTrustTest {
    private val root=Base64.getDecoder().decode("MIIBejCCASGgAwIBAgIBATAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhUZXN0IFBBQTAeFw0yNTEyMjkwMDAwMDBaFw0yNjAxMDQwMDAwMDBaMBMxETAPBgNVBAMMCFRlc3QgUEFBMFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEliwCVuU+wmdX9zDSWYv64QY6zGpUL6mUttfCSmH8Dxv11XhUy3+z55H0j3jMQiB8/P0E/id6xJ/H/26cyoRzI6NmMGQwEgYDVR0TAQH/BAgwBgEB/wIBATAOBgNVHQ8BAf8EBAMCAQYwHQYDVR0OBBYEFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MB8GA1UdIwQYMBaAFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MAoGCCqGSM49BAMCA0cAMEQCIBxDX++7oUrfCAtvxRf0vdcRTsFn9z+1DBQGlnp/IAeKAiA1MSERApEldKPMX+uC100VmQNJBcqS61k4+1ReeZjhLA==")
    private val pai=Base64.getDecoder().decode("MIIBkjCCATegAwIBAgIBAjAKBggqhkjOPQQDAjATMREwDwYDVQQDDAhUZXN0IFBBQTAeFw0yNTEyMjkwMDAwMDBaFw0yNjAxMDQwMDAwMDBaMCkxETAPBgNVBAMMCFRlc3QgUEFJMRQwEgYKKwYBBAGConwCAQwEMTIzNDBZMBMGByqGSM49AgEGCCqGSM49AwEHA0IABMDvxhGQsvmI3nmbBkaqGvBgPjTQKQf6g62lDoyZSLnEPX/rXlYL+B+v0lUbc7nAIZsSnBPJcNXx3vukpBZrrIejZjBkMBIGA1UdEwEB/wQIMAYBAf8CAQAwDgYDVR0PAQH/BAQDAgEGMB0GA1UdDgQWBBQiCCwlgTEYZlNBjHb3yHiJc+PrBzAfBgNVHSMEGDAWgBTAu0hISRpdJkMtQPKCvxL88OTYujAKBggqhkjOPQQDAgNJADBGAiEAp287BmOWyX7H/lWEsOGl6cPT63Vim8yBfWAeFeh+4zQCIQDQ03iBlx620H5AaC4iD3lHBjwN3vHwOp3hcjCwLUKzpQ==")
    private val rootCrl=Base64.getDecoder().decode("MIHLMHMCAQEwCgYIKoZIzj0EAwIwEzERMA8GA1UEAwwIVGVzdCBQQUEXDTI1MTIzMTAwMDAwMFoXDTI2MDEwMjAwMDAwMFqgLzAtMB8GA1UdIwQYMBaAFMC7SEhJGl0mQy1A8oK/Evzw5Ni6MAoGA1UdFAQDAgEHMAoGCCqGSM49BAMCA0gAMEUCIAOVTT62XKRzB9QJ2h9mr4TaKnMSQWeeSnn1S2RvGEPiAiEAvSjMbD5jMW0p5LEm8UJWqYKzzeIWo1DiM1848bbwZS4=")
    private val paiCrl=Base64.getDecoder().decode("MIHiMIGJAgEBMAoGCCqGSM49BAMCMCkxETAPBgNVBAMMCFRlc3QgUEFJMRQwEgYKKwYBBAGConwCAQwEMTIzNBcNMjUxMjMxMDAwMDAwWhcNMjYwMTAyMDAwMDAwWqAvMC0wHwYDVR0jBBgwFoAUIggsJYExGGZTQYx298h4iXPj6wcwCgYDVR0UBAMCAQcwCgYIKoZIzj0EAwIDSAAwRQIhAIT2hRj9MDmsAVnDqi62/AAIfpMJDEM5S1W6gknt5Qh6AiADy86tFpDsa9bMUfqXOJYYcZxleld8nzwNM1TMa18JcA==")
    private val revokedPaiCrl=Base64.getDecoder().decode("MIHhMIGJAgEBMAoGCCqGSM49BAMCMBMxETAPBgNVBAMMCFRlc3QgUEFBFw0yNTEyMzEwMDAwMDBaFw0yNjAxMDIwMDAwMDBaMBQwEgIBAhcNMjUxMjMxMjIwMDAwWqAvMC0wHwYDVR0jBBgwFoAUwLtISEkaXSZDLUDygr8S/PDk2LowCgYDVR0UBAMCAQcwCgYIKoZIzj0EAwIDRwAwRAIgMWDfC3AxiQ2+ycPzoifPRr7S7Kw9Lcflspv5xxGUPb4CIHcQf5A7qa1I5OwyjzuKZxt5kjUCvDkHOXETS3OZEhB3")
    private val now=1767225600000L
    @Test fun directPointRequiresExactIssuerAndCompleteHttpsScope(){
        val cert=DirectMatterCrl.certificate(pai)
        val pem="-----BEGIN CERTIFICATE-----\n"+Base64.getMimeEncoder().encodeToString(pai)+"\n-----END CERTIFICATE-----"
        fun row()=JSONObject().put("issuerSubjectKeyID",DirectMatterCrl.subjectKeyId(cert)).put("isPAA",false)
            .put("revocationType",1).put("schemaVersion",0).put("vid",0x1234).put("pid",0)
            .put("crlSignerDelegator","").put("dataDigest","").put("dataDigestType",0).put("dataFileSize","0")
            .put("crlSignerCertificate",pem).put("dataURL","https://matter-pki.coolkit.cc/pai.crl")
        val valid=row()
        assertSame(valid,MatterProductionTrust.directPoint(listOf(valid),cert,false,0x1234,7))
        for(bad in listOf(row().put("dataURL","http://matter-pki.coolkit.cc/pai.crl"),
            row().put("dataURL","https://localhost/pai.crl"),row().put("dataURL","https://matter-pki.coolkit.cc:444/pai.crl"),
            row().put("crlSignerDelegator","delegated"),row().put("pid",8),row().put("isPAA",true),
            row().put("crlSignerCertificate","-----BEGIN CERTIFICATE-----\n"+Base64.getEncoder().encodeToString(root)+"\n-----END CERTIFICATE-----"))){
            assertTrue(runCatching{MatterProductionTrust.directPoint(listOf(bad),cert,false,0x1234,7)}.isFailure)
        }
        assertTrue(runCatching{MatterProductionTrust.directPoint(listOf(valid,row()),cert,false,0x1234,7)}.isFailure)
    }
    @Test fun publicNetworkPolicyRejectsLocalAndReservedIpv4(){
        for(ip in listOf("127.0.0.1","192.168.1.1","10.0.0.1","172.16.0.1","169.254.169.254","100.64.1.1","198.18.0.1","224.0.0.1","0.0.0.0","192.0.2.1","203.0.113.1"))
            assertFalse(MatterProductionTrust.publicV4(InetAddress.getByName(ip) as Inet4Address))
        assertTrue(MatterProductionTrust.publicV4(InetAddress.getByName("8.8.8.8") as Inet4Address))
    }
    @Test fun authenticatedCrlHighWaterPersistsAndRejectsConflictingNumber(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="mmb_revocation_fixture_${UUID.randomUUID()}"
        val alias="br.com.mundomagia.$namespace"
        val prefs=context.getSharedPreferences(namespace,Context.MODE_PRIVATE)
        try{
            val r=DirectMatterCrl.certificate(root);val p=DirectMatterCrl.certificate(pai)
            val rp=DirectMatterCrl.verify(rootCrl,r,now);val pp=DirectMatterCrl.verify(paiCrl,p,now)
            val id=DirectMatterCrl.subjectKeyId(r);val pid=DirectMatterCrl.subjectKeyId(p)
            val rows=listOf(MatterRevocationLedger.Record(id,rp),MatterRevocationLedger.Record(pid,pp))
            val storage=MatterFabricStorage(context,namespace)
            assertTrue(storage.recordRevocationEvidence(rows,now))
            val snapshot=prefs.all.toMap()
            assertFalse(snapshot.values.any{it.toString().contains(rp.stamp.digest)||it.toString()==now.toString()})
            val reopened=MatterFabricStorage(context,namespace)
            val conflicting=DirectMatterCrl.verify(revokedPaiCrl,r,now)
            assertFalse(reopened.recordRevocationEvidence(listOf(MatterRevocationLedger.Record(id,conflicting),rows[1]),now))
            assertFalse(reopened.recordRevocationEvidence(rows,now-1))
            assertEquals(snapshot,prefs.all.toMap())
            assertEquals(rp.stamp,MatterRevocationLedger.decode(checkNotNull(reopened.get(MatterRevocationLedger.key(id)))))
            assertTrue(reopened.recordRevocationEvidence(rows,now))
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
        }
    }
}

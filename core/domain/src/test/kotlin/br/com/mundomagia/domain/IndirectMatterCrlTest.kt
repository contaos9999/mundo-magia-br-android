package br.com.mundomagia.domain

import java.time.Instant
import java.util.Base64
import org.junit.Test
import kotlin.test.*

class IndirectMatterCrlTest {
    // Public, synthetic signed X.509 fixtures; no private keys or production certificates.
    private val fixtures=checkNotNull(javaClass.getResourceAsStream("/matter-delegated-v1.txt")).bufferedReader().useLines{lines->
        lines.associate{it.substringBefore('=') to Base64.getDecoder().decode(it.substringAfter('='))}
    }
    private val now=Instant.parse("2026-01-01T00:00:00Z").toEpochMilli()
    private fun cert(name:String)=DirectMatterCrl.certificate(fixtures.getValue("$name.der"))
    private fun raw(name:String)=fixtures.getValue("$name.crl")
    private val authority=cert("authority")
    private val signer=cert("signer")
    private val target=cert("target")
    private val direct=DirectMatterCrl.verify(raw("direct"),authority,now)
    private fun proof(name:String,p:DirectMatterCrl.Proof=direct,ca:Boolean=false)=
        IndirectMatterCrl.verify(raw(name),authority,signer,p,"https://fixture.invalid/direct.crl",
            "https://fixture.invalid/indirect.crl",ca,now)

    @Test fun exactDistributionPointAndInheritedIssuer(){
        val good=proof("empty")
        assertTrue(good.covers(target,now))
        assertFalse(good.contains(target.serialNumber))
        assertFalse(proof("collision").contains(target.serialNumber))
        assertTrue(proof("inherited").contains(target.serialNumber))
        assertTrue(proof("both").contains(target.serialNumber))
        assertFalse(good.covers(cert("wrong-target"),now))
        assertFalse(proof("empty",ca=true).covers(target,now))
        assertFalse(good.fresh(now+600_000))
    }
    @Test fun rejectsInvalidSignaturesFreshnessExtensionsAndRevokedSigner(){
        for(name in listOf("expired","wrong-dp","delta","direct-mask","bad-critical","bad-issuer","duplicate","tampered"))
            assertFails(name){proof(name)}
        val revoked=DirectMatterCrl.verify(raw("direct-revoked"),authority,now)
        assertFails{proof("empty",revoked)}
        val directTarget=DirectMatterCrl.verify(raw("direct-target"),authority,now)
        assertTrue(proof("empty",directTarget).contains(target.serialNumber))
    }
    @Test fun delegatedEvidenceAndLedgerBindBothExactStamps(){
        val good=proof("empty")
        val coverage=MatterRevocationCoverage.delegated(direct,good)
        assertTrue(coverage.covers(target,now)&&!coverage.contains(target))
        val different=DirectMatterCrl.verify(raw("direct-target"),authority,now)
        assertFails{MatterRevocationCoverage.delegated(different,good)}
        val store=mutableMapOf<String,String>()
        store.putAll(MatterRevocationLedger.updates(MatterRevocationLedger.coherentRecords(coverage.records()),now,store::get))
        assertEquals(3,store.size)
        assertFails{MatterRevocationLedger.updates(listOf(MatterRevocationLedger.Record(direct.issuerKeyId,good)),now,store::get)}
        assertFails{MatterRevocationLedger.updates(MatterRevocationCoverage.delegated(direct,proof("collision")).records(),now,store::get)}
    }
}

package br.com.mundomagia.domain

import java.math.BigInteger
import org.junit.Test
import kotlin.test.*

class MatterRevocationLedgerTest {
    private val now=1767225600000L
    private val id="ab".repeat(20)
    private fun proof(n:Long=7,at:Long=now-100,digest:String="cd".repeat(32),issuer:String=id)=
        DirectMatterCrl.Proof(DirectMatterCrl.Stamp(BigInteger.valueOf(n),at,now+100,digest),"ef".repeat(32),issuer,emptySet())
    @Test fun persistsAndRejectsRegressionWithoutMutatingOldRecord(){
        val store=mutableMapOf<String,String>()
        fun update(p:DirectMatterCrl.Proof,wall:Long=now){store.putAll(MatterRevocationLedger.updates(listOf(MatterRevocationLedger.Record(id,p)),wall,store::get))}
        update(proof())
        val before=store.toMap()
        for(p in listOf(proof(6),proof(digest="ff".repeat(32)),proof(8,now-101))){assertFails{update(p)};assertEquals(before,store)}
        assertFails{update(proof(),now-1)};assertEquals(before,store)
        update(proof(8,now-10));assertEquals(BigInteger.valueOf(8),MatterRevocationLedger.decode(store.getValue(MatterRevocationLedger.key(id))).number)
        assertFails{update(proof(8,now-10),now+100)}
    }
    @Test fun coherentSharedRootAndMultiplePaiRecordsAreCommittedAsOneBatch(){
        val root=MatterRevocationLedger.Record(id,proof())
        val pai1=MatterRevocationLedger.Record("bc".repeat(20),proof(issuer="bc".repeat(20)))
        val pai2=MatterRevocationLedger.Record("de".repeat(20),proof(issuer="de".repeat(20)))
        val merged=MatterRevocationLedger.coherentRecords(listOf(root,pai1,root,pai2))
        assertEquals(listOf(root,pai1,pai2),merged)
        val store=mutableMapOf<String,String>()
        val changes=MatterRevocationLedger.updates(merged,now,store::get)
        assertEquals(4,changes.size)
        assertTrue(store.isEmpty())
        store.putAll(changes)
        val before=store.toMap()
        assertFails{MatterRevocationLedger.coherentRecords(listOf(root,root.copy(proof=proof(8))))}
        assertFails{MatterRevocationLedger.coherentRecords(List(17){root})}
        assertFails{MatterRevocationLedger.updates(listOf(root.copy(proof=proof(8)),pai1.copy(proof=proof(6,issuer=pai1.issuerKeyId)),pai2),now,store::get)}
        assertEquals(before,store)
        assertFails{MatterRevocationLedger.updates(merged,now+100,store::get)}
    }
    @Test fun rejectsProofAssignedToDifferentIssuerEvenOnEmptyLedger(){
        val other="bc".repeat(20)
        val wrong=MatterRevocationLedger.Record(other,proof())
        val store=mutableMapOf<String,String>()
        assertFails{MatterRevocationLedger.coherentRecords(listOf(wrong))}
        assertFails{MatterRevocationLedger.updates(listOf(wrong),now,store::get)}
        assertTrue(store.isEmpty())
        val valid=MatterRevocationLedger.Record(other,proof(issuer=other))
        store.putAll(MatterRevocationLedger.updates(listOf(valid),now,store::get))
        val before=store.toMap()
        assertFails{MatterRevocationLedger.updates(listOf(wrong),now,store::get)}
        assertEquals(before,store)
    }
    @Test fun rejectsMalformedOrDuplicateRecordsWithoutPartialUpdates(){
        val other="ef".repeat(20)
        val store=mutableMapOf(MatterRevocationLedger.key(other) to "corrupt")
        val records=listOf(MatterRevocationLedger.Record(id,proof()),MatterRevocationLedger.Record(other,proof(issuer=other)))
        assertFails{MatterRevocationLedger.updates(records,now,store::get)}
        assertEquals(1,store.size)
        assertFails{MatterRevocationLedger.updates(listOf(records.first(),records.first()),now,store::get)}
        assertFails{MatterRevocationLedger.key("../../invalid")}
        assertFails{MatterRevocationLedger.decode("1|07|1|2|"+"ab".repeat(32))}
        assertFails{MatterRevocationLedger.decode("1|-1|1|2|"+"ab".repeat(32))}
    }
}

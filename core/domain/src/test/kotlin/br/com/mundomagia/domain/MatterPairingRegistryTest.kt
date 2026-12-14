package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class MatterPairingRegistryTest {
    private val first=MatterPairingRegistry.Node(12,4742,7)
    private val second=MatterPairingRegistry.Node(23,4911,8)
    @Test fun pendingCannotBecomeOperationalWithoutMatchingConfirmation(){
        val pending=MatterPairingRegistry.begin(first,null,null)
        assertTrue(MatterPairingRegistry.nodes(null).isEmpty())
        assertFails{MatterPairingRegistry.begin(second,null,pending)}
        assertFails{MatterPairingRegistry.confirm(second,null,pending)}
        assertFails{MatterPairingRegistry.confirm(first,null,null)}
        val confirmed=MatterPairingRegistry.confirm(first,null,pending)
        assertEquals(listOf(first),MatterPairingRegistry.nodes(confirmed))
        assertFails{MatterPairingRegistry.begin(first,confirmed,null)}
        val pending2=MatterPairingRegistry.begin(second,confirmed,null)
        assertEquals(listOf(first,second),MatterPairingRegistry.nodes(MatterPairingRegistry.confirm(second,confirmed,pending2)))
    }
    @Test fun malformedDuplicateAndTestVendorRecordsAreRejected(){
        for(bad in listOf("01|4742|7","0|4742|7","12|65524|7","12|4742|0","12|4742|7\n12|4742|8","bad")){
            assertFails{MatterPairingRegistry.nodes(bad)}
        }
        val full=(1L..32L).map{MatterPairingRegistry.Node(it,4742,7)}.joinToString("\n",transform=MatterPairingRegistry::encode)
        assertFails{MatterPairingRegistry.begin(MatterPairingRegistry.Node(33,4742,7),full,null)}
    }

    @Test fun removalRequiresExactDurableTargetAndPreservesOtherNodes(){
        val raw=listOf(first,second).joinToString("\n",transform=MatterPairingRegistry::encode)
        val marker=MatterPairingRegistry.encode(first)
        assertEquals(first,MatterPairingRegistry.removalTarget(first.id,raw,null,null))
        assertFails{MatterPairingRegistry.removalTarget(second.id,raw,null,marker)}
        assertFails{MatterPairingRegistry.remainingAfterRemoval(first,raw,null,null)}
        assertEquals(listOf(second),MatterPairingRegistry.nodes(MatterPairingRegistry.remainingAfterRemoval(first,raw,null,marker)))
        assertEquals("",MatterPairingRegistry.remainingAfterRemoval(first,null,marker,marker))
        assertFails{MatterPairingRegistry.removalTarget(second.id,raw,marker,null)}
    }
}

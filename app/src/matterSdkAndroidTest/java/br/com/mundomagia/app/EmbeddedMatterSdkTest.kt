package br.com.mundomagia.app

import android.content.Context
import chip.devicecontroller.AttestationTrustStoreDelegate
import br.com.mundomagia.domain.MatterPairingRegistry
import br.com.mundomagia.domain.NativeMatterSceneTarget
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.security.KeyStore
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EmbeddedMatterSdkTest {
    @Test fun nativeControllerLibraryLoadsInsideMundoMagia(){
        // Throws on missing ABI, broken JNI registration or class dependency.
        EmbeddedMatterSdkProbe.load()
    }

    @Test fun opensAndroidFabricOnlyWhenAuthorized() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertFalse(EmbeddedMatterFabric.prepare(context) { false })
        assertTrue(EmbeddedMatterFabric.prepare(context) { true })
        assertTrue(EmbeddedMatterFabric.prepare(context) { true })
        assertFalse(EmbeddedMatterFabric.prepare(context) { false })
    }

    @Test fun bleProvisioningDeniesBeforeNativeSubmission(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val code="MT:invalid"
        val password="12345678".toCharArray()
        try{
            assertEquals(EmbeddedMatterFabric.PairOutcome.DENIED,EmbeddedMatterFabric.pairBleWifi(context,code,"Lab",password){false})
            assertEquals(EmbeddedMatterFabric.PairOutcome.DENIED,EmbeddedMatterFabric.pairBleWifi(context,code,"",password){true})
            assertEquals(EmbeddedMatterFabric.PairOutcome.DENIED,EmbeddedMatterFabric.pairBleThread(context,code,ByteArray(0)){true})
        }finally{password.fill('\u0000')}
    }

    @Test fun nativeSceneRouteRequiresGrantAndNeverFallsBack(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        assertTrue(NativeMatterSceneBridge.available())
        assertNull(EmbeddedMatterFabric.sceneFabricReference{false})
        assertTrue(EmbeddedMatterFabric.prepare(context){true})
        val reference=checkNotNull(EmbeddedMatterFabric.sceneFabricReference{true})
        val target=checkNotNull(NativeMatterSceneTarget.parse(reference,"1/1"))
        assertNull(NativeMatterSceneBridge.read(context,target){false})
        assertFalse(NativeMatterSceneBridge.write(context,target,true){false})
        // Different fabric and a node not in this fabric cannot dispatch.
        val other=if(reference=="matter-fabric:1")"matter-fabric:2" else "matter-fabric:1"
        val wrong=checkNotNull(NativeMatterSceneTarget.parse(other,"1/1"))
        assertFalse(NativeMatterSceneBridge.write(context,wrong,true){true})
        assertNull(NativeMatterSceneBridge.read(context,target){true})
    }

    @Test fun trustStoreWithoutExplicitRevocationEvidenceDeniesByDefault() {
        val store = AttestationTrustStoreDelegate { null }
        assertFalse(store.hasCurrentRevocationEvidence(ByteArray(0), ByteArray(0)))
        assertFalse(store.hasCurrentRevocationEvidence(ByteArray(256), ByteArray(256)))
        assertNull(store.getProductAttestationAuthorityCert(ByteArray(20)))
    }

    @Test fun discoveryRequiresAuthorizationEvenWhenFabricAlreadyExists(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        assertTrue(EmbeddedMatterFabric.prepare(context){true})
        assertNull(EmbeddedMatterFabric.discover(context){false})
    }

    @Test fun fabricCredentialsAreEncryptedPersistentAndBoundToTheRecord() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val namespace = "mmb_fabric_fixture_${UUID.randomUUID()}"
        val preferences = context.getSharedPreferences(namespace, Context.MODE_PRIVATE)
        val alias = "br.com.mundomagia.$namespace"
        try {
            val first = MatterFabricStorage(context, namespace)
            val identity = first.fabricIdentity()
            val reopened = MatterFabricStorage(context, namespace)
            val recovered = reopened.fabricIdentity()
            assertEquals(identity.id, recovered.id)
            assertArrayEquals(identity.ipk, recovered.ipk)
            val oldKey = identity.ipk.clone()
            identity.ipk.fill(0)
            recovered.ipk.fill(0)
            assertArrayEquals(oldKey, reopened.fabricIdentity().ipk)
            oldKey.fill(0)

            first.set("matter:test", "emulator fixture")
            assertEquals("emulator fixture", reopened.get("matter:test"))
            val ciphertext = preferences.getString("matter:test", null)
            assertNotNull(ciphertext)
            assertFalse(ciphertext.orEmpty().contains("emulator fixture"))
            assertTrue(preferences.edit().putString("matter:other", ciphertext).commit())
            assertThrows(IllegalStateException::class.java) { reopened.get("matter:other") }
            assertFalse(reopened.healthy())
            assertThrows(IllegalStateException::class.java) { reopened.get("matter:test") }
        } finally {
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply { load(null); deleteEntry(alias) }
        }
    }


    @Test fun pendingPairIsEncryptedDurableAndRequiresExactConfirmation(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val namespace="mmb_pair_fixture_${UUID.randomUUID()}"
        val prefs=context.getSharedPreferences(namespace,Context.MODE_PRIVATE)
        val alias="br.com.mundomagia.$namespace"
        try{
            val first=MatterPairingRegistry.Node(12345,4742,7)
            val other=MatterPairingRegistry.Node(23456,4911,8)
            val storage=MatterFabricStorage(context,namespace)
            assertTrue(storage.beginPair(first))
            assertTrue(storage.pairedNodes().isEmpty())
            assertFalse(prefs.getString(MatterPairingRegistry.PENDING,"")!!.contains("12345|4742|7"))
            val reopened=MatterFabricStorage(context,namespace)
            assertEquals(first,reopened.pendingPair())
            assertFalse(reopened.beginPair(other))
            assertTrue(reopened.confirmPair(first))
            assertNull(storage.pendingPair())
            assertEquals(listOf(first),storage.pairedNodes())
            assertTrue(storage.beginPair(other))
            assertEquals(listOf(first),MatterFabricStorage(context,namespace).pairedNodes())
            assertNull(storage.beginRemoval(first.id)) // another pending pair is unresolved
            assertEquals(other,storage.beginRemoval(other.id))
            assertEquals(other,MatterFabricStorage(context,namespace).pendingRemoval())
            assertTrue(storage.confirmRemoval(other))
            assertNull(storage.pendingPair())
            assertNull(storage.pendingRemoval())
            assertEquals(listOf(first),storage.pairedNodes())
            assertEquals(first,storage.beginRemoval(first.id))
            assertTrue(storage.confirmRemoval(first))
            assertTrue(storage.pairedNodes().isEmpty())
        }finally{
            context.deleteSharedPreferences(namespace)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry(alias)}
        }
    }
}

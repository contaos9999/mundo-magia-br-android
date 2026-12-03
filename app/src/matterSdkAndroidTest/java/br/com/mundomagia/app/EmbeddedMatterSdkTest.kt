package br.com.mundomagia.app

import android.content.Context
import chip.devicecontroller.AttestationTrustStoreDelegate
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

}

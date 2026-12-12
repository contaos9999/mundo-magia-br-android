package br.com.mundomagia.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class WandBindingVaultTest{
    @Test fun localAssociationRequiresAuthorizationRejectsConflictsAndRevokesModelScope(){
        val context=ApplicationProvider.getApplicationContext<Context>()
        val ns="wand-test-"+UUID.randomUUID()
        val store=WandBindingVault(context,ns)
        val a="12:34:56:78:9A:BC";val b="12:34:56:78:9A:BD"
        val p=UUID.randomUUID().toString();val q=UUID.randomUUID().toString()
        try{
            assertNull(store.bind(a,p,false){true})
            assertNull(store.bind(a,p,true){false})
            val first=checkNotNull(store.bind(a,p,true){true})
            assertEquals(first,WandBindingVault(context,ns).read(a.lowercase()))
            assertNull(store.bind(a,q,true){true})
            assertNull(store.bind(b,p,true){true})
            assertNull(store.read(b))
            assertFalse(store.revoke(p,false){true})
            assertFalse(store.revoke(p,true){false})
            assertTrue(context.getSharedPreferences(ns,Context.MODE_PRIVATE).all.none{(k,v)->k.contains(a)||v.toString().contains(a)})
            assertTrue(store.revoke(p,true){true})
            assertNull(store.read(a))
            val next=checkNotNull(store.bind(b,p,true){true})
            assertNotEquals(first.modelScope,next.modelScope)
        }finally{
            context.deleteSharedPreferences(ns)
            KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("mundomagia.wand.binding."+ns)}
        }
    }
}

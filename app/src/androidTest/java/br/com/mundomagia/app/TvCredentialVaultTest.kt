package br.com.mundomagia.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class TvCredentialVaultTest{
    @Test fun encryptedBoundCredentialsAndRevocationRejectStaleWrite(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val fp=UUID.randomUUID().toString().replace("-","").repeat(2)
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.21",fp))
        val other=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.22",fp))
        val v=TvCredentialVault(ctx);val secret="local-fixture-secret".toCharArray()
        try{
            val g=v.generation(target)
            assertFalse(v.save(target,secret,false,g))
            assertTrue(v.save(target,secret,true,g))
            assertNull(v.read(target,false))
            assertArrayEquals(secret,TvCredentialVault(ctx).read(target,true))
            assertNull(v.read(other,true))
            assertFalse(ctx.getSharedPreferences("tv_pairing_private",Context.MODE_PRIVATE).all.values.any{it.toString().contains(String(secret))})
            assertFalse(v.revoke(target,false))
            assertTrue(v.revoke(target,true))
            assertNull(v.read(target,true))
            assertFalse(v.save(target,secret,true,g))
        }finally{secret.fill('\u0000');v.revoke(target,true)}
    }

    @Test fun concurrentInstancesCannotRestoreRevokedCredentials(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val fp=UUID.randomUUID().toString().replace("-","").repeat(2)
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.23",fp))
        val first=TvCredentialVault(ctx);val second=TvCredentialVault(ctx)
        val secret="local-fixture-secret".toCharArray()
        val pool=Executors.newFixedThreadPool(2)
        try{
            repeat(8){
                val generation=first.generation(target)
                assertTrue(first.save(target,secret,true,generation))
                val start=CountDownLatch(1)
                val save=pool.submit<Boolean>{start.await();first.save(target,secret,true,generation)}
                val revoke=pool.submit<Boolean>{start.await();second.revoke(target,true)}
                start.countDown()
                save.get(30,TimeUnit.SECONDS)
                assertTrue(revoke.get(30,TimeUnit.SECONDS))
                assertEquals(generation+1,first.generation(target))
                assertFalse(second.save(target,secret,true,generation))
                assertNull(first.read(target,true))
            }
        }finally{
            pool.shutdownNow()
            secret.fill('\u0000')
            first.revoke(target,true)
        }
    }

    @Test fun centralRevocationAtPublicationCannotOverwriteStoredCredential(){
        val ctx=ApplicationProvider.getApplicationContext<Context>()
        val fp=UUID.randomUUID().toString().replace("-","").repeat(2)
        val target=checkNotNull(NativeTvEndpoint.parse(NativeTvBrand.LG_WEBOS,"192.168.100.24",fp))
        val vault=TvCredentialVault(ctx)
        val old="previous-local-fixture".toCharArray()
        val fresh="updated-local-fixture".toCharArray()
        val authority=ProtectedSessionAuthority{100L}
        val access=ProtectedScope.TV_PAIR
        val bound=protectedActionTarget("LG_WEBOS",target.ip,target.fingerprint,"","0")
        try{
            val generation=vault.generation(target)
            assertTrue(vault.save(target,old,true,generation))
            val first=checkNotNull(authority.issue(authority.generation(),access,bound,true,true))
            assertFalse(vault.saveWithDispatch(target,fresh,generation,{authority.allows(first,access,bound)}){
                publish->
                // Force revocation exactly after encryption and before publication.
                authority.revoke(first)
                authority.dispatch(first,access,bound,publish)
            })
            assertArrayEquals(old,vault.read(target,true))
            assertNull(vault.readWhileAuthorized(target){authority.allows(first,access,bound)})
            val second=checkNotNull(authority.issue(authority.generation(),access,bound,true,true))
            assertTrue(vault.saveWithDispatch(target,fresh,generation,{authority.allows(second,access,bound)}){
                publish->authority.dispatch(second,access,bound,publish)
            })
            authority.revoke(second)
            assertArrayEquals(fresh,vault.read(target,true))
            assertTrue(vault.revoke(target,true))
            assertNull(vault.read(target,true))
        }finally{
            authority.revokeAll();old.fill('\u0000');fresh.fill('\u0000');vault.revoke(target,true)
        }
    }
}

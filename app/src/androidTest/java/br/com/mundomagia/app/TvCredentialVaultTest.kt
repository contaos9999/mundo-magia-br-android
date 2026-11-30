package br.com.mundomagia.app
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.util.UUID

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
}

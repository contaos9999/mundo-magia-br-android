package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GatedJsonCallTest {
    @Test fun diagnosticAndIndependentMatterCannotDispatchRevokedGrant(){
        val a=ProtectedSessionAuthority{100L}
        val target=checkNotNull(ResidentialDiagnosticEndpoint.parse("https://192.168.100.25","switch.plug"))
        val bound=protectedActionTarget(target.base,target.entity,"READ")
        val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
        assertNull(a.issue(a.generation(),scope,bound,false,true))
        val g=checkNotNull(a.issue(a.generation(),scope,bound,true,true))
        val gate=HomeRequestGate(a,g,scope,bound)
        a.revoke(g)
        val calls=AtomicInteger()
        val fixture=OkHttpClient.Builder().addInterceptor{calls.incrementAndGet();error("Revoked call")}.build()
        val secret="diagnostic-fixture-token".toCharArray()
        try{
            assertNull(ResidentialDiagnostic.read(target,secret,{true},gate,fixture))
            assertTrue(runCatching{
                GatedJsonCall.execute(fixture,Request.Builder().url("https://192.168.100.25/").build(),{true},gate,1024)
            }.isFailure)
            assertEquals(0,calls.get())
        }finally{secret.fill('\u0000')}
        val m=checkNotNull(a.issue(a.generation(),ProtectedScope.MATTER_READ,"fixture",true,true))
        val mg=HomeRequestGate(a,m,ProtectedScope.MATTER_READ,"fixture")
        a.revoke(m)
        assertTrue(runCatching{IndependentMatterClient.discover("https://192.168.100.25","a".repeat(64),{true},mg)}.isFailure)
    }
}

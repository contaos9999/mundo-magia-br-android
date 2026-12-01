package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class ProtectedSessionAuthorityTest{
 @Test fun centralGenerationBindsScopeTargetPinAndMonotonicExpiry(){
    var now=100L
    val a=ProtectedSessionAuthority{now}
    val e=a.revokeAll()
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",false,true))
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,false))
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true,120001))
    val g=assertNotNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true,100))
    assertTrue(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:b"))
    assertFalse(a.allows(g,ProtectedScope.MATTER_READ,"light:a"))
    assertNull(a.issue(e,ProtectedScope.LAN_DUEL,"profile",true,true))
    now=99;assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    now=200;assertFalse(a.allows(g,ProtectedScope.MATTER_LIGHT,"light:a"))
    val next=a.revokeAll()
    assertNull(a.issue(e,ProtectedScope.MATTER_LIGHT,"light:a",true,true))
    val newer=assertNotNull(a.issue(next,ProtectedScope.LAN_DUEL,"profile",true,true))
    a.revoke(g);assertTrue(a.allows(newer,ProtectedScope.LAN_DUEL,"profile"))
    a.revokeAll();assertFalse(a.allows(newer,ProtectedScope.LAN_DUEL,"profile"))
 }
 @Test fun backgroundGrantIsRevokedBeforeUiRecomposition(){
    val a=ProtectedSessionAuthority{100}
    val g=assertNotNull(a.issue(a.generation(),ProtectedScope.LAN_DUEL,"profile",true,true))
    val ready=java.util.concurrent.CountDownLatch(1)
    val resume=java.util.concurrent.CountDownLatch(1)
    val pool=java.util.concurrent.Executors.newSingleThreadExecutor()
    try{
        val allowed=pool.submit<Boolean>{ready.countDown();resume.await();a.allows(g,ProtectedScope.LAN_DUEL,"profile")}
        assertTrue(ready.await(2,java.util.concurrent.TimeUnit.SECONDS))
        a.revokeAll();resume.countDown()
        assertFalse(allowed.get(2,java.util.concurrent.TimeUnit.SECONDS))
    }finally{resume.countDown();pool.shutdownNow()}
 }
}

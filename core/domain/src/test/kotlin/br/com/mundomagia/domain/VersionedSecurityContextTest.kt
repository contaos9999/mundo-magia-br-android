package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class VersionedSecurityContextTest {
    @Test fun invalidOldMissingAndForeignContextsCannotDispatchOrRegisterCancellation(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("profile-a")
        val scope=ProtectedScope.RESIDENTIAL_DIAGNOSTIC
        val target=protectedActionTarget("https://192.168.1.2","switch.plug","READ")
        val g=assertNotNull(a.issue(a.generation(),scope,target,true,true))
        val context=a.securityContext()
        val rejected=listOf(
            null to PolicyDecision.CONTEXT_UNAVAILABLE,
            context.copy(schemaVersion=0) to PolicyDecision.UNSUPPORTED_CONTEXT_VERSION,
            context.copy(schemaVersion=2) to PolicyDecision.UNSUPPORTED_CONTEXT_VERSION,
            context.copy(generation=-1) to PolicyDecision.INVALID_CONTEXT,
            context.copy(profileId="") to PolicyDecision.INVALID_CONTEXT,
            context.copy(profileId="profile-b") to PolicyDecision.STALE_CONTEXT,
            context.copy(generation=context.generation+1) to PolicyDecision.STALE_CONTEXT
        )
        for((input,decision) in rejected){
            assertEquals(decision,a.decisionForContext(g,scope,target,input))
            assertFalse(a.dispatchForContext(g,scope,target,input){fail("Rejected context dispatched")})
            assertNull(a.watchForContext(g,scope,target,input){fail("Rejected context registered")})
        }
        assertEquals(PolicyDecision.NO_GRANT,a.decisionForContext(null,scope,target,context))
        val other=ProtectedSessionAuthority{100L}
        other.bindProfile("profile-a")
        val foreign=assertNotNull(other.issue(other.generation(),scope,target,true,true))
        assertEquals(PolicyDecision.STALE_CONTEXT,a.decisionForContext(foreign,scope,target,context))
        assertEquals(PolicyDecision.ALLOW,a.decisionForContext(g,scope,target,context))
        var sent=0
        var cancelled=0
        val watch=assertNotNull(a.watchForContext(g,scope,target,context){cancelled++})
        assertTrue(a.dispatchForContext(g,scope,target,context){sent++;true})
        a.bindProfile("profile-b")
        assertEquals(1,cancelled)
        assertFalse(a.dispatchForContext(g,scope,target,context){sent++;true})
        assertEquals(1,sent)
        watch.close()
    }
    @Test fun cameraPolicyRequiresCurrentContextMotionPermissionAndForeground(){
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile("ar-fixture")
        val live=a.securityContext()
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),
            live.copy(generation=-1),live.copy(profileId="other"))){
            assertFalse(a.cameraAccessAllowed(bad,true,true,true))
        }
        assertFalse(a.cameraAccessAllowed(live,false,true,true))
        assertFalse(a.cameraAccessAllowed(live,true,false,true))
        assertFalse(a.cameraAccessAllowed(live,true,true,false))
        assertTrue(a.cameraAccessAllowed(live,true,true,true))
        a.revokeAll()
        assertFalse(a.cameraAccessAllowed(live,true,true,true))
        val refreshed=a.securityContext()
        assertTrue(a.cameraAccessAllowed(refreshed,true,true,true))
        a.bindProfile("other")
        assertFalse(a.cameraAccessAllowed(refreshed,true,true,true))
    }
}

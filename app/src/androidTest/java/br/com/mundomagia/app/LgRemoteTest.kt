package br.com.mundomagia.app
import br.com.mundomagia.domain.ProtectedScope
import br.com.mundomagia.domain.ProtectedSessionAuthority
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class LgRemoteTest {
    @Test fun powerRequestCannotUseAPairingGrant(){
        var now=100L
        val authority=ProtectedSessionAuthority{now}
        val pair=checkNotNull(authority.issue(authority.generation(),LgNativeRemote.scope(false),"tv",true,true))
        assertTrue(authority.allows(pair,ProtectedScope.TV_PAIR,"tv"))
        assertFalse(authority.dispatch(pair,LgNativeRemote.scope(true),"tv"){fail("pairing grant dispatched power");true})
        authority.revoke(pair)
        val power=checkNotNull(authority.issue(authority.generation(),LgNativeRemote.scope(true),"tv",true,true))
        assertTrue(authority.allows(power,ProtectedScope.TV_POWER,"tv"))
        assertFalse(authority.allows(power,ProtectedScope.TV_PAIR,"tv"))
        now+=30_000
        assertFalse(authority.allows(power,ProtectedScope.TV_POWER,"tv"))
    }
    @Test fun registrationAndPowerStateRequireMatchingResponses(){
        val good=JSONObject("""{"id":"register_0","type":"registered","payload":{"client-key":"key123"}}""")
        assertTrue(LgNativeRemote.registrationAccepted(good,""))
        assertTrue(LgNativeRemote.registrationAccepted(good,"key123"))
        assertFalse(LgNativeRemote.registrationAccepted(good,"other"))
        good.put("id","wrong");assertFalse(LgNativeRemote.registrationAccepted(good,""))
        val state=JSONObject("""{"id":"state_1","type":"response","payload":{"returnValue":true,"state":"Active"}}""")
        assertTrue(LgNativeRemote.activeResponse(state))
        state.getJSONObject("payload").put("returnValue",false);assertFalse(LgNativeRemote.activeResponse(state))
        assertEquals("ssap://system/turnOff",LgNativeRemote.request("off_2","ssap://system/turnOff").getString("uri"))
    }
}

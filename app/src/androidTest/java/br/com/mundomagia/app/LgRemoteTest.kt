package br.com.mundomagia.app
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class LgRemoteTest {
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

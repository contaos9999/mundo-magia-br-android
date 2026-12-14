package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SamsungRemoteTest{
    @Test fun acceptsOnlyMatchingConnectionAndToken(){
        val good=JSONObject("""{"event":"ms.channel.connect","data":{"id":"a","token":"123","clients":[{"id":"a","attributes":{"name":"client"}}]}}""")
        assertTrue(SamsungRemote.authorized(good,"client","123".toCharArray()))
        assertFalse(SamsungRemote.authorized(good,"other","123".toCharArray()))
        assertFalse(SamsungRemote.authorized(good,"client","124".toCharArray()))
        assertFalse(SamsungRemote.authorized(good,"client","1234".toCharArray()))
        good.put("event","ms.channel.unauthorized")
        assertFalse(SamsungRemote.authorized(good,"client","123".toCharArray()))
        val p=SamsungRemote.payload()
        assertEquals("ms.remote.control",p.getString("method"))
        assertEquals("KEY_POWEROFF",p.getJSONObject("params").getString("DataOfCmd"))
    }
}

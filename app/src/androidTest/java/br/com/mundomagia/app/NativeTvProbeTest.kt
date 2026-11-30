package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
@RunWith(AndroidJUnit4::class)
class NativeTvProbeTest{
    @Test fun restrictedEndpointAndSamsungResponse(){
        val pin="a".repeat(64)
        assertEquals(8002,NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2",pin)?.brand?.port)
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"8.8.8.8",pin))
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2:8001",pin))
        assertNull(NativeTvEndpoint.parse(NativeTvBrand.SAMSUNG,"192.168.1.2","invalid"))
        val j=JSONObject().put("device",JSONObject().put("type","Samsung SmartTV").put("PowerState","on"))
        assertEquals(NativeTvObservation.ON,NativeTvProbe.samsungState(j))
        j.getJSONObject("device").put("PowerState","unknown");assertEquals(NativeTvObservation.UNKNOWN,NativeTvProbe.samsungState(j))
        j.getJSONObject("device").put("type","other").put("PowerState","on");assertEquals(NativeTvObservation.UNKNOWN,NativeTvProbe.samsungState(j))
    }
}

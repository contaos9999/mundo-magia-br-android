package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ResidentialDiagnosticTest{
    @Test fun onlyReadEndpointsAndMatchingCapabilities(){
        val base="https://192.168.1.2:8123"
        val target=ResidentialDiagnosticEndpoint.parse(base,"switch.plug")!!
        assertNull(HomeEndpoint.parse(base,"switch.plug"))
        assertNull(ResidentialDiagnosticEndpoint.parse("https://8.8.8.8","switch.plug"))
        val good=JSONObject("""{"entity_id":"switch.plug","state":"on","attributes":{"device_class":"outlet"}}""")
        assertNotNull(ResidentialDiagnostic.parse(target,good))
        good.put("state","unavailable");assertNull(ResidentialDiagnostic.parse(target,good))
        good.put("state","on").put("entity_id","switch.other");assertNull(ResidentialDiagnostic.parse(target,good))
        val climate=ResidentialDiagnosticEndpoint.parse(base,"climate.room")!!
        val j=JSONObject("""{"entity_id":"climate.room","state":"cool","attributes":{"hvac_modes":["off","cool"]}}""")
        assertNotNull(ResidentialDiagnostic.parse(climate,j));j.put("state","heat");assertNull(ResidentialDiagnostic.parse(climate,j))
    }
}

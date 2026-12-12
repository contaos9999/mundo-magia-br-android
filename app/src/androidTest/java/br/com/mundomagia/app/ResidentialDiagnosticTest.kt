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

    @Test fun climateOnlyConfirmsConsistentTemperatureLimits() {
        val target = ResidentialDiagnosticEndpoint.parse("https://192.168.1.2:8123", "climate.room")!!
        val response = JSONObject("""{"entity_id":"climate.room","state":"cool","attributes":{"hvac_modes":["cool"],"min_temp":16,"max_temp":30,"temperature":22}}""")
        val attributes = response.getJSONObject("attributes")

        assertTrue(ResidentialDiagnostic.parse(target, response)!!.contains("16.0 a 30.0"))
        attributes.put("temperature", 31)
        assertNull(ResidentialDiagnostic.parse(target, response))

        attributes.remove("temperature")
        attributes.put("target_temp_low", 19).put("target_temp_high", 25)
        assertNotNull(ResidentialDiagnostic.parse(target, response))
        attributes.put("target_temp_low", 26)
        assertNull(ResidentialDiagnostic.parse(target, response))
        attributes.remove("target_temp_low")
        assertNull(ResidentialDiagnostic.parse(target, response))

        attributes.remove("target_temp_high")
        attributes.put("max_temp", 15)
        assertNull(ResidentialDiagnostic.parse(target, response))
        attributes.put("max_temp", "30")
        assertNull(ResidentialDiagnostic.parse(target, response))
        attributes.remove("max_temp")
        assertNull(ResidentialDiagnostic.parse(target, response))
    }
}

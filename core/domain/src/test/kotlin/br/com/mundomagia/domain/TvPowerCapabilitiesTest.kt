package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
class TvPowerCapabilitiesTest {
    @Test fun rejectsUnclassifiedUnsupportedOrUnknown(){
        assertNull(TvPowerCapabilities.observe("speaker",384,"off",true))
        assertNull(TvPowerCapabilities.observe("tv",256,"off",true))
        assertNull(TvPowerCapabilities.observe("tv",128,"unavailable",true))
        assertNull(TvPowerCapabilities.observe("tv",-1,"off",true))
        assertNull(TvPowerCapabilities.observe("tv",384,"standby",true))
        assertEquals(false,TvPowerCapabilities.observe("tv",384,"off",true))
        assertEquals(true,TvPowerCapabilities.observe("tv",384,"playing",false))
    }
}

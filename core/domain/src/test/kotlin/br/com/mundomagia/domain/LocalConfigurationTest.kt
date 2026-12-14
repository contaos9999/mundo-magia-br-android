package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*

class LocalPreferencesTest {
    @Test fun defaultsAndRoundTrip() {
        assertEquals(LocalPreferences(), PreferencesSchema.decode(null,null,null))
        assertEquals(LocalPreferences(false,Sensitivity.STRICT), PreferencesSchema.decode(1,false,"STRICT"))
        assertEquals("pt-BR",PreferencesSchema.decode(0,null,"invalid").language)
        assertEquals(Sensitivity.STANDARD,PreferencesSchema.decode(1,true,"bad").sensitivity)
    }
    @Test fun unsupportedVersionsDoNotDowngrade() {
        assertFailsWith<IllegalArgumentException> { PreferencesSchema.decode(2,true,"STANDARD") }
        assertFailsWith<IllegalArgumentException> { PreferencesSchema.decode(-1,true,"STANDARD") }
    }
    @Test fun thresholdsNeverBelowBaseline() { assertTrue(Sensitivity.entries.all{it.minConfidence >= 0.85}) }
}
class DiagnosticReportTest {
    @Test fun simulatorNeverReportsPhysicalValues() {
        val r=DiagnosticReport.create(DiagnosticMode.SIMULATOR,35,CasterKind.WAND,true,80,"1.2",2,133)
        assertEquals(ConnectionStage.NO_DEVICE,r.connection); assertNull(r.kind); assertNull(r.battery)
        assertNull(r.firmware);assertNull(r.scanError);assertNull(r.gattStatus);assertFalse(r.physicalVerification)
    }
    @Test fun rejectsArbitraryTextAndOutOfBoundsValues() {
        val r=DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,35,CasterKind.BOX,true,101,"AA:BB:CC:DD:EE:FF",-2,70000)
        assertEquals(ConnectionStage.NOTIFICATIONS_ENABLED,r.connection);assertNull(r.battery);assertNull(r.firmware);assertNull(r.scanError);assertNull(r.gattStatus);assertFalse(r.physicalVerification)
    }
    @Test fun acceptsOnlyStructuredDiagnosticFields() {
        val r=DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,35,CasterKind.WAND,true,80,"1.2.3",2,133)
        assertEquals(80,r.battery);assertEquals("1.2.3",r.firmware);assertEquals(2,r.scanError);assertEquals(133,r.gattStatus)
    }
}

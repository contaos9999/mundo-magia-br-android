package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class AdaptiveCalibrationTest {

    private val scope =
        AdaptiveCalibration.Scope("profile-a","wand-a",1)

    private fun calibration(bias: Double = 0.0) =
        PhysicalImuCalibration(
            listOf(bias,0.0,0.0),
            listOf(0.0,0.0,1000.0),
            10.0
        )

    private fun baseline() = assertNotNull(
        AdaptiveCalibration.create(
            scope,calibration(),1000
        )
    )

    @Test fun acceptsCompatibleCalibration() {
        assertTrue(AdaptiveCalibration.compatible(
            baseline(),scope,calibration(10.0),1100
        ))
    }

    @Test fun rejectsDifferentProfile() {
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope.copy(profileId="profile-b"),
            calibration(),1100
        ))
    }

    @Test fun rejectsDifferentWand() {
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope.copy(wandId="wand-b"),
            calibration(),1100
        ))
    }

    @Test fun rejectsDifferentConnection() {
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope.copy(connectionId=2),
            calibration(),1100
        ))
    }

    @Test fun rejectsInvalidTimeAndSchema() {
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope,calibration(),999
        ))
        assertFalse(AdaptiveCalibration.compatible(
            baseline().copy(schemaVersion=99),
            scope,calibration(),1100
        ))
    }

    @Test fun rejectsIncompatibleGravity() {
        val changed = calibration().copy(
            gravity=listOf(1000.0,0.0,0.0)
        )
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope,changed,1100
        ))
    }

    @Test fun rejectsIncompatibleSamplingInterval() {
        assertFalse(AdaptiveCalibration.compatible(
            baseline(),scope,
            calibration().copy(intervalMs=20.0),1100
        ))
    }

    @Test fun preventsCumulativeDrift() {
        val updated = assertNotNull(
            AdaptiveCalibration.refresh(
                baseline(),scope,calibration(60.0),1100
            )
        )
        assertNull(AdaptiveCalibration.refresh(
            updated,scope,calibration(120.0),1200
        ))
        assertEquals(
            calibration(),updated.originalCalibration
        )
    }

    @Test fun rejectsInvalidScope() {
        assertNull(AdaptiveCalibration.create(
            scope.copy(wandId=""),calibration(),1000
        ))
    }
}

package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MatterLightReportTest {
    private fun reply(on: Boolean, level: Int?, confirmed: Boolean) = JSONObject()
        .put("id", "lab-light").put("on", on).put("level", level ?: JSONObject.NULL)
        .put("confirmed", confirmed)

    @Test fun brokerResponseMustMatchLightIdentityAndRequestedState() {
        val report = MatterLightReport.parse(reply(true, 127, true), "lab-light")
        assertTrue(report.confirmDispatch("on", null).confirmed)
        assertTrue(report.confirmDispatch("level", 127).confirmed)
        assertFalse(report.confirmDispatch("level", 126).confirmed)
        assertFalse(report.confirmDispatch("off", null).confirmed)
        assertFalse(MatterLightReport.parse(reply(false, null, false), "lab-light").confirmDispatch("off", null).confirmed)
        assertTrue(runCatching { MatterLightReport.parse(reply(true, 127, true), "other-light") }.isFailure)
        assertTrue(runCatching { MatterLightReport.parse(reply(false, 127, true), "lab-light") }.isFailure)
        assertTrue(runCatching {
            MatterLightReport.parse(reply(true, 127, true).put("level", "127"), "lab-light")
        }.isFailure)
    }
}

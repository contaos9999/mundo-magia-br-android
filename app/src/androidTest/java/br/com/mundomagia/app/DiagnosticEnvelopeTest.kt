package br.com.mundomagia.app
import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class DiagnosticEnvelopeTest{
    @Test fun realAndSimulatedExportsCarryHashAndSanitizedProvenance(){
        val poison="token=example-secret; MAC=11:22:33:44:55:66; PIN=123456"
        val report=DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,33,CasterKind.entries.first(),true,82,poison,2,133)
        val simulated=DiagnosticReport.create(DiagnosticMode.SIMULATOR,33,CasterKind.entries.first(),true,82,poison,2,133)
        for(r in listOf(report,simulated)){
            val output=DiagnosticEnvelope.encode(r)
            val root=JSONObject(output);val payload=root.getString("payloadJson")
            val body=JSONObject(payload);val data=body.getJSONObject("report")
            val digest=MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
            assertEquals(digest,root.getString("payloadSha256"));assertTrue(DiagnosticEnvelope.verify(output))
            assertEquals(BuildConfig.APPLICATION_ID,body.getString("applicationId"))
            assertEquals(BuildConfig.VERSION_NAME,body.getString("versionName"))
            assertEquals(r.mode.name,data.getString("mode"))
            assertFalse(data.getBoolean("physicalVerification"))
            assertTrue(data.isNull("firmware"))
            assertFalse(output.contains(poison));assertFalse(output.contains("example-secret"));assertFalse(output.contains("11:22:33:44:55:66"))
            if(r.mode==DiagnosticMode.SIMULATOR){assertTrue(data.isNull("deviceKind"));assertTrue(data.isNull("scanError"))}
            root.put("payloadJson",payload+" ");assertFalse(DiagnosticEnvelope.verify(root.toString()))
        }
    }
}

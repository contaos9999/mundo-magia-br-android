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
    @Test fun m34DiagnosticConsumerRequiresCurrentVersionedContextForRealExport(){
        val a=ProtectedSessionAuthority{1000L}
        a.bindProfile("diagnostic-fixture")
        val live=a.securityContext()
        val report=DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,33,CasterKind.entries.first(),true,82,"token=synthetic",2,133)
        val raw=checkNotNull(DiagnosticEnvelope.encodeAuthorized(report,a,live))
        assertTrue(DiagnosticEnvelope.verify(raw))
        assertFalse(raw.contains("synthetic"))
        for(bad in listOf(null,live.copy(schemaVersion=0),live.copy(schemaVersion=2),live.copy(generation=-1),live.copy(profileId="other"))){
            assertNull(DiagnosticEnvelope.encodeAuthorized(report,a,bad))
            val output=java.io.ByteArrayOutputStream()
            assertFalse(DiagnosticEnvelope.writeAuthorized(output,raw,a,bad))
            assertEquals(0,output.size())
        }
        val ctx=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val file=java.io.File.createTempFile("context-diagnostic-",".json",ctx.cacheDir)
        try{
            assertTrue(file.outputStream().use{DiagnosticEnvelope.writeAuthorized(it,raw,a,live)})
            assertEquals(raw,file.readText())
            a.bindProfile("other")
            val output=java.io.ByteArrayOutputStream()
            assertFalse(DiagnosticEnvelope.writeAuthorized(output,raw,a,live))
            assertEquals(0,output.size())
            assertNull(DiagnosticEnvelope.encodeAuthorized(report,a,live))
        }finally{file.delete();a.revokeAll()}
    }

    @Test fun versionedDriverDiagnosticsDescribeDeclaredCapabilitiesAndRejectForgedFields(){
        fun report(kind:CasterKind?,mode:DiagnosticMode=DiagnosticMode.PHYSICAL_LAB,version:Int=2)=
            DiagnosticReport.create(mode,35,kind,true,82,"1.2.3",2,133,version)
        fun body(raw:String)=JSONObject(JSONObject(raw).getString("payloadJson")).getJSONObject("report")
        val wand=DiagnosticEnvelope.encode(report(CasterKind.WAND))
        val box=DiagnosticEnvelope.encode(report(CasterKind.BOX))
        val simulated=DiagnosticEnvelope.encode(report(CasterKind.WAND,DiagnosticMode.SIMULATOR))
        val missing=DiagnosticEnvelope.encode(report(null))
        for(raw in listOf(wand,box,simulated,missing))assertTrue(DiagnosticEnvelope.verify(raw))
        assertEquals(2,body(wand).getInt("schemaVersion"))
        assertEquals("caster-wand",body(wand).getString("driverId"))
        assertEquals(1,body(wand).getInt("protocolSchemaVersion"))
        assertEquals(82,body(wand).getInt("batteryPercent"))
        assertEquals("1.2.3",body(wand).getString("firmware"))
        assertEquals(2,body(wand).getInt("scanError"))
        assertEquals(133,body(wand).getInt("gattStatus"))
        fun actions(raw:String):Set<String>{
            val array=body(raw).getJSONArray("declaredDriverActions")
            return (0 until array.length()).map{array.getString(it)}.toSet()
        }
        assertTrue("IMU_START" in actions(wand))
        assertTrue("VIBRATION" in actions(wand))
        assertFalse("BOX_STATUS" in actions(wand))
        assertTrue("BOX_STATUS" in actions(box))
        assertFalse("IMU_START" in actions(box))
        assertFalse("VIBRATION" in actions(box))
        for(raw in listOf(simulated,missing)){
            assertTrue(body(raw).isNull("driverId"))
            assertTrue(body(raw).isNull("protocolSchemaVersion"))
            assertTrue(actions(raw).isEmpty())
        }
        val legacy=DiagnosticEnvelope.encode(report(CasterKind.WAND,version=1))
        assertTrue(DiagnosticEnvelope.verify(legacy))
        assertFalse(body(legacy).has("driverId"))
        fun forge(raw:String,field:String,value:Any):String {
            val root=JSONObject(raw)
            val payload=JSONObject(root.getString("payloadJson"))
            payload.getJSONObject("report").put(field,value)
            val serialized=payload.toString()
            val hash=MessageDigest.getInstance("SHA-256").digest(serialized.toByteArray(Charsets.UTF_8))
                .joinToString(""){"%02x".format(it.toInt() and 255)}
            return root.put("payloadJson",serialized).put("payloadSha256",hash).toString()
        }
        for(bad in listOf(forge(wand,"driverId","device-secret"),forge(wand,"protocolSchemaVersion",99),
            forge(box,"declaredDriverActions",org.json.JSONArray(listOf("VIBRATION"))),
            forge(simulated,"driverId","caster-wand"),forge(wand,"schemaVersion",99))){
            assertFalse(DiagnosticEnvelope.verify(bad))
            val out=java.io.ByteArrayOutputStream()
            assertTrue(runCatching{DiagnosticEnvelope.write(out,bad)}.isFailure)
            assertEquals(0,out.size())
        }
    }

    @Test fun realAndSimulatedExportsCarryHashAndSanitizedProvenance(){
        val poison="token=example-secret; MAC=11:22:33:44:55:66; PIN=123456"
        val report=DiagnosticReport.create(DiagnosticMode.PHYSICAL_LAB,33,CasterKind.entries.first(),true,82,poison,2,133)
        val simulated=DiagnosticReport.create(DiagnosticMode.SIMULATOR,33,CasterKind.entries.first(),true,82,poison,2,133)
        for(r in listOf(report,simulated)){
            val encoded=DiagnosticEnvelope.encode(r)
            val file=java.io.File.createTempFile("diagnostic-",".json",androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext.cacheDir)
            val output=try{file.outputStream().use{DiagnosticEnvelope.write(it,encoded)};file.readText(Charsets.UTF_8)}finally{file.delete()}
            assertEquals(encoded,output)
            val root=JSONObject(output);val payload=root.getString("payloadJson")
            val body=JSONObject(payload);val data=body.getJSONObject("report")
            val digest=MessageDigest.getInstance("SHA-256").digest(payload.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
            assertEquals(digest,root.getString("payloadSha256"));assertTrue(DiagnosticEnvelope.verify(output))
            assertEquals(BuildConfig.APPLICATION_ID,body.getString("applicationId"))
            assertEquals(BuildConfig.VERSION_NAME,body.getString("versionName"))
            assertEquals(r.mode.name,data.getString("mode"))
            assertFalse(data.getBoolean("physicalVerification"))
            assertTrue(data.isNull("firmware"))
            assertFalse(output.contains(poison));assertFalse(output.contains("example-secret"));assertFalse(output.contains("11:22:33:44:55:66"));assertFalse(output.contains("123456"))
            if(r.mode==DiagnosticMode.SIMULATOR){assertTrue(data.isNull("deviceKind"));assertTrue(data.isNull("scanError"))}
            root.put("payloadJson",payload+" ");assertFalse(DiagnosticEnvelope.verify(root.toString()))
            data.put("firmware",poison)
            val malicious=body.toString();root.put("payloadJson",malicious).put("payloadSha256",MessageDigest.getInstance("SHA-256").digest(malicious.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)})
            assertFalse(DiagnosticEnvelope.verify(root.toString()))
            val refused=java.io.ByteArrayOutputStream()
            assertTrue(runCatching{DiagnosticEnvelope.write(refused,root.toString())}.isFailure);assertEquals(0,refused.size())
        }
    }
}

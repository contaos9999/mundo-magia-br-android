package br.com.mundomagia.app
import br.com.mundomagia.domain.DiagnosticReport
import org.json.JSONObject
fun DiagnosticReport.toSanitizedJson():String = JSONObject().apply {
    put("schemaVersion",schemaVersion);put("mode",mode.name);put("androidApi",androidApi)
    put("connection",connection.name);put("deviceKind",kind?.name?:JSONObject.NULL)
    put("batteryPercent",battery?:JSONObject.NULL);put("firmware",firmware?:JSONObject.NULL)
    put("scanError",scanError?:JSONObject.NULL);put("gattStatus",gattStatus?:JSONObject.NULL)
    put("physicalVerification",physicalVerification)
}.toString(2)

/** SHA-256 detects accidental changes; this is not a cryptographic identity signature. */
object DiagnosticEnvelope{
    private fun sha(text:String)=java.security.MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
    fun encode(report:DiagnosticReport):String{
        val body=JSONObject().put("applicationId",BuildConfig.APPLICATION_ID)
            .put("versionName",BuildConfig.VERSION_NAME).put("versionCode",BuildConfig.VERSION_CODE)
            .put("report",JSONObject(report.toSanitizedJson())).toString()
        return JSONObject().put("envelopeVersion",1).put("payloadJson",body).put("payloadSha256",sha(body)).toString(2)
    }
    fun verify(raw:String):Boolean=runCatching{
        require(raw.length<=8192)
        val root=JSONObject(raw);require(root.keys().asSequence().toSet()==setOf("envelopeVersion","payloadJson","payloadSha256"))
        require(root.getInt("envelopeVersion")==1)
        val body=root.getString("payloadJson")
        val expected=root.getString("payloadSha256")
        require(expected.matches(Regex("[a-f0-9]{64}")))
        java.security.MessageDigest.isEqual(expected.toByteArray(),sha(body).toByteArray())
    }.getOrDefault(false)
}

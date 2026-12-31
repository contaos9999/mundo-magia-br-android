package br.com.mundomagia.app
import br.com.mundomagia.domain.*
import org.json.JSONObject
fun DiagnosticReport.toSanitizedJson():String {
    // Rebuild even a copied in-memory report through the strict sanitization boundary.
    val safe=DiagnosticReport.create(mode,androidApi,kind,connection==br.com.mundomagia.domain.ConnectionStage.NOTIFICATIONS_ENABLED,battery,firmware,scanError,gattStatus,schemaVersion,closings)
    return JSONObject().apply {
    put("schemaVersion",safe.schemaVersion);put("mode",safe.mode.name);put("androidApi",safe.androidApi)
    put("connection",safe.connection.name);put("deviceKind",safe.kind?.name?:JSONObject.NULL)
    put("batteryPercent",safe.battery?:JSONObject.NULL);put("firmware",safe.firmware?:JSONObject.NULL)
    put("scanError",safe.scanError?:JSONObject.NULL);put("gattStatus",safe.gattStatus?:JSONObject.NULL)
    put("physicalVerification",safe.physicalVerification)
    if(safe.schemaVersion>=2){
        val driver=safe.driver
        put("driverId",driver?.id?:JSONObject.NULL)
        put("protocolSchemaVersion",driver?.schemaVersion?:JSONObject.NULL)
        put("declaredDriverActions",org.json.JSONArray(LabAction.entries.filter { driver?.supports(it)==true }.map { it.name }))
    }
    if(safe.schemaVersion>=3)put("closings",org.json.JSONArray(safe.closings.map{
        JSONObject().put("reason",it.reason.name).put("at",it.at).put("error",it.error?:JSONObject.NULL).put("place",org.json.JSONArray(it.place))
    }))
}.toString(2)
}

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
    fun encodeAuthorized(report:DiagnosticReport,authority:ProtectedSessionAuthority,security:SecurityContext?):String?{
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY)return null
        val raw=encode(report)
        return raw.takeIf{authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY}
    }
    fun writeAuthorized(output:java.io.OutputStream,raw:String,authority:ProtectedSessionAuthority,security:SecurityContext?):Boolean{
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY||!verify(raw))return false
        if(authority.decisionForLocalContext(security)!=PolicyDecision.LOCAL_ONLY)return false
        write(output,raw);output.flush()
        return authority.decisionForLocalContext(security)==PolicyDecision.LOCAL_ONLY
    }
    fun write(output:java.io.OutputStream,raw:String){
        require(verify(raw)){"Invalid diagnostic envelope"}
        output.write(raw.toByteArray(Charsets.UTF_8))
    }
    fun verify(raw:String):Boolean=runCatching{
        require(raw.length<=8192)
        val root=JSONObject(raw);require(root.keys().asSequence().toSet()==setOf("envelopeVersion","payloadJson","payloadSha256"))
        require(root.getInt("envelopeVersion")==1)
        val body=root.getString("payloadJson")
        val expected=root.getString("payloadSha256")
        require(expected.matches(Regex("[a-f0-9]{64}")))
        require(java.security.MessageDigest.isEqual(expected.toByteArray(),sha(body).toByteArray()))
        val payload=JSONObject(body)
        require(payload.keys().asSequence().toSet()==setOf("applicationId","versionName","versionCode","report"))
        require(payload.getString("applicationId")==BuildConfig.APPLICATION_ID)
        require(payload.getString("versionName").matches(Regex("[A-Za-z0-9.\\-]{1,64}"))&&payload.getInt("versionCode")>0)
        val data=payload.getJSONObject("report")
        fun number(name:String):Int?=if(data.isNull(name))null else (data.get(name) as? Int ?: error("Invalid number"))
        fun value(name:String):String?=if(data.isNull(name))null else data.get(name) as? String ?: error("Invalid text")
        val safe=DiagnosticReport.create(
            br.com.mundomagia.domain.DiagnosticMode.valueOf(data.getString("mode")),data.getInt("androidApi"),
            value("deviceKind")?.let{br.com.mundomagia.domain.CasterKind.valueOf(it)},
            data.getString("connection")=="NOTIFICATIONS_ENABLED",number("batteryPercent"),value("firmware"),number("scanError"),number("gattStatus"),
            number("schemaVersion")?:error("Missing schema"),
            data.optJSONArray("closings")?.let{rows->List(rows.length()){rows.getJSONObject(it)}.map{row->
                val place=row.getJSONArray("place")
                br.com.mundomagia.domain.AppClosing.create(br.com.mundomagia.domain.AppClosingReason.valueOf(row.getString("reason")),row.getLong("at"),
                    if(row.isNull("error"))null else row.getString("error"),List(place.length()){place.getString(it)})
            }}.orEmpty()
        )
        val canonical=JSONObject(safe.toSanitizedJson())
        require(data.keys().asSequence().toSet()==canonical.keys().asSequence().toSet())
        require(data.keys().asSequence().all{
            val actual=data.get(it)
            val expectedValue=canonical.get(it)
            if(expectedValue is org.json.JSONArray)actual is org.json.JSONArray&&actual.toString()==expectedValue.toString()
            else actual==expectedValue
        })
        true
    }.getOrDefault(false)
}

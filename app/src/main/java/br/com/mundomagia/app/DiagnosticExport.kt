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

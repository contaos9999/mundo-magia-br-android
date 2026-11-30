package br.com.mundomagia.domain

enum class Sensitivity(val minConfidence: Double) { STANDARD(0.85), STRICT(0.90), VERY_STRICT(0.95) }
data class LocalPreferences(val sound: Boolean = true, val sensitivity: Sensitivity = Sensitivity.STANDARD, val reducedMotion:Boolean = false) {
    val language: String get() = "pt-BR"
}
object PreferencesSchema {
    const val VERSION = 1
    fun decode(version: Int?, sound: Boolean?, sensitivity: String?, reducedMotion:Boolean?=null): LocalPreferences {
        require(version == null || version == 0 || version == VERSION) { "Versão de preferências incompatível" }
        return LocalPreferences(sound ?: true, Sensitivity.entries.firstOrNull { it.name == sensitivity } ?: Sensitivity.STANDARD,reducedMotion?:false)
    }
}
enum class DiagnosticMode { PHYSICAL_LAB, SIMULATOR }
enum class ConnectionStage { NO_DEVICE, GATT_IDENTIFIED, NOTIFICATIONS_ENABLED }
data class DiagnosticReport private constructor(
    val schemaVersion: Int, val mode: DiagnosticMode, val androidApi: Int,
    val connection: ConnectionStage, val kind: CasterKind?, val battery: Int?,
    val firmware: String?, val scanError: Int?, val gattStatus: Int?,
    val physicalVerification: Boolean = false
) {
    companion object {
        fun create(mode: DiagnosticMode, androidApi: Int, kind: CasterKind?, subscribed: Boolean,
                   battery: Int?, firmware: String?, scanError: Int?, gattStatus: Int?): DiagnosticReport {
            val real = mode == DiagnosticMode.PHYSICAL_LAB
            val detected = if(real) kind else null
            val stage = when {
                detected == null -> ConnectionStage.NO_DEVICE
                subscribed -> ConnectionStage.NOTIFICATIONS_ENABLED
                else -> ConnectionStage.GATT_IDENTIFIED
            }
            return DiagnosticReport(1,mode,androidApi.coerceIn(1,999),stage,detected,
                battery?.takeIf { detected != null && it in 0..100 },
                firmware?.takeIf { detected != null && it.length <= 32 && it.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){0,7}")) },
                scanError?.takeIf { real && it in 1..255 },gattStatus?.takeIf { real && it in 0..65535 })
        }
    }
}

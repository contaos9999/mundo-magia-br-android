package br.com.mundomagia.domain

enum class Sensitivity(val minConfidence: Double) { STANDARD(0.85), STRICT(0.90), VERY_STRICT(0.95) }
data class LocalPreferences(val sound: Boolean = true, val sensitivity: Sensitivity = Sensitivity.STANDARD, val reducedMotion:Boolean = false, val narrationSound:Boolean = true, val spellSound:Boolean = true) {
    val language: String get() = "pt-BR"
}
object PreferencesSchema {
    const val VERSION = 1
    fun decode(version: Int?, sound: Boolean?, sensitivity: String?, reducedMotion:Boolean?=null, narrationSound:Boolean?=null, spellSound:Boolean?=null): LocalPreferences {
        require(version == null || version == 0 || version == VERSION) { "Versão de preferências incompatível" }
        return LocalPreferences(sound ?: true, Sensitivity.entries.firstOrNull { it.name == sensitivity } ?: Sensitivity.STANDARD,reducedMotion?:false,narrationSound?:true,spellSound?:true)
    }
}
/** M12 -> M27. Canonical typed settings after the producer has decoded the
 * supported persisted schema. This delivery never conveys physical authority. */
data class SceneEditorSettingsDelivery(val settings:LocalPreferences,val schemaVersion:Int=PreferencesSchema.VERSION){
    fun compatible()=schemaVersion==PreferencesSchema.VERSION&&settings.language=="pt-BR"
}
enum class DiagnosticMode { PHYSICAL_LAB, SIMULATOR }
enum class ConnectionStage { NO_DEVICE, GATT_IDENTIFIED, NOTIFICATIONS_ENABLED }
@ConsistentCopyVisibility
data class DiagnosticReport private constructor(
    val schemaVersion: Int, val mode: DiagnosticMode, val androidApi: Int,
    val connection: ConnectionStage, val kind: CasterKind?, val battery: Int?,
    val firmware: String?, val scanError: Int?, val gattStatus: Int?,
    val physicalVerification: Boolean = false, val closings: List<AppClosing> = emptyList()
) {
    /** Declared codec capabilities, not a hardware attestation. */
    val driver: DriverDescriptor? get() =
        kind?.takeIf { mode == DiagnosticMode.PHYSICAL_LAB }?.let {
            DriverRegistry.builtIn.resolve(setOf(it.uuid(1)))
        }
    companion object {
        const val CURRENT_SCHEMA = 3
        fun create(mode: DiagnosticMode, androidApi: Int, kind: CasterKind?, subscribed: Boolean,
                   battery: Int?, firmware: String?, scanError: Int?, gattStatus: Int?,
                   schemaVersion: Int = CURRENT_SCHEMA, closings: List<AppClosing> = emptyList()): DiagnosticReport {
            require(schemaVersion in 1..CURRENT_SCHEMA)
            val real = mode == DiagnosticMode.PHYSICAL_LAB
            val detected = if(real) kind else null
            val stage = when {
                detected == null -> ConnectionStage.NO_DEVICE
                subscribed -> ConnectionStage.NOTIFICATIONS_ENABLED
                else -> ConnectionStage.GATT_IDENTIFIED
            }
            return DiagnosticReport(schemaVersion,mode,androidApi.coerceIn(1,999),stage,detected,
                battery?.takeIf { detected != null && it in 0..100 },
                firmware?.takeIf { detected != null && it.length <= 32 && it.matches(Regex("[0-9]{1,3}(\\.[0-9]{1,3}){0,7}")) },
                scanError?.takeIf { real && it in 1..255 },gattStatus?.takeIf { real && it in 0..65535 },
                closings = closings.filter { real && schemaVersion >= 3 }.take(AppClosing.MAX).map { AppClosing.create(it.reason, it.at, it.error, it.place) })
        }
    }
}

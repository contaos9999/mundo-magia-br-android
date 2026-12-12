package br.com.mundomagia.domain

import java.util.UUID
import kotlin.math.*

enum class Source { REAL, SIMULATED }
enum class Context { LAB, TRAINING, HOME, GAME }
enum class Capability { LED, VIBRATION, BOX, POWER, VOLUME }
data class Envelope(val eventId: String = UUID.randomUUID().toString(), val sessionId: String, val profileId: String, val source: Source, val monotonicTimeMs: Long, val traceId: String = UUID.randomUUID().toString(), val schemaVersion: Int = 1)
data class Point(val x: Double, val y: Double, val t: Long)
/** In-process gesture candidate; an unknown/unsupported schema cannot confirm training. */
data class Candidate(val spellId: String?, val confidence: Double, val reason: String,
    val schemaVersion: Int = SCHEMA_VERSION) {
    companion object { const val SCHEMA_VERSION = 1 }
    fun hasSupportedSchema() = schemaVersion == SCHEMA_VERSION
    fun matches(gesture: LabGesture, threshold: Double): Boolean =
        hasSupportedSchema() && threshold in .85..1.0 &&
            confidence in threshold..1.0 && spellId == gesture.id
}
data class SpellConfirmed(val envelope: Envelope, val spellId: String, val confidence: Double, val context: Context)
data class Calibration(val offsetX: Double, val offsetY: Double, val valid: Boolean)
data class EffectIntent(val event: SpellConfirmed, val capability: Capability, val intensity: Int, val durationMs: Long)
interface EffectPort { fun render(intent: EffectIntent): Boolean; fun stop() }
interface WandTransport { fun disconnect(); fun capabilities(): Set<Capability> }

// Templates are synthetic and are NOT a claim of compatibility with the original wand.
object GestureEngine {
    private val templates = mapOf("lab.line.up" to listOf(0.0 to 0.0, 0.0 to 0.5, 0.0 to 1.0), "lab.line.right" to listOf(0.0 to 0.0, 0.5 to 0.0, 1.0 to 0.0))
    fun calibrate(samples: List<Point>): Calibration {
        if (samples.size < 5 || samples.any { !it.x.isFinite() || !it.y.isFinite() } || samples.zipWithNext().any { (a,b) -> b.t <= a.t }) return Calibration(0.0,0.0,false)
        val x = samples.map { it.x }.average(); val y = samples.map { it.y }.average()
        return Calibration(x,y,samples.all { hypot(it.x-x,it.y-y) <= 0.05 })
    }
    fun recognize(points: List<Point>, calibration: Calibration, touchComplete: Boolean, nowMs: Long): Candidate {
        fun unknown(reason: String) = Candidate(null,0.0,reason)
        if (!calibration.valid || !touchComplete || points.size < 3) return unknown("calibração/toque/amostras inválidos")
        if (points.any { !it.x.isFinite() || !it.y.isFinite() || it.t < 0 } || points.zipWithNext().any { (a,b) -> b.t <= a.t || b.t-a.t > 500 }) return unknown("quadro inválido")
        if (nowMs < points.last().t || nowMs-points.last().t > 500 || points.last().t-points.first().t !in 100..3000) return unknown("janela inválida")
        val start = points.first(); val end = points.last(); val scale = hypot(end.x-start.x,end.y-start.y)
        if (scale < 0.2) return unknown("amplitude insuficiente")
        val path = points.zipWithNext().sumOf { (a,b) -> hypot(b.x-a.x,b.y-a.y) }
        if (path/scale > 1.2) return unknown("trajetória ambígua")
        val norm = listOf(start, points[points.size/2], end).map { (it.x-start.x)/scale to (it.y-start.y)/scale }
        val ranked = templates.map { (id,t) -> id to norm.zip(t).map { (a,b) -> hypot(a.first-b.first,a.second-b.second) }.average() }.sortedBy { it.second }
        val best = ranked.first(); val confidence = (1.0-best.second).coerceIn(0.0,1.0)
        return if (confidence >= 0.85 && ranked[1].second-best.second >= 0.2) Candidate(best.first,confidence,"template sintético") else unknown("baixa confiança")
    }
}

class SessionPolicy {
    private var session: String? = null
    private var stopped = true
    private val consumed = mutableSetOf<String>()
    @Synchronized fun start(id: String) { require(id.isNotBlank()); session=id; stopped=false; consumed.clear() }
    @Synchronized fun stop() { stopped=true; session=null; consumed.clear() }
    // Experimental build: no real effect or home automation path is enabled.
    @Synchronized fun allowSimulation(intent: EffectIntent, nowMs: Long): Boolean {
        val e=intent.event; val v=e.envelope
        if (stopped || v.sessionId != session || v.schemaVersion != 1 || v.source != Source.SIMULATED || e.context != Context.LAB || e.confidence !in 0.85..1.0 || v.monotonicTimeMs < 0 || nowMs < v.monotonicTimeMs || nowMs-v.monotonicTimeMs > 5000 || intent.capability !in setOf(Capability.LED,Capability.VIBRATION) || intent.intensity !in 0..50 || intent.durationMs !in 1..2000) return false
        if (consumed.size >= 1000) return false
        return consumed.add(v.eventId)
    }
}
class SimulatedWand : WandTransport, EffectPort {
    var lastEffect: EffectIntent? = null; private set
    override fun capabilities() = setOf(Capability.LED,Capability.VIBRATION)
    override fun disconnect() = stop()
    override fun render(intent: EffectIntent): Boolean { if(intent.event.envelope.source != Source.SIMULATED || intent.capability !in capabilities()) return false; lastEffect=intent; return true }
    override fun stop() { lastEffect=null }
}

package br.com.mundomagia.domain

/**
 * A bounded, explicitly finalized sequence for virtual play and IMU diagnosis.
 * Its result identifies a spell; it carries no residential authority.
 */
class GestureSpellSession private constructor(
    private val authority: ProtectedSessionAuthority,
    private val context: SecurityContext,
    private val source: Source,
    private val startedAt: Long,
    private val minimum: Double,
    private val modelVersion: Int?,
    entries: Map<String, List<LabGesture>>,
    private val physicalOrigin: PhysicalGestureOrigin? = null,
    private val expectedModel:PhysicalTemplateModel?=null,
) {
    val localEventSessionId=java.util.UUID.randomUUID().toString()
    private val entries = entries.mapValues { (_, steps) -> steps.toList() }
    private val steps = mutableListOf<LabGesture>()
    private var previousEnd: Long? = null
    private var closed = false

    fun cancel() {
        synchronized(this) { closed = true }
    }

    /** Touch play waits for a child; the physical wand keeps its short window. */
    private val sessionMs = if (source == Source.SIMULATED) TOUCH_SESSION_MS else SESSION_MS
    private val gapMs = if (source == Source.SIMULATED) TOUCH_SESSION_MS else MAX_GAP_MS

    /** Movements that can still lead to a spell. Informative only: it accepts nothing. */
    fun nextMoves(): Set<LabGesture> = synchronized(this) {
        if (closed) emptySet() else entries.values
            .filter { it.size > steps.size && it.take(steps.size) == steps }.map { it[steps.size] }.toSet()
    }

    /** The spell already formed by the accepted movements, if any. It is only cast by finishing. */
    fun formed(): String? = synchronized(this) {
        if (closed || steps.isEmpty()) null else entries.entries.singleOrNull { it.value == steps }?.key
    }

    /** Reads a trace without consuming the attempt, so an unclear drawing can simply be repeated. */
    fun identify(trace: GestureTrace, now: Long): LabGesture? {
        if (source != Source.SIMULATED || trace.profile != context.profileId) return null
        val calibration = MotionCalibrator.calibrate(trace.profile, Source.SIMULATED, TrajectoryRecognizer.stillFixture(now))
        val candidate = TrajectoryRecognizer.recognize(trace, calibration, now, minimum)
        return LabGesture.entries.singleOrNull { candidate.matches(it, minimum) }
    }

    fun trace(trace: GestureTrace, now: Long): Boolean {
        val calibration = MotionCalibrator.calibrate(trace.profile, Source.SIMULATED, TrajectoryRecognizer.stillFixture(now))
        val candidate = TrajectoryRecognizer.recognize(trace, calibration, now, minimum)
        val first = trace.points.firstOrNull()?.t
        val last = trace.points.lastOrNull()?.t
        val gesture = LabGesture.entries.singleOrNull { it.id == candidate.spellId }
        return append(
            gesture?.takeIf { candidate.matches(it,minimum) && trace.profile == context.profileId },
            trace.source, first, last, now,
        )
    }

    fun imu(capture: TimedImuFeature?, model: PhysicalTemplateModel, now: Long): LabGesture? {
        val gesture = capture?.takeIf { model.version == modelVersion &&
            (expectedModel == null || model == expectedModel) &&
            (model.calibration == null || model.compatibleWith(it.calibration)) }?.let {
            PhysicalTemplateLearning.classify(model, it.feature)
        }
        return gesture.takeIf {
            append(gesture, Source.REAL, capture?.firstPacketAt, capture?.lastPacketAt, now)
        }
    }

    private fun append(gesture: LabGesture?, origin: Source, start: Long?, end: Long?, now: Long): Boolean =
        authority.localSimulation(context) {
            synchronized(this) {
                val previous = previousEnd
                if (closed || physicalOrigin?.let { !authority.physicalGestureLive(it) } == true ||
                    !inSession(now) || gesture == null || source != origin ||
                    start == null || end == null || start < startedAt || end <= start || end > now ||
                    now - end > gapMs ||
                    (previous != null && (start <= previous || start - previous > gapMs))
                ) {
                    closed = true
                    return@synchronized false
                }
                steps += gesture
                previousEnd = end
                val viable = entries.values.any { it.size >= steps.size && it.take(steps.size) == steps }
                if (!viable) closed = true
                viable
            }
        } ?: false

    private fun inSession(now: Long): Boolean = now >= startedAt && now - startedAt < sessionMs

    /** Finalization consumes the attempt, including failed and incomplete attempts. */
    fun finish(now: Long): String? {
        val result = authority.localSimulation(context) {
            synchronized(this) {
                val end = previousEnd
                val accepted = !closed && physicalOrigin?.let { authority.physicalGestureLive(it) } != false &&
                    inSession(now) && end != null && now - end in 0..gapMs
                closed = true
                if (accepted) entries.entries.singleOrNull { it.value == steps }?.key ?: "" else ""
            }
        }
        return result?.takeIf(String::isNotEmpty)
    }

    /** Consume a simulated attempt once; a physical result never enters the training event route. */
    fun finishLocalEvent(now:Long):LocalTrainingSpellEvent?{
        if(source!=Source.SIMULATED){cancel();return null}
        val id=finish(now)?:return null
        return authority.localSimulation(context){
            val envelope=Envelope(sessionId=localEventSessionId,profileId=checkNotNull(context.profileId),source=source,monotonicTimeMs=now)
            val receipt=CanonicalSpell62.find(id)?.let{GestureAudioReceipt(id,envelope.eventId,now,context,authority,localRetryEligible=true)}
            LocalTrainingSpellEvent(envelope,id,context.generation,receipt)
        }
    }

    /** Only the official IMU path opened with a live Caster grant may create an intent. */
    fun finishPhysical(now:Long):PhysicalGestureIntent? = synchronized(authority) {
        val origin=physicalOrigin ?: run { cancel(); return@synchronized null }
        val id=finish(now) ?: return@synchronized null
        authority.completePhysicalGesture(origin,id,now)
    }

    companion object {
        const val SESSION_MS = 30_000L
        private const val MAX_GAP_MS = 6_000L
        const val TOUCH_SESSION_MS = 600_000L

        fun official(
            authority: ProtectedSessionAuthority,
            context: SecurityContext,
            source: Source,
            startedAt: Long,
            minimum: Double,
            options: Set<String> = CatalogueGuides.entries.keys,
            modelVersion: Int? = null,
        ): GestureSpellSession? {
            val entries = CatalogueGuides.entries.filterKeys { it in options }
            if (entries.size != options.size) return null
            return open(authority, context, source, startedAt, minimum, modelVersion, entries)
        }

        fun physicalOfficial(authority:ProtectedSessionAuthority,context:SecurityContext,startedAt:Long,
            minimum:Double,grant:ProtectedSessionAuthority.Grant?,target:String,connection:Long,
            modelScope:String,modelVersion:Int,expectedModel:PhysicalTemplateModel?=null):GestureSpellSession? = synchronized(authority) {
            if(startedAt<0||minimum !in .85..1.0||
                (expectedModel!=null&&(expectedModel.version!=modelVersion||expectedModel.calibration==null)))return@synchronized null
            val origin=authority.openPhysicalGesture(grant,target,context,connection,modelScope,modelVersion,startedAt)
                ?:return@synchronized null
            GestureSpellSession(authority,context,Source.REAL,startedAt,minimum,modelVersion,CatalogueGuides.entries,origin,expectedModel)
        }

        fun physicalPersonal(authority:ProtectedSessionAuthority,context:SecurityContext,startedAt:Long,
            minimum:Double,grant:ProtectedSessionAuthority.Grant?,target:String,connection:Long,
            modelScope:String,modelVersion:Int,model:PhysicalTemplateModel,spells:List<PersonalSpell>?):GestureSpellSession? = synchronized(authority) {
            val owned=PersonalResidentialAssociation.eligible(true,context.profileId,spells)?:return@synchronized null
            if(owned.isEmpty()||startedAt<0||minimum !in .85..1.0||model.version!=modelVersion||model.calibration==null)return@synchronized null
            val origin=authority.openPhysicalGesture(grant,target,context,connection,modelScope,modelVersion,startedAt,owned)
                ?:return@synchronized null
            GestureSpellSession(authority,context,Source.REAL,startedAt,minimum,modelVersion,
                owned.associate{it.id to listOf(it.first,it.second)},origin,model)
        }

        fun personal(
            authority: ProtectedSessionAuthority,
            context: SecurityContext,
            source: Source,
            startedAt: Long,
            minimum: Double,
            spells: List<PersonalSpell>,
            modelVersion: Int? = null,
            expectedModel:PhysicalTemplateModel?=null,
        ): GestureSpellSession? {
            val owned = spells.filter { it.profileId == context.profileId }
            if (owned.map { it.id }.distinct().size != owned.size ||
                owned.any { !PersonalSpellRules.valid(it, owned) || listOf(it.first, it.second) in CatalogueGuides.entries.values }
            ) return null
            val entries = owned.associate { it.id to listOf(it.first, it.second) }
            return open(authority, context, source, startedAt, minimum, modelVersion, entries,expectedModel)
        }

        private fun open(
            authority: ProtectedSessionAuthority,
            context: SecurityContext,
            source: Source,
            startedAt: Long,
            minimum: Double,
            modelVersion: Int?,
            entries: Map<String, List<LabGesture>>,
            expectedModel:PhysicalTemplateModel?=null,
        ): GestureSpellSession? {
            if (context.profileId == null || startedAt < 0 || minimum !in .85..1.0 || entries.isEmpty()) return null
            if ((source == Source.REAL && (modelVersion ?: 0) <= 0) ||
                (source == Source.SIMULATED && modelVersion != null)) return null
            if(expectedModel!=null&&(source!=Source.REAL||expectedModel.version!=modelVersion||expectedModel.calibration==null))return null
            return authority.localSimulation(context) {
                GestureSpellSession(authority, context, source, startedAt, minimum, modelVersion, entries,expectedModel=expectedModel)
            }
        }
    }
}

package br.com.mundomagia.domain

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.util.Collections
import java.util.concurrent.Executor
import java.util.concurrent.locks.ReentrantLock
import java.util.logging.Logger
import kotlin.concurrent.withLock

/** Stable identity stamped on every acoustic result. */
data class AcousticResultIdentity(
    val engineId: String,
    val engineVersion: String,
    val modelId: String,
    val modelVersion: String,
    val artifactsSha256: Sha256,
    val lexiconSchemaVersion: Int,
    val lexiconSha256: Sha256,
) {
    init {
        require(engineId.isNotBlank() && engineId.length <= 128)
        require(engineVersion.isNotBlank() && engineVersion.length <= 64)
        require(modelId.isNotBlank() && modelId.length <= 128)
        require(modelVersion.isNotBlank() && modelVersion.length <= 64)
        require(lexiconSchemaVersion == AcousticLexicon.SCHEMA_VERSION)
    }
}

data class AcousticArtifact(
    val logicalPath: String,
    val byteLength: Long,
    val sha256: Sha256,
) {
    init {
        require(logicalPath.isNotBlank() && logicalPath.length <= 512)
        require(byteLength >= 0)
        require(!logicalPath.startsWith("/") && !logicalPath.contains('\\'))
        require(!logicalPath.split('/').any { it.isEmpty() || it == "." || it == ".." })
    }
}

class AcousticModelManifest(
    val schemaVersion: Int,
    val engineId: String,
    val engineVersion: String,
    val modelId: String,
    val modelVersion: String,
    val localeTag: String,
    val licenseId: String,
    artifacts: List<AcousticArtifact>,
) {
    val artifacts: List<AcousticArtifact> = Collections.unmodifiableList(ArrayList(artifacts))
    val artifactsSha256: Sha256 = AcousticModelCodec.sha256(this.artifacts)

    init {
        require(schemaVersion == AcousticLimits.MODEL_SCHEMA_VERSION)
        require(localeTag == AcousticLimits.LOCALE_EN_US)
        require(engineId.isNotBlank() && engineId.length <= 128)
        require(engineVersion.isNotBlank() && engineVersion.length <= 64)
        require(modelId.isNotBlank() && modelId.length <= 128)
        require(modelVersion.isNotBlank() && modelVersion.length <= 64)
        require(licenseId.isNotBlank() && licenseId.length <= 128)
        require(this.artifacts.isNotEmpty())
        require(this.artifacts.map { it.logicalPath }.distinct().size == this.artifacts.size)
    }

    fun identityFor(lexicon: AcousticLexicon) = AcousticResultIdentity(
        engineId = engineId,
        engineVersion = engineVersion,
        modelId = modelId,
        modelVersion = modelVersion,
        artifactsSha256 = artifactsSha256,
        lexiconSchemaVersion = lexicon.schemaVersion,
        lexiconSha256 = lexicon.sha256,
    )

    fun copy(
        schemaVersion: Int = this.schemaVersion,
        engineId: String = this.engineId,
        engineVersion: String = this.engineVersion,
        modelId: String = this.modelId,
        modelVersion: String = this.modelVersion,
        localeTag: String = this.localeTag,
        licenseId: String = this.licenseId,
        artifacts: List<AcousticArtifact> = this.artifacts,
    ) = AcousticModelManifest(
        schemaVersion,
        engineId,
        engineVersion,
        modelId,
        modelVersion,
        localeTag,
        licenseId,
        artifacts,
    )

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is AcousticModelManifest &&
                schemaVersion == other.schemaVersion &&
                engineId == other.engineId &&
                engineVersion == other.engineVersion &&
                modelId == other.modelId &&
                modelVersion == other.modelVersion &&
                localeTag == other.localeTag &&
                licenseId == other.licenseId &&
                artifacts == other.artifacts)

    override fun hashCode(): Int {
        var result = schemaVersion
        result = 31 * result + engineId.hashCode()
        result = 31 * result + engineVersion.hashCode()
        result = 31 * result + modelId.hashCode()
        result = 31 * result + modelVersion.hashCode()
        result = 31 * result + localeTag.hashCode()
        result = 31 * result + licenseId.hashCode()
        return 31 * result + artifacts.hashCode()
    }
}

private object AcousticModelCodec {
    fun sha256(artifacts: List<AcousticArtifact>): Sha256 {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            artifacts.sortedBy { it.logicalPath }.forEach { artifact ->
                val path = artifact.logicalPath.toByteArray(Charsets.UTF_8)
                val hash = artifact.sha256.hex.toByteArray(Charsets.US_ASCII)
                data.writeInt(path.size)
                data.write(path)
                data.writeLong(artifact.byteLength)
                data.writeInt(hash.size)
                data.write(hash)
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(output.toByteArray())
        return Sha256.parse(digest.joinToString(separator = "") { "%02x".format(it.toInt() and 0xff) })
    }
}

data class AcousticCapabilities(
    val pcm16MonoSupported: Boolean,
    val sampleRatesHz: Set<Int>,
    val customLexiconSupported: Boolean,
    val customPhonemesSupported: Boolean,
    val supportedPhonemeAlphabets: Set<PhonemeAlphabet>,
    val explicitUnknownSupported: Boolean,
    val confidenceCalibrated: Boolean,
    val offlineVerified: Boolean,
    val maxConcurrentSessions: Int,
    val lifecycleCancellable: Boolean,
) {
    fun satisfiesRequiredGate(rateHz: Int = AcousticLimits.SAMPLE_RATE_HZ): Boolean =
        pcm16MonoSupported &&
            rateHz in sampleRatesHz &&
            customLexiconSupported &&
            customPhonemesSupported &&
            supportedPhonemeAlphabets.isNotEmpty() &&
            explicitUnknownSupported &&
            confidenceCalibrated &&
            offlineVerified &&
            maxConcurrentSessions == 1 &&
            lifecycleCancellable
}

enum class AcousticUnknownReason {
    NO_MATCH,
    LOW_CONFIDENCE,
    AMBIGUOUS,
    SILENCE,
    INCOMPLETE_AUDIO,
}

sealed interface AcousticOutcome {
    val sessionId: String
    val identity: AcousticResultIdentity
    val confidence: Double?

    data class Match(
        override val sessionId: String,
        override val identity: AcousticResultIdentity,
        val entryId: String,
        override val confidence: Double,
    ) : AcousticOutcome {
        init {
            require(sessionId.isNotBlank() && sessionId.length <= 128)
            require(entryId.isNotBlank() && entryId.length <= 128)
            require(confidence.isFinite() && confidence in 0.0..1.0)
        }
    }

    data class Unknown(
        override val sessionId: String,
        override val identity: AcousticResultIdentity,
        val reason: AcousticUnknownReason,
        override val confidence: Double? = null,
    ) : AcousticOutcome {
        init {
            require(sessionId.isNotBlank() && sessionId.length <= 128)
            require(confidence == null || (confidence.isFinite() && confidence in 0.0..1.0))
        }
    }
}

enum class AcousticSessionState {
    NEW,
    STARTING,
    ACTIVE,
    FINISHING,
    CLOSED,
}

enum class AcousticPushResult {
    ACCEPTED,
    BUFFER_COPIED,
    NOT_ACTIVE,
    WRONG_FORMAT,
    TOO_LATE,
    SESSION_REJECTED,
}

data class AcousticSessionRequest(
    val sessionId: String,
    val security: SecurityContext,
    val model: AcousticModelManifest,
    val lexicon: AcousticLexicon,
    val sampleRateHz: Int,
    val channels: Int,
    val sampleFormat: String,
    val startedAtElapsedMs: Long,
    val maximumDurationMs: Long,
) {
    init {
        require(sessionId.isNotBlank() && sessionId.length <= 128)
        require(sampleRateHz == AcousticLimits.SAMPLE_RATE_HZ)
        require(channels == AcousticLimits.CHANNELS)
        require(sampleFormat == AcousticLimits.SAMPLE_FORMAT)
        require(startedAtElapsedMs >= 0)
        require(maximumDurationMs in AcousticLimits.MIN_SESSION_MS..AcousticLimits.MAX_SESSION_MS)
        require(lexicon.localeTag == model.localeTag)
        require(lexicon.localeTag == AcousticLimits.LOCALE_EN_US)
    }

    val identity: AcousticResultIdentity
        get() = model.identityFor(lexicon)

    fun acceptsCapture(capturedAtElapsedMs: Long): Boolean =
        capturedAtElapsedMs >= startedAtElapsedMs &&
            capturedAtElapsedMs - startedAtElapsedMs <= maximumDurationMs
}

interface AcousticSessionListener {
    /** Implementations must return promptly; callbacks may run during cancellation. */
    fun onState(sessionId: String, state: AcousticSessionState)
    fun onOutcome(outcome: AcousticOutcome)
    fun onFailure(sessionId: String, code: String)
}

sealed interface AcousticSessionEvent {
    data class State(val state: AcousticSessionState) : AcousticSessionEvent
    data class Outcome(val outcome: AcousticOutcome) : AcousticSessionEvent
    data class Failure(val code: String) : AcousticSessionEvent
}

interface OfflineAcousticSession : AutoCloseable {
    val sessionId: String
    val state: AcousticSessionState

    /**
     * The implementation must consume or copy [samples] before this method returns.
     * Once cancellation starts, a delayed call must reject without acquiring or
     * reactivating engine resources.
     */
    fun pushPcm(
        samples: ShortArray,
        offset: Int,
        length: Int,
        capturedAtElapsedMs: Long,
    ): AcousticPushResult

    /** Ends input without reactivating cancelled resources. The handle stays open for result delivery. */
    fun finish()

    /**
     * Available on managed sessions. Consumption is linearized against revocation.
     * Events are observations and must never be used as authorization for an effect.
     */
    fun pollEvent(): AcousticSessionEvent? = null

    /**
     * May run concurrently with any engine method. Requests cancellation and only
     * returns successfully once the engine's resources have been released.
     */
    override fun close()
}

sealed interface AcousticOpenResult {
    data class Opened(val session: OfflineAcousticSession) : AcousticOpenResult
    data object Unsupported : AcousticOpenResult
    data class Rejected(val reason: String) : AcousticOpenResult
}

interface OfflineAcousticEngine {
    val capabilities: AcousticCapabilities

    /** Local preflight. Any temporary verification resources are released before returning or throwing. */
    fun verify(
        model: AcousticModelManifest,
        lexicon: AcousticLexicon,
    ): AcousticReadiness

    /**
     * Owns partial acquisition until returning an Opened handle. On rejection or
     * exception the engine must release partial resources itself. A spontaneous
     * CLOSED event invalidates pending results, so normal completion uses finish().
     */
    fun open(
        request: AcousticSessionRequest,
        listener: AcousticSessionListener,
    ): AcousticOpenResult
}

class AcousticSessionCoordinator internal constructor(
    private val authority: ProtectedSessionAuthority,
    private val engine: OfflineAcousticEngine,
    private val cleanupExecutor: Executor,
    private val beforeWatcherRegistered: () -> Unit = {},
    private val afterWatcherRegistered: () -> Unit = {},
) : AutoCloseable {
    constructor(authority: ProtectedSessionAuthority, engine: OfflineAcousticEngine) :
        this(authority, engine, Executor { task ->
            Thread(task, "acoustic-session-cleanup").apply { isDaemon = true }.start()
        })

    private enum class State { IDLE, OPENING, ACTIVE, CLOSING }

    // Slot identity is the non-reusable token. The authority separately owns the security context.
    private class Slot(val request: AcousticSessionRequest) {
        val identity = request.identity
        val events = ArrayDeque<AcousticSessionEvent>()
        var observedState = AcousticSessionState.ACTIVE
        var watcher: ProtectedSessionAuthority.LocalRevocationWatch? = null
        var session: OfflineAcousticSession? = null
        var opening = true
        var inFlight = 0
        var pendingCleanup = 0
        var cleanupFailed = false
    }

    private data class Cleanup(
        val slot: Slot,
        val watcher: AutoCloseable?,
        val session: OfflineAcousticSession?,
    )

    private val lock = ReentrantLock()
    private var state = State.IDLE
    private var slot: Slot? = null

    fun open(request: AcousticSessionRequest): AcousticOpenResult {
        if (request.lexicon.entries.any {
                it.kind == AcousticEntryKind.PERSONAL && it.profileId != request.security.profileId
            }
        ) return AcousticOpenResult.Rejected("ACOUSTIC_WRONG_PROFILE")

        val reservation = Slot(request)
        val denial = authority.localAcousticUpdate(request.security, null) {
            lock.withLock {
                when (state) {
                    State.IDLE -> if (authority.reserveAcousticResources(reservation)) {
                        slot = reservation
                        state = State.OPENING
                        ""
                    } else {
                        "ACOUSTIC_SESSION_ACTIVE"
                    }
                    State.CLOSING -> if (checkNotNull(slot).cleanupFailed) {
                        "ACOUSTIC_SESSION_CLEANUP_FAILED"
                    } else {
                        "ACOUSTIC_SESSION_CLOSING"
                    }
                    else -> "ACOUSTIC_SESSION_ACTIVE"
                }
            }
        } ?: "INVALID_SECURITY_CONTEXT"
        if (denial.isNotEmpty()) return AcousticOpenResult.Rejected(denial)

        var activated = false
        try {
            beforeWatcherRegistered()
            val watch = authority.watchAcousticRevocation(request.security) { close(reservation) }
                ?: return AcousticOpenResult.Rejected("INVALID_SECURITY_CONTEXT")
            try {
                afterWatcherRegistered()
            } finally {
                // The reservation still owns registration even if close already won.
                attach(reservation) { reservation.watcher = watch }
            }

            if (update(reservation, watch, State.OPENING) { true } != true) {
                return AcousticOpenResult.Rejected("ACOUSTIC_SESSION_STALE")
            }
            if (!engine.capabilities.satisfiesRequiredGate() ||
                engine.verify(request.model, request.lexicon) != AcousticReadiness.Ready
            ) return AcousticOpenResult.Rejected("ACOUSTIC_ENGINE_NOT_READY")
            if (update(reservation, watch, State.OPENING) { true } != true) {
                return AcousticOpenResult.Rejected("ACOUSTIC_SESSION_STALE")
            }
            // Physical execution is outside the locks. The opening reservation stays counted.
            val result = engine.open(request, guardedListener(reservation, watch))
            if (result !is AcousticOpenResult.Opened) return result
            val delegate = result.session
            attach(reservation) { reservation.session = delegate }
            if (update(reservation, watch, State.OPENING) { true } != true) {
                return AcousticOpenResult.Rejected("ACOUSTIC_SESSION_STALE")
            }
            if (delegate.sessionId != request.sessionId) {
                return AcousticOpenResult.Rejected("ACOUSTIC_SESSION_ID_MISMATCH")
            }
            activated = update(reservation, watch, State.OPENING) {
                state = State.ACTIVE
                true
            } == true
            return if (activated) {
                AcousticOpenResult.Opened(ManagedSession(reservation, watch, delegate))
            } else {
                AcousticOpenResult.Rejected("ACOUSTIC_SESSION_STALE")
            }
        } catch (failure: Exception) {
            preserveInterrupt(failure)
            return AcousticOpenResult.Rejected("ACOUSTIC_ENGINE_OPEN_FAILED")
        } finally {
            val cleanup = lock.withLock {
                reservation.opening = false
                if (!activated && state == State.OPENING) enterClosing(reservation)
                claimCleanup(reservation).also { releaseIfQuiescent(reservation) }
            }
            schedule(cleanup)
        }
    }

    override fun close() {
        lock.withLock { slot }?.let(::close)
    }

    private fun close(reservation: Slot) {
        val cleanup = lock.withLock {
            if (slot !== reservation || state == State.CLOSING) return
            enterClosing(reservation)
            claimCleanup(reservation).also { releaseIfQuiescent(reservation) }
        }
        schedule(cleanup)
    }

    // No code holding the coordinator lock may acquire the authority monitor.
    private fun <T : Any> update(
        reservation: Slot,
        watch: ProtectedSessionAuthority.LocalRevocationWatch,
        required: State,
        action: () -> T?,
    ): T? = authority.localAcousticUpdate(reservation.request.security, watch) {
        lock.withLock {
            if (slot === reservation && state == required) action() else null
        }
    }

    private fun attach(reservation: Slot, resource: () -> Unit) {
        val cleanup = lock.withLock {
            resource()
            claimCleanup(reservation)
        }
        schedule(cleanup)
    }

    private fun guardedListener(
        reservation: Slot,
        watch: ProtectedSessionAuthority.LocalRevocationWatch,
    ) = object : AcousticSessionListener {
        override fun onState(sessionId: String, state: AcousticSessionState) {
            publish(reservation, watch, sessionId, AcousticSessionEvent.State(state))
        }

        override fun onOutcome(outcome: AcousticOutcome) {
            if (outcome.identity == reservation.identity) {
                publish(reservation, watch, outcome.sessionId, AcousticSessionEvent.Outcome(outcome))
            }
        }

        override fun onFailure(sessionId: String, code: String) {
            publish(reservation, watch, sessionId, AcousticSessionEvent.Failure(code.take(96)))
        }
    }

    private fun publish(
        reservation: Slot,
        watch: ProtectedSessionAuthority.LocalRevocationWatch,
        sessionId: String,
        event: AcousticSessionEvent,
    ) {
        if (sessionId != reservation.request.sessionId) return
        // Mailbox insertion is the publication point. Client code never runs here.
        val terminal = event == AcousticSessionEvent.State(AcousticSessionState.CLOSED)
        val cleanup = authority.localAcousticUpdate(reservation.request.security, watch) {
            lock.withLock {
                if (slot !== reservation || state == State.CLOSING) return@withLock null
                if (terminal || (state == State.ACTIVE && reservation.events.size >= MAX_PENDING_EVENTS)) {
                    enterClosing(reservation)
                    claimCleanup(reservation)
                } else {
                    if (state == State.ACTIVE) {
                        if (event is AcousticSessionEvent.State) reservation.observedState = event.state
                        reservation.events.addLast(event)
                    }
                    null
                }
            }
        }
        schedule(cleanup)
    }

    private fun <T : Any> withActiveOperation(
        reservation: Slot,
        watch: ProtectedSessionAuthority.LocalRevocationWatch,
        rejected: T,
        block: () -> T,
    ): T {
        if (update(reservation, watch, State.ACTIVE) { ++reservation.inFlight } == null) return rejected
        try {
            val result = block()
            return update(reservation, watch, State.ACTIVE) { result } ?: rejected
        } catch (failure: Exception) {
            preserveInterrupt(failure)
            close(reservation)
            return rejected
        } finally {
            lock.withLock {
                reservation.inFlight--
                releaseIfQuiescent(reservation)
            }
        }
    }

    private fun enterClosing(reservation: Slot) {
        state = State.CLOSING
        reservation.events.clear()
    }

    // Called under the coordinator lock. Ownership transfers to the counted cleanup.
    private fun claimCleanup(reservation: Slot): Cleanup? {
        if (state != State.CLOSING || (reservation.watcher == null && reservation.session == null)) return null
        val cleanup = Cleanup(reservation, reservation.watcher, reservation.session)
        reservation.watcher = null
        reservation.session = null
        reservation.pendingCleanup++
        return cleanup
    }

    private fun releaseIfQuiescent(reservation: Slot) {
        if (slot === reservation && state == State.CLOSING && !reservation.opening &&
            reservation.inFlight == 0 && reservation.pendingCleanup == 0 && !reservation.cleanupFailed &&
            reservation.watcher == null && reservation.session == null
        ) {
            slot = null
            state = State.IDLE
            authority.releaseAcousticResources(reservation)
        }
    }

    private fun schedule(cleanup: Cleanup?) {
        if (cleanup == null) return
        try {
            cleanupExecutor.execute {
                var watcherReleased = false
                var sessionReleased = false
                try {
                    watcherReleased = release(cleanup.watcher)
                } finally {
                    try {
                        sessionReleased = release(cleanup.session)
                    } finally {
                        completeCleanup(cleanup, watcherReleased && sessionReleased)
                    }
                }
            }
        } catch (_: RuntimeException) {
            completeCleanup(cleanup, false)
        }
    }

    private fun release(resource: AutoCloseable?): Boolean = try {
        resource?.close()
        true
    } catch (failure: Exception) {
        preserveInterrupt(failure)
        false
    }

    private fun preserveInterrupt(failure: Exception) {
        if (failure is InterruptedException) Thread.currentThread().interrupt()
    }

    private fun completeCleanup(cleanup: Cleanup, released: Boolean) {
        lock.withLock {
            val reservation = cleanup.slot
            reservation.pendingCleanup--
            if (!released) reservation.cleanupFailed = true
            releaseIfQuiescent(reservation)
        }
        if (!released) logger.warning("ACOUSTIC_SESSION_CLEANUP_FAILED")
    }

    private inner class ManagedSession(
        private val reservation: Slot,
        private val watch: ProtectedSessionAuthority.LocalRevocationWatch,
        private val delegate: OfflineAcousticSession,
    ) : OfflineAcousticSession {
        override val sessionId = reservation.request.sessionId

        override val state: AcousticSessionState
            get() = update(reservation, watch, State.ACTIVE) { reservation.observedState }
                ?: AcousticSessionState.CLOSED

        override fun pollEvent(): AcousticSessionEvent? =
            update(reservation, watch, State.ACTIVE) { reservation.events.removeFirstOrNull() }

        override fun pushPcm(
            samples: ShortArray,
            offset: Int,
            length: Int,
            capturedAtElapsedMs: Long,
        ): AcousticPushResult = withActiveOperation(reservation, watch, AcousticPushResult.NOT_ACTIVE) {
            delegate.pushPcm(samples, offset, length, capturedAtElapsedMs)
        }

        override fun finish() {
            withActiveOperation(reservation, watch, Unit) { delegate.finish() }
        }

        override fun close() = close(reservation)
    }

    private companion object {
        const val MAX_PENDING_EVENTS = 32
        val logger: Logger = Logger.getLogger(AcousticSessionCoordinator::class.java.name)
    }
}

sealed interface AcousticReadiness {
    data object Ready : AcousticReadiness
    data object Pending : AcousticReadiness
    data object MissingModel : AcousticReadiness
    data object HashMismatch : AcousticReadiness
    data object UnsupportedLocale : AcousticReadiness
    data object UnsupportedCapabilities : AcousticReadiness
}

object AcousticLimits {
    const val LOCALE_EN_US = "en-US"
    const val MODEL_SCHEMA_VERSION = 1
    const val SAMPLE_RATE_HZ = 16_000
    const val CHANNELS = 1
    const val SAMPLE_FORMAT = "PCM_S16LE"
    const val MIN_SESSION_MS = 1L
    const val MAX_SESSION_MS = 15_000L
}

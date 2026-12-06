package br.com.mundomagia.domain

import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AcousticRecognitionLifecycleTest {
    @Test fun readinessAndCapabilitiesFailClosed() {
        val capabilities = AcousticTestFixtures.capabilities()
        assertTrue(capabilities.satisfiesRequiredGate())
        assertFalse(capabilities.copy(offlineVerified = false).satisfiesRequiredGate())
        assertFalse(capabilities.copy(maxConcurrentSessions = 2).satisfiesRequiredGate())
        assertFalse(capabilities.copy(explicitUnknownSupported = false).satisfiesRequiredGate())
        assertFalse(capabilities.copy(lifecycleCancellable = false).satisfiesRequiredGate())
    }

    @Test fun sessionFormatLocaleAndDurationLimitsAreExplicit() {
        val request = AcousticTestFixtures.request()
        assertTrue(request.acceptsCapture(1_000))
        assertTrue(request.acceptsCapture(6_000))
        assertFalse(request.acceptsCapture(999))
        assertFalse(request.acceptsCapture(6_001))
        assertFailsWith<IllegalArgumentException> {
            request.copy(sampleRateHz = 8_000)
        }
        assertFailsWith<IllegalArgumentException> {
            request.copy(maximumDurationMs = 15_001)
        }
        assertFailsWith<IllegalArgumentException> {
            request.model.copy(localeTag = "en")
        }
        assertFailsWith<IllegalArgumentException> {
            AcousticArtifact("../models/unsafe.bin", 1, Sha256.parse("b".repeat(64)))
        }
    }

    @Test fun modelIdentityFreezesAndBindsDeclaredArtifactHashes() {
        val artifacts = mutableListOf(
            AcousticArtifact("models/model.bin", 128, Sha256.parse("a".repeat(64))),
            AcousticArtifact("models/lexicon.bin", 32, Sha256.parse("b".repeat(64))),
        )
        val manifest = AcousticTestFixtures.manifest().copy(artifacts = artifacts)
        val lexicon = AcousticTestFixtures.lexicon()
        val originalIdentity = manifest.identityFor(lexicon)

        artifacts.clear()
        assertFailsWith<UnsupportedOperationException> {
            (manifest.artifacts as MutableList<AcousticArtifact>).clear()
        }
        assertEquals(originalIdentity, manifest.identityFor(lexicon))
        assertNotEquals(
            originalIdentity.artifactsSha256,
            manifest.copy(
                artifacts = listOf(
                    AcousticArtifact("models/model.bin", 128, Sha256.parse("c".repeat(64))),
                ),
            ).artifactsSha256,
        )
    }

    @Test fun revocationClosesOnceAndInvalidatesEvenPreviouslyPublishedEvents() {
        val cleanup = ControlledCleanup()
        val authority = AcousticTestFixtures.authority()
        val engine = RecordingAcousticEngine()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val request = AcousticTestFixtures.request()
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session

        val outcome = AcousticOutcome.Match(request.sessionId, request.identity, "lumos", 0.95)
        engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
        assertEquals(AcousticSessionEvent.Outcome(outcome), session.pollEvent())
        assertNull(session.pollEvent())
        engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")

        authority.revokeAll()
        session.close()
        engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
        assertNull(session.pollEvent())
        assertEquals(AcousticSessionState.CLOSED, session.state)
        assertEquals(AcousticPushResult.NOT_ACTIVE, session.pushPcm(shortArrayOf(1), 0, 1, 1_001))
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }

    @Test fun oldCallbacksAndWrongIdentityCannotPublishIntoAReplacement() {
        val cleanup = ControlledCleanup()
        val authority = AcousticTestFixtures.authority()
        val engine = RecordingAcousticEngine()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val first = AcousticTestFixtures.request()
        val old = assertIs<AcousticOpenResult.Opened>(coordinator.open(first)).session
        val oldEngineListener = engine.listener

        old.close()
        cleanup.drain()
        val replacement = assertIs<AcousticOpenResult.Opened>(coordinator.open(first)).session
        oldEngineListener.emitOutcome(first.identity, first.sessionId, "nox")
        engine.listener.emitOutcome(first.identity.copy(engineVersion = "mismatch"), first.sessionId, "nox")
        engine.listener.emitOutcome(first.identity, "wrong-session", "nox")

        assertNull(old.pollEvent())
        assertNull(replacement.pollEvent())
        assertEquals(2, engine.openCount)
        coordinator.close()
        cleanup.drain()
    }

    @Test fun callbacksEmittedBeforeOpenReturnsAreRejected() {
        val cleanup = ControlledCleanup()
        val authority = AcousticTestFixtures.authority()
        val engine = RecordingAcousticEngine(emitBeforeReturn = true)
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val request = AcousticTestFixtures.request()

        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session

        assertNull(session.pollEvent())
        session.close()
        cleanup.drain()
    }

    @Test fun revocationBeforeWatcherRegistrationFailsClosedAndReleasesReservation() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        var revokeBeforeWatch = true
        val engine = RecordingAcousticEngine()
        val cleanup = ControlledCleanup()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup, beforeWatcherRegistered = {
            if (revokeBeforeWatch) {
                revokeBeforeWatch = false
                authority.revokeAll()
            }
        })

        assertIs<AcousticOpenResult.Rejected>(coordinator.open(request))
        assertEquals(0, engine.openCount)

        val current = request.copy(security = authority.securityContext(), sessionId = "after-revoke")
        assertIs<AcousticOpenResult.Opened>(coordinator.open(current)).session.close()
        cleanup.drain()
    }

    @Test fun revocationBetweenWatcherRegistrationAndAssignmentReleasesReservation() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val engine = RecordingAcousticEngine()
        val cleanup = ControlledCleanup()
        var revokeAfterWatch = true
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup) {
            if (revokeAfterWatch) {
                revokeAfterWatch = false
                authority.revokeAll()
            }
        }

        assertIs<AcousticOpenResult.Rejected>(coordinator.open(request))
        assertEquals(0, engine.openCount)
        val current = request.copy(security = authority.securityContext(), sessionId = "after-watch")
        assertClosing(coordinator, current)
        cleanup.drain()
        assertIs<AcousticOpenResult.Opened>(coordinator.open(current)).session.close()
        cleanup.drain()
    }

    @Test fun revocationDuringOpenCompensatesLateSessionAndDropsCallback() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val engine = RecordingAcousticEngine(emitBeforeReturn = true, onOpen = { authority.revokeAll() })
        val cleanup = ControlledCleanup()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)

        assertIs<AcousticOpenResult.Rejected>(coordinator.open(request))
        assertClosing(coordinator, request.copy(security = authority.securityContext()))
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }

    @Test fun revocationDuringSessionIdentityReadPreventsConfirmation() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val engine = RecordingAcousticEngine(session = RecordingSession(onReadId = { authority.revokeAll() }))
        val cleanup = ControlledCleanup()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)

        assertIs<AcousticOpenResult.Rejected>(coordinator.open(request))
        assertClosing(coordinator, request.copy(security = authority.securityContext()))
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }

    @Test fun openingFailureAndIdMismatchReleaseReservation() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val cleanup = ControlledCleanup()
        val throwing = RecordingAcousticEngine(throwOnOpen = true)
        val throwingCoordinator = AcousticSessionCoordinator(authority, throwing, cleanup)
        repeat(2) {
            assertIs<AcousticOpenResult.Rejected>(throwingCoordinator.open(request))
            cleanup.drain()
        }
        assertEquals(2, throwing.openCount)

        val mismatched = RecordingAcousticEngine(returnedSessionId = "wrong-session")
        val mismatchCoordinator = AcousticSessionCoordinator(authority, mismatched, cleanup)
        repeat(2) {
            assertIs<AcousticOpenResult.Rejected>(mismatchCoordinator.open(request))
            cleanup.drain()
        }
        assertEquals(2, mismatched.openCount)
        assertEquals(2, mismatched.session.closeCount)
    }

    @Test fun concurrentRepeatedCloseAndReentrantEngineCallbackScheduleCleanupOnce() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val cleanup = ControlledCleanup()
        lateinit var engine: RecordingAcousticEngine
        engine = RecordingAcousticEngine(session = RecordingSession(onClose = {
            engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
            engine.listener.emitClosed(request.sessionId)
            authority.revokeAll()
        }))
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val one = executor.submit { await(start); session.close() }
            val two = executor.submit { await(start); coordinator.close() }
            start.countDown()
            one.get(5, TimeUnit.SECONDS)
            two.get(5, TimeUnit.SECONDS)
            session.close()
            cleanup.drain()
        } finally {
            executor.shutdownNow()
        }
        assertNull(session.pollEvent())
        assertEquals(1, engine.session.closeCount)
    }

    @Test fun aSecondSessionCannotOpenWhileTheFirstReservationIsOpening() {
        val authority = AcousticTestFixtures.authority()
        val engineEntered = CountDownLatch(1)
        val releaseEngine = CountDownLatch(1)
        val engine = RecordingAcousticEngine(onOpen = {
            engineEntered.countDown()
            await(releaseEngine)
        })
        val cleanup = ControlledCleanup()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val request = AcousticTestFixtures.request()
        val executor = Executors.newSingleThreadExecutor()
        try {
            val first = executor.submit<AcousticOpenResult> { coordinator.open(request) }
            await(engineEntered)
            assertIs<AcousticOpenResult.Rejected>(coordinator.open(request.copy(sessionId = "overlap")))
            releaseEngine.countDown()
            assertIs<AcousticOpenResult.Opened>(first.get(5, TimeUnit.SECONDS)).session.close()
            cleanup.drain()
            assertEquals(1, engine.openCount)
        } finally {
            releaseEngine.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun resourceCloseCanCompleteBeforePcmAndExclusivityRemainsUntilBothFinish() {
        val authority = AcousticTestFixtures.authority()
        val pushEntered = CountDownLatch(1)
        val sessionClosed = CountDownLatch(1)
        val allowReturn = CountDownLatch(1)
        val cleanup = ControlledCleanup()
        val request = AcousticTestFixtures.request()
        lateinit var engine: RecordingAcousticEngine
        engine = RecordingAcousticEngine(session = RecordingSession(
            onPush = {
                pushEntered.countDown()
                await(sessionClosed)
                await(allowReturn)
                engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
            },
            onClose = { sessionClosed.countDown() },
        ))
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session
        val executor = Executors.newSingleThreadExecutor()
        try {
            val pushing = executor.submit<AcousticPushResult> {
                session.pushPcm(shortArrayOf(1), 0, 1, 1_001)
            }
            await(pushEntered)
            authority.revokeAll()
            cleanup.drain()
            await(sessionClosed)
            val current = request.copy(security = authority.securityContext(), sessionId = "next")
            assertClosing(coordinator, current)
            allowReturn.countDown()
            assertEquals(AcousticPushResult.NOT_ACTIVE, pushing.get(5, TimeUnit.SECONDS))
            assertNull(session.pollEvent())
            assertIs<AcousticOpenResult.Opened>(coordinator.open(current)).session.close()
            cleanup.drain()
        } finally {
            allowReturn.countDown()
            sessionClosed.countDown()
            executor.shutdownNow()
        }
    }

    @Test fun twoCoordinatorsSharingOneAuthorityCannotOwnResourcesAtTheSameTime() {
        val authority = AcousticTestFixtures.authority()
        val cleanup = ControlledCleanup()
        val first = AcousticSessionCoordinator(authority, RecordingAcousticEngine(), cleanup)
        val secondEngine = RecordingAcousticEngine()
        val second = AcousticSessionCoordinator(authority, secondEngine, cleanup)
        val request = AcousticTestFixtures.request()
        val session = assertIs<AcousticOpenResult.Opened>(first.open(request)).session

        assertIs<AcousticOpenResult.Rejected>(second.open(request))
        session.close()
        assertIs<AcousticOpenResult.Rejected>(second.open(request))
        assertEquals(0, secondEngine.openCount)

        cleanup.drain()
        assertIs<AcousticOpenResult.Opened>(second.open(request)).session.close()
        cleanup.drain()
        assertEquals(1, secondEngine.openCount)
    }

    @Test fun pcmCanUnwindBeforeCloseReturnsAndCannotReleaseSlotEarly() {
        val authority = AcousticTestFixtures.authority()
        val cleanup = ControlledCleanup()
        val closeEntered = CountDownLatch(1)
        val allowClose = CountDownLatch(1)
        val engine = RecordingAcousticEngine(session = RecordingSession(
            onPush = { authority.revokeAll() },
            onClose = { closeEntered.countDown(); await(allowClose) },
        ))
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val request = AcousticTestFixtures.request()
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session
        assertEquals(AcousticPushResult.NOT_ACTIVE, session.pushPcm(shortArrayOf(1), 0, 1, 1_001))

        val worker = Executors.newSingleThreadExecutor()
        try {
            val closing = worker.submit { cleanup.drain() }
            await(closeEntered)
            val current = request.copy(security = authority.securityContext())
            assertClosing(coordinator, current)
            allowClose.countDown()
            closing.get(5, TimeUnit.SECONDS)
            assertIs<AcousticOpenResult.Opened>(coordinator.open(current)).session.close()
            cleanup.drain()
        } finally {
            allowClose.countDown()
            worker.shutdownNow()
        }
    }

    @Test fun invalidationClosesAdmissionAndMailboxBeforeWatchNotification() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val invalidated = CountDownLatch(1)
        val allowNotification = CountDownLatch(1)
        val earlyWatch = checkNotNull(authority.watchAcousticRevocation(request.security) {
            invalidated.countDown()
            await(allowNotification)
        })
        val cleanup = ControlledCleanup()
        val engine = RecordingAcousticEngine()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session
        engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
        val worker = Executors.newSingleThreadExecutor()
        try {
            val revocation = worker.submit { authority.revokeAll() }
            await(invalidated)
            assertEquals(PolicyDecision.STALE_CONTEXT, authority.decisionForLocalContext(request.security))
            assertEquals(AcousticPushResult.NOT_ACTIVE, session.pushPcm(shortArrayOf(1), 0, 1, 1_001))
            session.finish()
            assertEquals(0, engine.session.pushCount)
            assertEquals(0, engine.session.finishCount)
            assertNull(session.pollEvent())
            val late = AcousticOutcome.Match(request.sessionId, request.identity, "nox", 0.95)
            engine.listener.emit(late)
            assertNull(session.pollEvent())
            assertEquals(0, engine.session.closeCount)
            allowNotification.countDown()
            revocation.get(5, TimeUnit.SECONDS)
            cleanup.drain()
            assertEquals(1, engine.session.closeCount)
        } finally {
            allowNotification.countDown()
            earlyWatch.close()
            worker.shutdownNow()
        }
    }

    @Test fun aBlockedLegacyWatcherCannotDelayAcousticCleanup() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val legacyEntered = CountDownLatch(1)
        val allowLegacy = CountDownLatch(1)
        val legacy = checkNotNull(authority.watchLocalRevocation(request.security) {
            legacyEntered.countDown()
            await(allowLegacy)
        })
        val cleanup = ControlledCleanup()
        val engine = RecordingAcousticEngine()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        assertIs<AcousticOpenResult.Opened>(coordinator.open(request))
        val worker = Executors.newSingleThreadExecutor()
        try {
            val revocation = worker.submit { authority.revokeAll() }
            await(legacyEntered)
            cleanup.drain()
            assertEquals(1, engine.session.closeCount)
            allowLegacy.countDown()
            revocation.get(5, TimeUnit.SECONDS)
        } finally {
            allowLegacy.countDown()
            legacy.close()
            worker.shutdownNow()
        }
    }

    @Test fun closingFailureOrSchedulingFailureKeepExclusivity() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val cleanup = ControlledCleanup()
        val engine = RecordingAcousticEngine(session = RecordingSession(onClose = { error("close failed") }))
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session.close()
        cleanup.drain()
        assertEquals(AcousticOpenResult.Rejected("ACOUSTIC_SESSION_CLEANUP_FAILED"), coordinator.open(request))
        assertEquals(1, engine.session.closeCount)

        val otherAuthority = AcousticTestFixtures.authority()
        val rejected = AcousticSessionCoordinator(otherAuthority, RecordingAcousticEngine(), Executor {
            throw RejectedExecutionException()
        })
        assertIs<AcousticOpenResult.Opened>(rejected.open(request)).session.close()
        assertEquals(AcousticOpenResult.Rejected("ACOUSTIC_SESSION_CLEANUP_FAILED"), rejected.open(request))
    }

    @Test fun openingExceptionsAlwaysReleaseTheReservation() {
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val cleanup = ControlledCleanup()
        var failVerify = true
        val verifyFailure = RecordingAcousticEngine(onVerify = {
            if (failVerify) {
                failVerify = false
                throw IllegalStateException("verify failed")
            }
        })
        val verifyCoordinator = AcousticSessionCoordinator(authority, verifyFailure, cleanup)
        assertIs<AcousticOpenResult.Rejected>(verifyCoordinator.open(request))
        cleanup.drain()
        assertIs<AcousticOpenResult.Opened>(verifyCoordinator.open(request)).session.close()
        cleanup.drain()

        val idFailure = RecordingSession(throwOnSessionId = true)
        val idCoordinator = AcousticSessionCoordinator(authority, RecordingAcousticEngine(session = idFailure), cleanup)
        assertIs<AcousticOpenResult.Rejected>(idCoordinator.open(request))
        cleanup.drain()
        assertEquals(1, idFailure.closeCount)
    }

    @Test fun foreignPersonalLexiconNeverReachesEngine() {
        val authority = AcousticTestFixtures.authority("profile-b")
        val request = AcousticTestFixtures.request().copy(security = authority.securityContext())
        val engine = RecordingAcousticEngine(onVerify = { error("foreign lexicon reached engine") })
        val coordinator = AcousticSessionCoordinator(authority, engine, ControlledCleanup())

        assertEquals(AcousticOpenResult.Rejected("ACOUSTIC_WRONG_PROFILE"), coordinator.open(request))
        assertEquals(0, engine.openCount)
    }

    @Test fun normalFinishLeavesResultsConsumableUntilExplicitOrTerminalClose() {
        val cleanup = ControlledCleanup()
        val authority = AcousticTestFixtures.authority()
        val request = AcousticTestFixtures.request()
        val engine = RecordingAcousticEngine()
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session

        session.finish()
        engine.listener.emitOutcome(request.identity, request.sessionId, "lumos")
        assertIs<AcousticSessionEvent.Outcome>(session.pollEvent())
        engine.listener.emitOutcome(request.identity, request.sessionId, "nox")
        engine.listener.emitClosed(request.sessionId)
        assertNull(session.pollEvent())
        assertEquals(AcousticSessionState.CLOSED, session.state)
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }


    @Test fun terminalCallbackWhileOpeningNeverActivatesReturnedHandle() {
        val authority = AcousticTestFixtures.authority()
        val cleanup = ControlledCleanup()
        val request = AcousticTestFixtures.request()
        lateinit var engine: RecordingAcousticEngine
        engine = RecordingAcousticEngine(onOpen = { engine.listener.emitClosed(request.sessionId) })
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)

        assertIs<AcousticOpenResult.Rejected>(coordinator.open(request))
        assertClosing(coordinator, request)
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }

    @Test fun checkedEngineFailureEndsSessionWithoutLeakingItsDiagnostic() {
        val authority = AcousticTestFixtures.authority()
        val cleanup = ControlledCleanup()
        val request = AcousticTestFixtures.request()
        val engine = RecordingAcousticEngine(session = RecordingSession(onPush = {
            throw java.io.IOException("engine details")
        }))
        val coordinator = AcousticSessionCoordinator(authority, engine, cleanup)
        val session = assertIs<AcousticOpenResult.Opened>(coordinator.open(request)).session

        assertEquals(AcousticPushResult.NOT_ACTIVE, session.pushPcm(shortArrayOf(1), 0, 1, 1_001))
        assertClosing(coordinator, request)
        cleanup.drain()
        assertEquals(1, engine.session.closeCount)
    }

    private fun assertClosing(coordinator: AcousticSessionCoordinator, request: AcousticSessionRequest) {
        assertEquals(AcousticOpenResult.Rejected("ACOUSTIC_SESSION_CLOSING"), coordinator.open(request))
    }

    private fun await(latch: CountDownLatch) {
        assertTrue(latch.await(5, TimeUnit.SECONDS))
    }

    private class ControlledCleanup : Executor {
        private val tasks = ConcurrentLinkedQueue<Runnable>()

        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun drain() {
            while (true) (tasks.poll() ?: return).run()
        }
    }

    private class RecordingAcousticEngine(
        private val emitBeforeReturn: Boolean = false,
        private val onVerify: () -> Unit = {},
        private val onOpen: () -> Unit = {},
        private val throwOnOpen: Boolean = false,
        private val returnedSessionId: String? = null,
        val session: RecordingSession = RecordingSession(),
    ) : OfflineAcousticEngine {
        override val capabilities = AcousticTestFixtures.capabilities()
        var openCount = 0
            private set
        lateinit var listener: RecordingListener
            private set

        override fun verify(model: AcousticModelManifest, lexicon: AcousticLexicon): AcousticReadiness {
            onVerify()
            return AcousticReadiness.Ready
        }

        override fun open(
            request: AcousticSessionRequest,
            listener: AcousticSessionListener,
        ): AcousticOpenResult {
            openCount++
            this.listener = RecordingListener(listener)
            session.sessionId = returnedSessionId ?: request.sessionId
            onOpen()
            if (emitBeforeReturn) this.listener.emitOutcome(request.identity, request.sessionId, "lumos")
            if (throwOnOpen) throw IllegalStateException("opening failed")
            return AcousticOpenResult.Opened(session)
        }
    }

    private class RecordingListener(private val delegate: AcousticSessionListener) {
        fun emitOutcome(identity: AcousticResultIdentity, sessionId: String, entryId: String) {
            emit(AcousticOutcome.Match(sessionId, identity, entryId, 0.95))
        }

        fun emit(outcome: AcousticOutcome) = delegate.onOutcome(outcome)

        fun emitClosed(sessionId: String) = delegate.onState(sessionId, AcousticSessionState.CLOSED)
    }

    private class RecordingSession(
        private val onPush: () -> Unit = {},
        private val onClose: () -> Unit = {},
        private var throwOnSessionId: Boolean = false,
        private val onReadId: () -> Unit = {},
    ) : OfflineAcousticSession {
        override var sessionId: String = ""
            get() {
                onReadId()
                if (throwOnSessionId) {
                    throwOnSessionId = false
                    throw IllegalStateException("session id failed")
                }
                return field
            }
        override var state = AcousticSessionState.ACTIVE
            private set
        var closeCount = 0
            private set
        var pushCount = 0
            private set
        var finishCount = 0
            private set

        override fun pushPcm(
            samples: ShortArray,
            offset: Int,
            length: Int,
            capturedAtElapsedMs: Long,
        ): AcousticPushResult {
            pushCount++
            onPush()
            return AcousticPushResult.ACCEPTED
        }

        override fun finish() {
            finishCount++
            state = AcousticSessionState.FINISHING
        }

        override fun close() {
            closeCount++
            state = AcousticSessionState.CLOSED
            onClose()
        }
    }
}

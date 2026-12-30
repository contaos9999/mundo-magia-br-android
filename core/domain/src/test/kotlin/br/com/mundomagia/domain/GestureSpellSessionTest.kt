package br.com.mundomagia.domain

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory
import org.junit.Test
import kotlin.test.*

class GestureSpellSessionTest {
    private val profile = "perfil-de-treino"
    private val started = 10_000L
    private val authority = ProtectedSessionAuthority { started }.apply { bindProfile(profile) }

    private val model = PhysicalTemplateModel(1, LabGesture.entries.associateWith { label ->
        ImuFeature(List(96) { if (it % 6 == label.ordinal) .8 else 0.0 })
    })
    private fun captured(label: LabGesture, begin: Long, end: Long) =
        TimedImuFeature(model.templates.getValue(label), begin, end)

    private fun open(source: Source = Source.SIMULATED, options: Set<String> = CatalogueGuides.entries.keys) =
        assertNotNull(GestureSpellSession.official(authority, authority.securityContext(), source, started, .85, options, modelVersion = model.version.takeIf { source == Source.REAL }))

    private fun feed(session: GestureSpellSession, steps: List<LabGesture>, stride: Long): Long {
        steps.forEachIndexed { index, step ->
            val now = started + 800 + index * 1_200L
            val fixture = TrajectoryRecognizer.fixture(step, profile, now)
            val trace = fixture.copy(points = fixture.points.mapIndexed { i, p -> p.copy(t = now - (24-i)*stride) })
            assertTrue(session.trace(trace, now), "Rejected step " + step)
        }
        return started + 900 + (steps.size - 1) * 1_200L
    }

    @Test fun all62SequencesAreIdentifiedAtTwoFixtureSpeedsOnlyOnFinalization() {
        assertEquals(62, CatalogueGuides.entries.size)
        assertEquals(62, CatalogueGuides.entries.values.toSet().size)
        val finishing = mutableListOf<Long>()
        val processing = mutableListOf<Long>()
        val bean = (ManagementFactory.getThreadMXBean() as? ThreadMXBean)?.takeIf { it.isThreadAllocatedMemoryEnabled }
        val thread = Thread.currentThread().id
        val allocationStart = bean?.getThreadAllocatedBytes(thread)
        val results = CatalogueGuides.entries.flatMap { (id, steps) ->
            listOf(12L, 30L).map { stride ->
                val begin = System.nanoTime()
                val session = open()
                val now = feed(session, steps, stride)
                val finishStart = System.nanoTime()
                val actual = session.finish(now)
                finishing += System.nanoTime() - finishStart
                processing += System.nanoTime() - begin
                assertNull(session.finish(now + 1))
                id to actual
            }
        }
        val allocated = allocationStart?.let { bean.getThreadAllocatedBytes(thread) - it }
        fun percentile(values: List<Long>, percent: Double) = values.sorted()[kotlin.math.ceil(values.size * percent).toInt() - 1]
        println("GESTURE_FIXTURE_METRICS finish_p50_ns=" + percentile(finishing, .50) +
            " finish_p95_ns=" + percentile(finishing, .95) +
            " sequence_p95_ns=" + percentile(processing, .95) + " allocated_bytes=" + (allocated ?: "unavailable"))
        results.groupingBy { (expected, actual) -> expected + "," + (actual ?: "unknown") }.eachCount()
            .forEach { (pair, count) -> println("GESTURE_CONFUSION " + pair + "," + count) }
        assertEquals(124, results.size)
        assertTrue(results.all { (expected, actual) -> expected == actual }, results.toString())
    }

    @Test fun completeSimpleGestureIsNeverEmittedByAppendingPrefix() {
        val session = open()
        val compound = CatalogueGuides.entries.getValue("expelliarmus")
        val now = feed(session, compound, 25)
        assertEquals("expelliarmus", session.finish(now))
        val limited = open(options = setOf("expelliarmus"))
        val partial = feed(limited, compound.take(1), 25)
        assertNull(limited.finish(partial))
        assertFalse(limited.trace(TrajectoryRecognizer.fixture(compound[1], profile, partial + 1_200), partial + 1_200))
    }

    @Test fun silenceIncompleteTouchLateAndWrongOriginDoNotIdentify() {
        assertNull(open().finish(started + 100))
        var rejected = 1
        val session = open()
        val now = started + 800
        val trace = TrajectoryRecognizer.fixture(LabGesture.UP, profile, now)
        for (invalid in listOf(
            trace.copy(allContacts = false),
            trace.copy(profile = "outro"),
            trace.copy(source = Source.REAL),
            trace.copy(points = trace.points.map { it.copy(x = 0.0, y = 0.0) }),
            trace.copy(points = trace.points.map { it.copy(x = it.x * .02, y = it.y * .02) }),
            trace.copy(points = trace.points.map { it.copy(t = it.t - 1_000) }),
        )) {
            val attempt = open()
            assertFalse(attempt.trace(invalid, now))
            assertNull(attempt.finish(now))
            rejected++
        }
        assertTrue(session.trace(trace, now))
        assertFalse(session.trace(trace, now))
        assertNull(session.finish(now))
        rejected++
        assertNull(open().imu(captured(LabGesture.UP, started + 100, now), model, now))
        rejected++
        assertNull(open(Source.REAL).apply { assertNull(imu(null, model, now)) }.finish(now))
        rejected++
        println("GESTURE_NEGATIVE_FIXTURES rejected=" + rejected + " accepted=0")
    }

    @Test fun validatesIdentityVersionRevocationAndExpiration() {
        val active = authority.securityContext()
        for (invalid in listOf(active.copy(schemaVersion = 2), active.copy(profileId = "outro"), active.copy(generation = -1))) {
            assertNull(GestureSpellSession.official(authority, invalid, Source.SIMULATED, started, .85))
        }
        val expired = open()
        val now = feed(expired, listOf(LabGesture.UP), 25)
        assertNull(expired.finish(now + GestureSpellSession.TOUCH_SESSION_MS))
        val patient = open()
        val drawn = feed(patient, listOf(LabGesture.UP), 25)
        assertEquals("lumos", patient.finish(drawn + GestureSpellSession.SESSION_MS), "touch play waits for the child")
        val revoked = open()
        val before = feed(revoked, listOf(LabGesture.UP), 25)
        authority.revokeAll()
        assertNull(revoked.finish(before))
        assertFalse(revoked.trace(TrajectoryRecognizer.fixture(LabGesture.UP, profile, before), before))
        assertNull(GestureSpellSession.official(authority, active, Source.SIMULATED, started, .85))
    }

    @Test fun readingATraceOffersTheNextMovesWithoutConsumingTheAttempt() {
        val session = open(options = setOf("lumos", "expelliarmus", "nox"))
        assertEquals(setOf(LabGesture.UP, LabGesture.DOWN), session.nextMoves())
        val now = started + 800
        val up = TrajectoryRecognizer.fixture(LabGesture.UP, profile, now)
        val scribble = up.copy(points = up.points.map { it.copy(x = it.y) })
        assertNull(session.identify(scribble, now))
        assertNull(session.identify(up.copy(profile = "outro"), now))
        assertEquals(LabGesture.UP, session.identify(up, now))
        assertNull(session.formed(), "reading must not advance")
        assertTrue(session.trace(up, now))
        assertEquals("lumos", session.formed())
        assertEquals(setOf(LabGesture.CIRCLE), session.nextMoves())
        session.cancel()
        assertTrue(session.nextMoves().isEmpty())
        assertNull(session.formed())
    }

    @Test fun personalGestureIsExplicitlyFinalizedAndScopedToProfile() {
        val spell = PersonalSpell("brilho-dourado", profile, "Brilho Dourado", LabGesture.RIGHT, LabGesture.CIRCLE, PersonalEffect.STAR)
        val foreign = spell.copy(id = "outra", profileId = "outro")
        val context = authority.securityContext()
        val attempt = assertNotNull(GestureSpellSession.personal(authority, context, Source.SIMULATED, started, .85, listOf(spell, foreign)))
        val end = feed(attempt, listOf(spell.first, spell.second), 25)
        assertEquals(spell.id, attempt.finish(end))
        assertNull(GestureSpellSession.personal(authority, context, Source.SIMULATED, started, .85, listOf(foreign)))
        assertNull(GestureSpellSession.personal(authority, context, Source.SIMULATED, started, .85, listOf(spell, spell.copy(id = "duplicado"))))
        assertNull(GestureSpellSession.personal(authority, context, Source.SIMULATED, started, .85, listOf(spell.copy(name="Lumos"))))
    }

    @Test fun revokedGameAnswerCannotUseAnUpdatedContext() {
        val original = authority.securityContext()
        val gesture = open()
        val end = feed(gesture, listOf(LabGesture.UP), 25)
        val recognized = assertNotNull(gesture.finish(end))
        authority.revokeAll()
        val game = MiniGame(MiniGameKind.SPELL_QUIZ)
        assertNull(game.submitAuthorized(recognized, profile, authority, original))
        assertEquals(0, game.state.round)
    }

    @Test fun physicalLabelsWithLatencyOrGapsCannotBeReplayed() {
        val session = open(Source.REAL)
        assertEquals(LabGesture.UP, session.imu(captured(LabGesture.UP, started + 100, started + 400), model, started + 401))
        assertNull(session.imu(captured(LabGesture.UP, started + 7_000, started + 8_000), model, started + 8_001))
        assertNull(session.finish(started + 8_002))
        val accepted = open(Source.REAL)
        assertEquals(LabGesture.UP, accepted.imu(captured(LabGesture.UP, started + 100, started + 400), model, started + 401))
        assertEquals("lumos", accepted.finish(started + 500))
        assertNull(accepted.imu(captured(LabGesture.UP, started + 600, started + 900), model, started + 901))
        val wrongVersion = open(Source.REAL)
        assertNull(wrongVersion.imu(captured(LabGesture.UP, started + 100, started + 400), model.copy(version = 2), started + 401))
        assertNull(wrongVersion.finish(started + 500))
    }
}

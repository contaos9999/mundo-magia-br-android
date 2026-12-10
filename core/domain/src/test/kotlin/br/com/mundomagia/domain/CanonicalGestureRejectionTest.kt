package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class CanonicalGestureRejectionTest {
    private val profile = "catalogue-negative-fixture"
    private val start = 10_000L
    private val authority = ProtectedSessionAuthority { start }.apply { bindProfile(profile) }
    private val catalogue = CatalogueGuides.entries

    private fun assertRejected(steps: List<LabGesture>, options: Set<String>, case: String) {
        val session = assertNotNull(GestureSpellSession.official(
            authority, authority.securityContext(), Source.SIMULATED, start, .85, options,
        ))
        var now = start
        for (step in steps) {
            now += 1_200
            if (!session.trace(TrajectoryRecognizer.fixture(step, profile, now), now)) break
        }
        assertNull(session.finishLocalEvent(now + 100), case)
    }

    @Test fun everyUnassignedSequenceFinishesWithoutAnEventOrAudioReceipt() {
        val primitives = LabGesture.entries.map { listOf(it) }
        val pairs = primitives.flatMap { prefix -> LabGesture.entries.map { prefix + it } }
        val triples = pairs.flatMap { prefix -> LabGesture.entries.map { prefix + it } }
        val unassigned = (primitives + pairs + triples) - catalogue.values.toSet()

        assertEquals(196, unassigned.size)
        for (steps in unassigned) assertRejected(steps, catalogue.keys, "Unassigned sequence: $steps")
    }

    @Test fun everyAssignedSequenceIsRejectedByEveryOtherSingleSpellSelector() {
        var checked = 0
        for ((id, sequence) in catalogue) {
            for (other in catalogue.keys) {
                if (id == other) continue
                assertRejected(sequence, setOf(other), "Gesture $id must not satisfy selector $other")
                checked++
            }
        }
        assertEquals(3_782, checked)
    }
}

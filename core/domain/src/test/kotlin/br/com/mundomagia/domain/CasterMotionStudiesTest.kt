package br.com.mundomagia.domain

import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.*

/** Experimental study only. Unit scales and the tip axis require a measured firmware profile. */
class CasterMotionStudiesTest {
    private data class Units(val gravityCounts: Double, val angularRadiansPerCount: Double)
    private data class Reading(val elapsedMs: Long, val acceleration: Vector3, val rotation: Vector3)
    private data class Projected(val horizontalAngle: Double, val verticalAngle: Double, val accelerationG: Double)

    private fun Vector3.dot(other: Vector3) = x * other.x + y * other.y + z * other.z
    private fun Vector3.cross(other: Vector3) =
        Vector3(y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x)
    private operator fun Vector3.times(factor: Double) = Vector3(x * factor, y * factor, z * factor)
    private operator fun Vector3.plus(other: Vector3) = Vector3(x + other.x, y + other.y, z + other.z)

    private fun project(
        readings: List<Reading>, units: Units, initialGravity: Vector3, bias: Vector3, tip: Vector3, mirrored: Boolean,
    ): Projected? {
        if (readings.size !in 2..2400 || readings.last().elapsedMs - readings.first().elapsedMs !in 1..10_000 ||
            readings.zipWithNext().any { (a, b) -> b.elapsedMs - a.elapsedMs !in 1..100 } ||
            readings.any { !it.acceleration.finite() || !it.rotation.finite() } ||
            !units.gravityCounts.isFinite() || !units.angularRadiansPerCount.isFinite() ||
            units.gravityCounts <= 0 || units.angularRadiansPerCount <= 0 ||
            !initialGravity.finite() || !bias.finite() || !tip.finite() ||
            initialGravity.norm() / units.gravityCounts !in .8..1.2 || abs(tip.norm() - 1) > .001
        ) return null
        var gravity = initialGravity
        var horizontal = 0.0
        var vertical = 0.0
        var accelerationG = 0.0
        for ((a, b) in readings.zipWithNext()) {
            val seconds = (b.elapsedMs - a.elapsedMs) / 1000.0
            val angularRate = ((a.rotation + b.rotation) * .5 - bias) * units.angularRadiansPerCount
            if (!angularRate.finite() || angularRate.norm() * seconds > PI / 2) return null
            val up = gravity * (1 / gravity.norm())
            val across = tip.cross(up)
            if (across.norm() < .25) return null
            horizontal += angularRate.dot(up) * seconds * if (mirrored) -1 else 1
            vertical += angularRate.dot(across * (1 / across.norm())) * seconds
            val speed = angularRate.norm()
            if (speed > 1e-9) {
                val direction = angularRate * (1 / speed)
                val angle = -speed * seconds
                gravity = gravity * cos(angle) + direction.cross(gravity) * sin(angle) +
                    direction * (direction.dot(gravity) * (1 - cos(angle)))
            }
            accelerationG = maxOf(accelerationG, (b.acceleration - gravity).norm() / units.gravityCounts)
        }
        return Projected(horizontal, vertical, accelerationG)
    }

    @Test fun angularIntegrationUsesElapsedTimeGripFrameAndHandedness() {
        val units = Units(2048.0, PI / (180 * 16))
        val gravity = Vector3(0.0, 0.0, 2048.0)
        val tip = Vector3(0.0, 1.0, 0.0)
        val bias = Vector3(4.0, -2.0, 1.0)
        val motion = List(101) { Reading(it * 10L, gravity, bias + Vector3(0.0, 0.0, 320.0)) }
        val normal = assertNotNull(project(motion, units, gravity, bias, tip, false))
        assertEquals(PI / 9, normal.horizontalAngle, 1e-8)
        assertEquals(0.0, normal.verticalAngle, 1e-8)
        assertEquals(0.0, normal.accelerationG, 1e-8)
        fun rotated(v: Vector3) = Vector3(v.z, v.y, -v.x)
        val rolled = motion.map { it.copy(acceleration = rotated(it.acceleration), rotation = rotated(it.rotation)) }
        val mirrored = assertNotNull(project(rolled, units, rotated(gravity), rotated(bias), tip, true))
        assertEquals(-normal.horizontalAngle, mirrored.horizontalAngle, 1e-8)
        assertNull(project(motion, units, gravity, bias, Vector3(0.0, 0.0, 1.0), false))
        assertNull(project(motion.reversed(), units, gravity, bias, tip, false))
    }

    private data class Distance(val spellId: String, val recordingGroup: String, val positive: Boolean, val value: Double)

    private fun fit(training: List<Distance>, validation: List<Distance>): Map<String, Double>? {
        if (training.map { it.recordingGroup }.toSet().intersect(validation.map { it.recordingGroup }.toSet()).isNotEmpty()) return null
        if ((training + validation).any {
                CanonicalSpell62.find(it.spellId) == null || it.recordingGroup.isBlank() || !it.value.isFinite() || it.value < 0
            }) return null
        val ids = CanonicalSpell62.records.map { it.spell.id }
        val thresholds = mutableMapOf<String, Double>()
        for (id in ids) {
            val train = training.filter { it.spellId == id }
            val check = validation.filter { it.spellId == id }
            if (check.none { it.positive } || check.none { !it.positive }) return null
            val positives = train.filter { it.positive }
            val negatives = train.filterNot { it.positive }
            if (positives.map { it.recordingGroup }.distinct().size < 2 ||
                negatives.map { it.recordingGroup }.distinct().size < 2) return null
            val high = positives.maxOf { it.value }
            val low = negatives.minOf { it.value }
            if (high >= low) return null
            val threshold = high + (low - high) / 2
            if (check.any { (it.value <= threshold) != it.positive }) return null
            thresholds[id] = threshold
        }
        return thresholds
    }

    @Test fun calibrationRejectsLeakedGroupsAndHeldOutErrorsForAnyCanonicalSpell() {
        val ids = CanonicalSpell62.records.map { it.spell.id }
        val training = ids.flatMap { id ->
            listOf(Distance(id, "train-a", true, .06), Distance(id, "train-b", true, .09),
                Distance(id, "train-a", false, .19), Distance(id, "train-b", false, .22))
        }
        val reserved = ids.flatMap { id ->
            listOf(Distance(id, "held-out", true, .10), Distance(id, "held-out", false, .18))
        }
        assertEquals(ids.toSet(), assertNotNull(fit(training, reserved)).keys)
        val malformed = reserved.first().copy(value = .17)
        assertNull(fit(training, listOf(malformed) + reserved.drop(1)))
        val overlap = reserved.first().copy(recordingGroup = "train-a")
        assertNull(fit(training, listOf(overlap) + reserved.drop(1)))
        assertNull(fit(training, reserved.drop(2)))
    }
}

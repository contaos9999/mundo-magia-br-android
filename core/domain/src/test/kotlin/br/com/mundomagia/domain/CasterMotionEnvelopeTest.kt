package br.com.mundomagia.domain

import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.*

class CasterMotionEnvelopeTest {
    @Test fun independentCurvesPreserveDirectionAndRejectIncompleteAndEverydayShapes() {
        val profile = "caster-motion-envelope"
        val now = 60_000L
        val reference = MotionCalibrator.calibrate(profile, Source.SIMULATED, TrajectoryRecognizer.stillFixture(now))
        fun identify(stepMs: Long, point: (Double) -> Pair<Double, Double>): String? {
            val points = List(25) { i ->
                val (x, y) = point(i / 24.0)
                Point(x, y, now - (24 - i) * stepMs)
            }
            return TrajectoryRecognizer.recognize(GestureTrace(profile, Source.SIMULATED, points, true),
                reference, now, .85).spellId
        }
        val negatives = mapOf<String, (Double) -> Pair<Double, Double>>(
            "semicírculo" to { p -> cos(PI * p) to sin(PI * p) },
            "espiral aberta" to { p -> p * cos(3 * PI * p) to p * sin(3 * PI * p) },
            "tremor" to { p -> .045 * cos(17 * PI * p) to .045 * sin(13 * PI * p) },
            "figura em oito" to { p -> sin(2 * PI * p) to sin(4 * PI * p) },
            "varredura diagonal" to { p -> p to p },
        )
        for (step in listOf(12L, 30L, 105L)) {
            assertEquals(LabGesture.CIRCLE.id, identify(step) { p -> cos(2 * PI * p) to .95 * sin(2 * PI * p) })
            // The owner asked for circles in either direction (2026-12-29); the reversed one used to be refused.
            assertEquals(LabGesture.CIRCLE.id, identify(step) { p -> cos(2 * PI * p) to -sin(2 * PI * p) })
            for ((name, path) in negatives) assertNull(identify(step, path), "$name, $step ms")
        }
        for (step in listOf(2L, 900L)) {
            assertNull(identify(step) { p -> cos(2 * PI * p) to sin(2 * PI * p) }, "duração de $step ms/amostra")
        }
    }

    @Test fun steadyBiasCanRefreshAtRestButActiveDriftCannotChangeTheReference() {
        fun capture(bias: Int, moving: Boolean, drifting: Boolean = false): IndexedImuCapture {
            val buffer = IndexedImuCapture()
            repeat(12) { frame ->
                val samples = List(8) { offset ->
                    val i = frame * 8 + offset
                    val movement = if (moving && i >= 8) (180 * sin(i / 10.0)).toInt() else 0
                    ImuSample(bias + movement + if (drifting) i * 2 else 0, 0, 0, 0, 0, 2048)
                }
                buffer.append(CasterReport.Imu(frame * 8, samples), true, 1_000L + 36 * frame)
            }
            return buffer
        }
        val prior = assertNotNull(capture(5, false).finishStationary())
        val refreshed = assertNotNull(capture(35, false).finishStationary())
        assertTrue(prior.accepts(refreshed))
        assertNull(capture(35, true).finishStationary())
        assertNull(capture(5, false, drifting = true).finishStationary())
        val expected = assertNotNull(capture(5, true).finish(prior))
        assertEquals(expected, capture(35, true).finish(prior))
        assertNull(capture(120, true).finish(prior))
    }
}

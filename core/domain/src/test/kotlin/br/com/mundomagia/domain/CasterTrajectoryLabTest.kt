package br.com.mundomagia.domain

import java.io.File
import java.lang.management.ManagementFactory
import org.junit.Test
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.*

/** Isolated from Android, physical permissions and effect dispatch. Schema 1. */
private class CompleteTrajectoryLab(rows: Map<String, List<Point>>) {
    private val templates = rows.mapValues { checkNotNull(normalize(it.value)) }

    fun classify(points: List<Point>, contacts: Boolean, complete: Boolean): String {
        if (!complete) return "INCOMPLETO"
        if (!contacts || points.size !in 5..512 || points.first().t < 0 ||
            points.last().t - points.first().t !in 200..9000 ||
            points.zipWithNext().any { (a, b) -> b.t - a.t !in 5..200 }) return "INVÁLIDO"
        val path = normalize(points) ?: return "INVÁLIDO"
        var best = Double.POSITIVE_INFINITY
        var runnerUp = best
        var id = "DESCONHECIDO"
        val work = Array(2) { DoubleArray(POINTS + 1) }
        for ((key, template) in templates) {
            val distance = dtw(path, template, work)
            if (distance < best) {
                runnerUp = best
                best = distance
                id = key
            } else if (distance < runnerUp) {
                runnerUp = distance
            }
        }
        if (best > MAX_DISTANCE) return "DESCONHECIDO"
        if (runnerUp - best < MIN_MARGIN) return "REJEITADO"
        return id
    }

    private companion object {
        const val POINTS = 32
        const val BAND = 4
        const val MAX_DISTANCE = .10
        const val MIN_MARGIN = .022

        fun normalize(points: List<Point>): List<Point>? {
            if (points.any { !it.x.isFinite() || !it.y.isFinite() }) return null
            val scale = max(points.maxOf { it.x } - points.minOf { it.x }, points.maxOf { it.y } - points.minOf { it.y })
            if (!scale.isFinite() || scale < .15) return null
            val start = points.first()
            val path = points.map { Point((it.x - start.x) / scale, (it.y - start.y) / scale, it.t) }
            val cumulative = DoubleArray(path.size)
            for (i in 1 until path.size) {
                cumulative[i] = cumulative[i - 1] + hypot(path[i].x - path[i - 1].x, path[i].y - path[i - 1].y)
            }
            if (!cumulative.last().isFinite() || cumulative.last() !in .5..12.0) return null
            var right = 1
            return List(POINTS) { i ->
                val along = cumulative.last() * i / (POINTS - 1)
                while (right < cumulative.lastIndex && cumulative[right] < along) right++
                val a = path[right - 1]
                val b = path[right]
                val segment = cumulative[right] - cumulative[right - 1]
                val fraction = if (segment == 0.0) 0.0 else (along - cumulative[right - 1]) / segment
                Point(a.x + (b.x - a.x) * fraction, a.y + (b.y - a.y) * fraction, i.toLong())
            }
        }

        fun dtw(path: List<Point>, template: List<Point>, work: Array<DoubleArray>): Double {
            var previous = work[0]
            var current = work[1]
            previous.fill(Double.POSITIVE_INFINITY)
            previous[0] = 0.0
            for (i in 1..POINTS) {
                current.fill(Double.POSITIVE_INFINITY)
                val a = path[i - 1]
                for (j in max(1, i - BAND)..min(POINTS, i + BAND)) {
                    val b = template[j - 1]
                    current[j] = hypot(a.x - b.x, a.y - b.y) + minOf(previous[j], previous[j - 1], current[j - 1])
                }
                val swap = previous
                previous = current
                current = swap
            }
            return previous[POINTS] / POINTS
        }
    }
}

class CasterTrajectoryLabTest {
    private val profile = "caster-synthetic"
    private val catalog = CatalogueGuides.entries.toSortedMap()
    private val outcomeBuckets = listOf("DESCONHECIDO", "REJEITADO", "INVÁLIDO", "INCOMPLETO")
    private val authority = ProtectedSessionAuthority { 1000L }.also { it.bindProfile(profile) }

    private data class Trial(val expected: String, val segments: List<GestureTrace>, val complete: Boolean = true)

    private fun samples(moves: List<LabGesture>, variant: Int = 0): List<GestureTrace> {
        val random = Random(103 + variant)
        return moves.mapIndexed { segment, move ->
            val now = 2000L + 625 * segment
            val trace = TrajectoryRecognizer.fixture(move, profile, now)
            val factor = 1.0 + (variant % 5) * .025
            val angle = (variant % 3 - 1) * .035
            val points = trace.points.mapIndexed { i, p ->
                val noise = if (variant == 0 || i == 0) 0.0 else random.nextDouble(-.012, .012)
                Point(factor * (p.x * cos(angle) - p.y * sin(angle)) + noise,
                    factor * (p.x * sin(angle) + p.y * cos(angle)) - noise,
                    p.t + (variant % 4 - 1) * i / 2L)
            }
            trace.copy(points = points)
        }
    }

    private fun join(traces: List<GestureTrace>): List<Point> {
        var x = 0.0
        var y = 0.0
        val merged = mutableListOf<Point>()
        for (trace in traces) {
            val first = trace.points.first()
            merged += trace.points.map { p -> Point(p.x - first.x + x, p.y - first.y + y, p.t) }
            x = merged.last().x
            y = merged.last().y
        }
        return merged
    }

    private fun current(trial: Trial): String {
        if (!trial.complete) return "INCOMPLETO"
        val attempt = checkNotNull(GestureSpellSession.official(authority, authority.securityContext(),
            Source.SIMULATED, 1000L, .85))
        for (segment in trial.segments) {
            if (!attempt.trace(segment, segment.points.last().t)) return if (segment.allContacts) "REJEITADO" else "INVÁLIDO"
        }
        return attempt.finish(trial.segments.last().points.last().t) ?: "DESCONHECIDO"
    }

    @Test fun candidateGravityFrameCompensatesAnAxialRollWithoutChangingGestureDirection() {
        // These scales and the tip axis are laboratory inputs, pending device measurement.
        val countsPerG = 2048.0
        val gyroScale = .0625
        val tip = Vector3(0.0, 1.0, 0.0)
        fun Vector3.scaled(f: Double) = Vector3(x * f, y * f, z * f)
        fun Vector3.dot(other: Vector3) = x * other.x + y * other.y + z * other.z
        fun Vector3.cross(other: Vector3) = Vector3(
            y * other.z - z * other.y, z * other.x - x * other.z, x * other.y - y * other.x,
        )
        fun frame(gravity: Vector3, sample: Vector3, spin: Vector3, bias: Vector3): List<Double>? {
            if (gravity.norm() !in countsPerG * .8..countsPerG * 1.2) return null
            val vertical = gravity.scaled(1 / gravity.norm())
            val horizontal = tip - vertical.scaled(tip.dot(vertical))
            if (horizontal.norm() < .25) return null
            val forward = horizontal.scaled(1 / horizontal.norm())
            val transverse = forward.cross(vertical)
            val acceleration = (sample - gravity).scaled(1 / countsPerG)
            val angularRate = (spin - bias).scaled(gyroScale)
            return listOf(transverse, forward, vertical).flatMap { axis ->
                listOf(acceleration.dot(axis), angularRate.dot(axis))
            }
        }
        val gravity = Vector3(0.0, 0.0, countsPerG)
        val sample = Vector3(100.0, 200.0, countsPerG + 30)
        val spin = Vector3(16.0, -30.0, 80.0)
        val bias = Vector3(0.0, 2.0, 0.0)
        fun rotate(v: Vector3) = Vector3(v.z, v.y, -v.x)
        val normal = assertNotNull(frame(gravity, sample, spin, bias))
        assertEquals(normal, frame(rotate(gravity), rotate(sample), rotate(spin), rotate(bias)))
        assertNull(frame(tip.scaled(countsPerG), sample, spin, bias))
    }

    @Test fun compareAllCanonicalIdsAndStructuredNegativesInAnIsolatedPilot() {
        assertEquals(62, catalog.size)
        val model = CompleteTrajectoryLab(catalog.mapValues { (_, shape) -> join(samples(shape)) })
        val trials = mutableListOf<Trial>()
        for ((id, moves) in catalog) {
            for (variant in 11..14) trials += Trial(id, samples(moves, variant))
            val reference = samples(moves, 21)
            val first = reference.first()
            trials += Trial("INCOMPLETO", reference.dropLast(1).ifEmpty { reference }, complete = false)
            trials += Trial("INVÁLIDO", listOf(first.copy(allContacts = false)))
            trials += Trial("INVÁLIDO", listOf(first.copy(points = first.points.map { it.copy(x = 0.0, y = 0.0) })))
            trials += Trial("INVÁLIDO", listOf(first.copy(points = first.points.mapIndexed { i, p -> p.copy(t = 2000 + i.toLong()) })))
            trials += Trial("INVÁLIDO", listOf(first.copy(points = first.points.mapIndexed { i, p -> p.copy(t = 2000 + 300L * i) })))
            val random = Random(id.hashCode())
            trials += Trial("DESCONHECIDO", listOf(first.copy(points = first.points.map {
                it.copy(x = random.nextDouble(-1.0, 1.0), y = random.nextDouble(-1.0, 1.0))
            })))
            // The canon currently has no four-segment spell. This is a hybrid, not a valid reversed ID.
            val hybrid = (moves.reversed() + LabGesture.ZIGZAG + LabGesture.DOWN + LabGesture.CIRCLE).take(4)
            trials += Trial("DESCONHECIDO", samples(hybrid, 23))
        }
        val labels = catalog.keys.toList() + outcomeBuckets
        val currentMatrix = Array(labels.size) { IntArray(labels.size) }
        val candidateMatrix = Array(labels.size) { IntArray(labels.size) }
        val currentTimes = mutableListOf<Long>()
        val candidateTimes = mutableListOf<Long>()
        val bean = ManagementFactory.getThreadMXBean() as? com.sun.management.ThreadMXBean
        val thread = Thread.currentThread().id
        var currentAllocation = 0L
        var candidateAllocation = 0L
        fun allocated() = bean?.takeIf { it.isThreadAllocatedMemoryEnabled }?.getThreadAllocatedBytes(thread)
            ?.coerceAtLeast(0) ?: 0L
        repeat(20) {
            val example = trials[it]
            current(example)
            model.classify(join(example.segments), example.segments.all { it.allContacts }, example.complete)
        }
        for (trial in trials) {
            val path = join(trial.segments)
            val row = labels.indexOf(trial.expected)
            val beforeCurrent = allocated()
            val currentStart = System.nanoTime()
            val a = current(trial)
            currentTimes.add(System.nanoTime() - currentStart)
            currentAllocation += allocated() - beforeCurrent
            val beforeCandidate = allocated()
            val candidateStart = System.nanoTime()
            val b = model.classify(path, trial.segments.all { it.allContacts }, trial.complete)
            candidateTimes.add(System.nanoTime() - candidateStart)
            candidateAllocation += allocated() - beforeCandidate
            currentMatrix[row][labels.indexOf(a)]++
            candidateMatrix[row][labels.indexOf(b)]++
        }
        val positive = catalog.size * 4
        val negative = trials.size - positive
        fun report(name: String, matrix: Array<IntArray>, time: List<Long>, allocations: Long): String {
            val tp = catalog.keys.indices.sumOf { matrix[it][it] }
            val confused = catalog.keys.indices.sumOf { row -> catalog.keys.indices.sumOf { if (it == row) 0 else matrix[row][it] } }
            val fp = (catalog.size until labels.size).sumOf { row -> catalog.keys.indices.sumOf { matrix[row][it] } }
            val sorted = time.sorted()
            fun percentile(p: Double) = sorted[ceil(p * sorted.size).toInt()-1]
            assertEquals(trials.size, matrix.sumOf { it.sum() })
            assertEquals(4, matrix[0].sum())
            return "$name TP=$tp/$positive FP=$fp/$negative confusoes=$confused falsos_negativos=${positive-tp} " +
                "P50_ns=${percentile(.50)} P95_ns=${percentile(.95)} P99_ns=${percentile(.99)} " +
                "bytes_alocados_por_avaliacao=${allocations / trials.size}"
        }
        val summary = listOf("PILOTO_SINTETICO schema=1 feitiços=62 positivos=$positive negativos=$negative",
            report("segmentado", currentMatrix, currentTimes, currentAllocation),
            report("trajetória", candidateMatrix, candidateTimes, candidateAllocation)).joinToString("\n")
        println(summary)
        System.getenv("MMBR_TRAJECTORY_EVIDENCE_DIR")?.let { path ->
            val out = File(path)
            require(out.isDirectory)
            fun write(name: String, matrix: Array<IntArray>) = File(out, name).writeText(
                "esperado;" + labels.joinToString(";") + "\n" + labels.indices.joinToString("\n", postfix = "\n") {
                    labels[it] + ";" + matrix[it].joinToString(";")
                }
            )
            write("segmentado.csv", currentMatrix)
            write("trajetoria.csv", candidateMatrix)
            File(out, "piloto.txt").writeText(summary + "\n")
        }
        assertTrue(currentMatrix.take(62).count { it.sum() == 4 } == 62)
        assertEquals("INVÁLIDO", model.classify(samples(listOf(LabGesture.UP)).first().points, false, true))
    }
}

package br.com.mundomagia.domain

import kotlin.test.*

class WandLessonTest {
    private val rest = PhysicalImuCalibration(listOf(0.0, 0.0, 0.0), listOf(0.0, 0.0, 2048.0), 5.0)
    private var serial = 0
    private fun form(label: LabGesture?): ImuFeature {
        serial++
        val lane = label?.ordinal ?: (6 + serial % 3)
        return ImuFeature(List(96) { i -> (if (i % 9 == lane) .9 else 0.0) + (if (i == 95) serial * 1e-4 else 0.0) })
    }

    @Test fun aWholeLessonTeachesTheSixMovements() {
        val lesson = WandLesson(rest)
        assertEquals(36, lesson.total)
        assertNull(lesson.finish(null), "Uma aula pela metade não ensina")
        while (true) { val step = lesson.step ?: break; assertTrue(lesson.take(form(step.label))) }
        val model = assertNotNull(lesson.finish(null))
        assertEquals(1, model.version)
        LabGesture.entries.forEach { assertEquals(it, PhysicalTemplateLearning.classify(model, form(it))) }
        assertNull(PhysicalTemplateLearning.classify(model, form(null)))
    }

    @Test fun onlyWhatWasMixedUpIsAskedAgain() {
        val lesson = WandLesson(rest)
        var wrong = true
        while (true) {
            val step = lesson.step ?: break
            val swapped = wrong && step == WandLesson.Step(LabGesture.LEFT, true)
            if (swapped) wrong = false
            assertTrue(lesson.take(form(if (swapped) LabGesture.RIGHT else step.label)))
        }
        assertNull(lesson.finish(null))
        assertFalse(lesson.stuck)
        assertEquals(35, lesson.done)
        assertEquals(WandLesson.Step(LabGesture.LEFT, false), lesson.step)
        while (true) { val step = lesson.step ?: break; assertTrue(lesson.take(form(step.label))) }
        assertNotNull(lesson.finish(null))
    }

    @Test fun theSameReadingNeverCountsTwice() {
        val lesson = WandLesson(rest)
        val one = form(LabGesture.UP)
        assertTrue(lesson.take(one)); assertFalse(lesson.take(one))
        assertEquals(1, lesson.done)
    }

    @Test fun everyWandMovementIsReadAsItselfByTheGames() {
        val now = 50_000L
        for (gesture in LabGesture.entries) for (held in listOf(1L, 400L, 9_000L)) {
            val points = WandDrawing.points(TrajectoryRecognizer.drawing(gesture), held, now)
            assertEquals(now, points.last().t)
            val calibration = MotionCalibrator.calibrate("a", Source.SIMULATED, TrajectoryRecognizer.stillFixture(now))
            assertEquals(gesture.id, TrajectoryRecognizer.recognize(GestureTrace("a", Source.SIMULATED, points, true), calibration, now, 1.0 - .1).spellId)
        }
    }

    @Test fun everyLessonAndPathCanBeAnsweredWithTheWand() {
        val questions = SchoolBook.allLessons.map { it.options } + AdventureBook.stories.flatMap { it.nodes }.filter { it.choices.isNotEmpty() }.map { n -> n.choices.map { it.label } }
        for (options in questions) {
            val ways = WandAnswer.of(options)
            assertEquals(options.size, ways.size)
            ways.forEachIndexed { i, way ->
                val answer = WandAnswer(ways)
                assertEquals(List(way.size - 1) { null } + i, way.map(answer::take), options.toString())
            }
        }
        val answer = WandAnswer(WandAnswer.simple(2))
        assertNull(answer.take(LabGesture.CIRCLE)); assertEquals(1, answer.take(LabGesture.RIGHT)); assertEquals(0, answer.progress)
    }
}

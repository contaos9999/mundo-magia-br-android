package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import kotlin.math.*

class MotionQualityEvaluatorTest {

    private fun feature(
        axis: Int = 0,
        direction: Double = 1.0,
        speed: Double = 1.0
    ) = ImuFeature(
        (0 until 16).flatMap { i ->
            (0 until 6).map { a ->
                if (a == axis)
                    direction*sin(PI*(i/15.0).pow(speed))
                else 0.0
            }
        }
    )

    @Test fun identicalMovementScores100() {
        val a = feature()
        val r = assertNotNull(
            MotionQualityEvaluator.evaluate(a,a)
        )
        assertEquals(100,r.similarity)
        assertEquals(100,r.direction)
        assertEquals(100,r.axisDistribution)
        assertEquals(100,r.regularity)
    }

    @Test fun rejectsStationarySignal() {
        val zero = ImuFeature(List(96){0.0})
        assertNull(
            MotionQualityEvaluator.evaluate(zero,feature())
        )
        assertNull(
            MotionQualityEvaluator.evaluate(feature(),zero)
        )
    }

    @Test fun detectsOppositeDirection() {
        val r = assertNotNull(
            MotionQualityEvaluator.evaluate(
                feature(direction=-1.0),feature()
            )
        )
        assertEquals(0,r.direction)
        assertTrue(r.guidance.contains("sentido"))
    }

    @Test fun detectsDifferentAxis() {
        val r = assertNotNull(
            MotionQualityEvaluator.evaluate(
                feature(axis=2),feature()
            )
        )
        assertEquals(0,r.axisDistribution)
    }

    @Test fun toleratesModerateSpeedVariation() {
        val r = assertNotNull(
            MotionQualityEvaluator.evaluate(
                feature(speed=1.2),feature()
            )
        )
        assertTrue(r.similarity >= 90)
    }

    @Test fun detectsIrregularSignal() {
        val reference = feature()
        val noisy = ImuFeature(
            reference.values.mapIndexed { i,v ->
                if(i%6==0)
                    (v+if((i/6)%2==0) 0.2 else -0.2)
                        .coerceIn(-1.0,1.0)
                else v
            }
        )
        val r = assertNotNull(
            MotionQualityEvaluator.evaluate(noisy,reference)
        )
        assertTrue(r.regularity < 75)
    }

    @Test fun allScoresRemainBounded() {
        for (axis in 0 until 6) {
            for (direction in listOf(-1.0,1.0)) {
                val r = assertNotNull(
                    MotionQualityEvaluator.evaluate(
                        feature(axis,direction,1.3),feature()
                    )
                )
                assertTrue(
                    listOf(
                        r.similarity,r.direction,
                        r.axisDistribution,r.regularity
                    ).all { it in 0..100 }
                )
                assertTrue(r.guidance.isNotBlank())
            }
        }
    }
}

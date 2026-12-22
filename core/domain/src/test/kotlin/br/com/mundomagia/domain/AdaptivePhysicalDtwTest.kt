package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import kotlin.math.*

class AdaptivePhysicalDtwTest {

    private fun feature(
        direction: Double = 1.0,
        speed: Double = 1.0,
        axis: Int = 0
    ) = ImuFeature(
        (0 until 16).flatMap { i ->
            val t = (i / 15.0).pow(speed)
            (0 until 6).map { a ->
                if (a == axis)
                    direction * sin(PI * t)
                else 0.0
            }
        }
    )

    @Test fun identicalMotionHasZeroDistance() {
        val a = feature()
        assertEquals(0.0, AdaptivePhysicalDtw.distance(a,a))
    }

    @Test fun speedVariationRemainsSimilar() {
        val a = feature()
        val b = feature(speed = 1.3)
        assertTrue(AdaptivePhysicalDtw.distance(a,b) < 0.04)
    }

    @Test fun oppositeDirectionIsMoreDistant() {
        val a = feature()
        assertTrue(
            AdaptivePhysicalDtw.distance(a,feature(-1.0)) >
            AdaptivePhysicalDtw.distance(a,feature(speed=1.3))
        )
    }

    @Test fun differentAxisIsMoreDistant() {
        val a = feature()
        assertTrue(
            AdaptivePhysicalDtw.distance(a,feature(axis=2)) >
            AdaptivePhysicalDtw.distance(a,feature(speed=1.3))
        )
    }

    @Test fun distanceIsSymmetricAndFinite() {
        val a = feature()
        val b = feature(speed=1.4)
        val ab = AdaptivePhysicalDtw.distance(a,b)
        val ba = AdaptivePhysicalDtw.distance(b,a)
        assertTrue(ab.isFinite() && ab >= 0)
        assertEquals(ab,ba,1e-10)
    }
}

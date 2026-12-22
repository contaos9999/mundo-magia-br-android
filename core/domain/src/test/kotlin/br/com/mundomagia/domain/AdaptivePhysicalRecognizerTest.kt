package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import kotlin.math.*

class AdaptivePhysicalRecognizerTest {

    private fun feature(
        axis: Int,
        direction: Double = 1.0,
        speed: Double = 1.0
    ) = ImuFeature(
        (0 until 16).flatMap { i ->
            (0 until 6).map { a ->
                if (a == axis)
                    direction * sin(PI * (i / 15.0).pow(speed))
                else 0.0
            }
        }
    )

    private fun references() =
        listOf(0.9, 1.0, 1.1).flatMap { speed ->
            listOf(
                AdaptivePhysicalRecognizer.Reference(
                    "spell.a", feature(0,1.0,speed)
                ),
                AdaptivePhysicalRecognizer.Reference(
                    "spell.b", feature(1,1.0,speed)
                )
            )
        }

    private fun recognize(f: ImuFeature) =
        AdaptivePhysicalRecognizer.recognize(
            f,references(),0.04,0.02
        )

    @Test fun recognizesMultipleReferences() {
        assertEquals("spell.a",recognize(feature(0)).spellId)
        assertEquals("spell.b",recognize(feature(1)).spellId)
    }

    @Test fun acceptsSpeedVariation() {
        assertEquals(
            "spell.a",
            recognize(feature(0,1.0,1.25)).spellId
        )
    }

    @Test fun rejectsUnknownMotion() {
        assertNull(recognize(feature(5)).spellId)
        assertNull(recognize(feature(0,-1.0)).spellId)
    }

    @Test fun rejectsAmbiguousMotion() {
        val a = feature(0)
        val b = feature(1)
        val mixed = ImuFeature(
            a.values.zip(b.values).map { (x,y) ->
                (x+y)/2.0
            }
        )
        val result = AdaptivePhysicalRecognizer.recognize(
            mixed,references(),0.5,0.02
        )
        assertNull(result.spellId)
        assertEquals("Movimento ambiguo",result.reason)
    }

    @Test fun rejectsDuplicateReferences() {
        val refs = references()
        assertNull(
            AdaptivePhysicalRecognizer.recognize(
                feature(0),refs+refs.first(),0.04,0.02
            ).spellId
        )
    }

    @Test fun rejectsInvalidThresholds() {
        for (limit in listOf(Double.NaN,Double.POSITIVE_INFINITY,0.0,-1.0)) {
            assertNull(
                AdaptivePhysicalRecognizer.recognize(
                    feature(0),references(),limit,0.02
                ).spellId
            )
        }
    }

    @Test fun rejectsInsufficientReferences() {
        assertNull(
            AdaptivePhysicalRecognizer.recognize(
                feature(0),references().take(4),0.04,0.02
            ).spellId
        )
    }
}

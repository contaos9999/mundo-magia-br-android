package br.com.mundomagia.domain

import kotlin.math.*

/**
 * Diagnostic comparison of normalized IMU features.
 * Scores are similarity indices, not probabilities.
 * Does not authorize actions or measure physical angles.
 */
object MotionQualityEvaluator {

    data class Assessment(
        val similarity: Int,
        val direction: Int,
        val axisDistribution: Int,
        val regularity: Int,
        val guidance: String
    )

    private fun score(value: Double): Int =
        (value.coerceIn(0.0,1.0)*100).roundToInt()

    private fun norm(v: List<Double>): Double =
        sqrt(v.sumOf { it*it })

    private fun distribution(f: ImuFeature): List<Double> {
        val energy = (0 until 6).map { axis ->
            (0 until 16).sumOf { i ->
                val x = f.values[i*6+axis]
                x*x
            }
        }
        val total = energy.sum()
        return energy.map { it/total }
    }

    private fun roughness(f: ImuFeature): Double {
        return (1 until 15).sumOf { i ->
            (0 until 6).sumOf { a ->
                abs(
                    f.values[(i+1)*6+a] -
                    2*f.values[i*6+a] +
                    f.values[(i-1)*6+a]
                )
            }
        }
    }

    fun evaluate(
        actual: ImuFeature,
        reference: ImuFeature
    ): Assessment? {

        val na = norm(actual.values)
        val nr = norm(reference.values)

        if (na < 0.1 || nr < 0.1) return null

        val similarity = score(
            1.0-AdaptivePhysicalDtw.distance(actual,reference)
        )

        val cosine = actual.values.zip(reference.values)
            .sumOf { (a,b) -> a*b }/(na*nr)

        val direction = score(cosine.coerceAtLeast(0.0))

        val axes = score(
            1.0-distribution(actual)
                .zip(distribution(reference))
                .sumOf { (a,b) -> abs(a-b) }/2.0
        )

        val ra = roughness(actual)
        val rr = roughness(reference)

        val regularity = score(
            1.0-abs(ra-rr)/maxOf(ra,rr,0.01)
        )

        val guidance = when {
            direction < 70 ->
                "Revise o sentido e a sequencia do movimento."
            axes < 70 ->
                "Revise os eixos predominantes do movimento."
            similarity < 80 ->
                "Observe novamente a demonstracao."
            regularity < 75 ->
                "Procure executar o movimento com regularidade."
            else ->
                "Movimento semelhante a referencia."
        }

        return Assessment(
            similarity,direction,axes,regularity,guidance
        )
    }
}

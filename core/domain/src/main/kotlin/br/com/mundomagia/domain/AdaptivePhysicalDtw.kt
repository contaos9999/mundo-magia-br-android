package br.com.mundomagia.domain

import kotlin.math.abs

/**
 * Experimental diagnostic comparison.
 * Raw normalized features only.
 * Never authorizes physical actions.
 */
object AdaptivePhysicalDtw {

    fun distance(a: ImuFeature, b: ImuFeature): Double {
        val n = 16
        val cost = Array(n + 1) {
            DoubleArray(n + 1) { Double.POSITIVE_INFINITY }
        }
        cost[0][0] = 0.0

        for (i in 1..n) {
            for (j in maxOf(1, i - 3)..minOf(n, i + 3)) {
                val local = (0 until 6).sumOf { axis ->
                    abs(
                        a.values[(i - 1) * 6 + axis] -
                        b.values[(j - 1) * 6 + axis]
                    )
                } / 6.0

                cost[i][j] = local + minOf(
                    cost[i - 1][j - 1],
                    cost[i - 1][j],
                    cost[i][j - 1]
                )
            }
        }
        return cost[n][n] / n
    }
}

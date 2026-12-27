package br.com.mundomagia.domain

/**
 * Experimental diagnostic recognition.
 * Does not grant physical authorization.
 */
object AdaptivePhysicalRecognizer {

    data class Reference(
        val spellId: String,
        val feature: ImuFeature
    )

    data class Result(
        val spellId: String?,
        val distance: Double?,
        val margin: Double?,
        val reason: String
    )

    fun recognize(
        feature: ImuFeature,
        references: List<Reference>,
        maxDistance: Double,
        minMargin: Double
    ): Result {

        fun reject(reason: String) =
            Result(null, null, null, reason)

        if (!maxDistance.isFinite() ||
            !minMargin.isFinite() ||
            maxDistance <= 0.0 ||
            minMargin <= 0.0
        ) return reject("Limites invalidos")

        if (references.size !in 6..1240 ||
            references.any { it.spellId.isBlank() }
        ) return reject("Referencias invalidas")

        if (references.map { it.feature }.distinct().size
            != references.size
        ) return reject("Referencias duplicadas")

        val groups = references.groupBy { it.spellId }

        if (groups.size !in 2..62 ||
            groups.values.any { it.size !in 3..20 }
        ) return reject("Referencias insuficientes")

        val scores = groups.map { (id, rows) ->
            val distances = rows.map {
                AdaptivePhysicalDtw.distance(
                    feature, it.feature
                )
            }.sorted()

            id to distances.take(3).average()
        }.sortedBy { it.second }

        val best = scores[0]
        val margin = scores[1].second - best.second

        if (best.second > maxDistance)
            return Result(
                null, best.second, margin,
                "Movimento desconhecido"
            )

        if (margin < minMargin)
            return Result(
                null, best.second, margin,
                "Movimento ambiguo"
            )

        return Result(
            best.first, best.second, margin,
            "Correspondencia diagnostica"
        )
    }
}

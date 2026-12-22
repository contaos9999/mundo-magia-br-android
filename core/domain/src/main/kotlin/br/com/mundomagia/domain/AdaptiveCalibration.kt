package br.com.mundomagia.domain

/**
 * Diagnostic calibration scope.
 * Does not create or replace security authorization.
 */
object AdaptiveCalibration {

    data class Scope(
        val profileId: String,
        val wandId: String,
        val connectionId: Long
    ) {
        fun valid() =
            profileId.isNotBlank() &&
            wandId.isNotBlank() &&
            connectionId >= 0
    }

    data class Baseline(
        val scope: Scope,
        val calibration: PhysicalImuCalibration,
        val createdAt: Long,
        val schemaVersion: Int = 1,
        val originalCalibration: PhysicalImuCalibration = calibration
    )

    fun create(
        scope: Scope,
        calibration: PhysicalImuCalibration,
        now: Long
    ): Baseline? {
        if (!scope.valid() || now < 0) return null
        return Baseline(scope,calibration,now)
    }

    fun compatible(
        baseline: Baseline,
        current: Scope,
        observed: PhysicalImuCalibration,
        now: Long
    ): Boolean {
        if (!current.valid() ||
            baseline.schemaVersion != 1 ||
            baseline.scope != current ||
            baseline.createdAt < 0 ||
            now < baseline.createdAt
        ) return false

        return baseline.originalCalibration.accepts(observed) &&
            baseline.calibration.accepts(observed)
    }

    fun refresh(
        baseline: Baseline,
        current: Scope,
        observed: PhysicalImuCalibration,
        now: Long
    ): Baseline? {
        if (!compatible(
            baseline,current,observed,now
        )) return null

        return Baseline(
            current,observed,now,
            originalCalibration = baseline.originalCalibration
        )
    }
}

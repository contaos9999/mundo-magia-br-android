package br.com.mundomagia.domain

enum class AcousticPolicyRejection {
    WRONG_SESSION,
    WRONG_IDENTITY,
    INVALID_SECURITY_CONTEXT,
    WRONG_PROFILE,
    INVALID_LEXICON,
    UNKNOWN,
    LOW_CONFIDENCE,
    AMBIGUOUS,
}

sealed interface AcousticPolicyDecision {
    data class Accepted(val match: AcousticOutcome.Match) : AcousticPolicyDecision
    data class Rejected(val reason: AcousticPolicyRejection) : AcousticPolicyDecision
}

object AcousticRecognitionPolicy {
    const val DEFAULT_MINIMUM_CONFIDENCE = 0.85

    fun evaluate(
        authority: ProtectedSessionAuthority,
        request: AcousticSessionRequest,
        outcome: AcousticOutcome,
        minimumConfidence: Double = DEFAULT_MINIMUM_CONFIDENCE,
    ): AcousticPolicyDecision {
        require(minimumConfidence.isFinite() && minimumConfidence in 0.0..1.0)
        if (outcome.sessionId != request.sessionId) {
            return reject(AcousticPolicyRejection.WRONG_SESSION)
        }
        if (outcome.identity != request.identity) {
            return reject(AcousticPolicyRejection.WRONG_IDENTITY)
        }
        if (authority.decisionForLocalContext(request.security) != PolicyDecision.LOCAL_ONLY) {
            return reject(AcousticPolicyRejection.INVALID_SECURITY_CONTEXT)
        }
        if (request.lexicon.entries.any {
                it.kind == AcousticEntryKind.PERSONAL && it.profileId != request.security.profileId
            }
        ) {
            return reject(AcousticPolicyRejection.WRONG_PROFILE)
        }
        val entry = request.lexicon.entries.firstOrNull {
            it.entryId == (outcome as? AcousticOutcome.Match)?.entryId
        }
        return when (outcome) {
            is AcousticOutcome.Unknown -> reject(
                when (outcome.reason) {
                    AcousticUnknownReason.AMBIGUOUS -> AcousticPolicyRejection.AMBIGUOUS
                    AcousticUnknownReason.LOW_CONFIDENCE -> AcousticPolicyRejection.LOW_CONFIDENCE
                    else -> AcousticPolicyRejection.UNKNOWN
                },
            )
            is AcousticOutcome.Match -> when {
                entry == null -> reject(AcousticPolicyRejection.INVALID_LEXICON)
                entry.kind == AcousticEntryKind.PERSONAL &&
                    entry.profileId != request.security.profileId ->
                    reject(AcousticPolicyRejection.WRONG_PROFILE)
                outcome.confidence < minimumConfidence -> reject(AcousticPolicyRejection.LOW_CONFIDENCE)
                else -> AcousticPolicyDecision.Accepted(outcome)
            }
        }
    }

    private fun reject(reason: AcousticPolicyRejection): AcousticPolicyDecision =
        AcousticPolicyDecision.Rejected(reason)
}

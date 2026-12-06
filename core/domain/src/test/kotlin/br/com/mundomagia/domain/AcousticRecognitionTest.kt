package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.assertEquals

class AcousticRecognitionTest {
    @Test fun acceptsOnlyAConfidentKnownEntryFromTheExactSessionAndVersions() {
        val request = AcousticTestFixtures.request()
        val outcome = AcousticOutcome.Match(
            sessionId = request.sessionId,
            identity = request.identity,
            entryId = "lumos",
            confidence = 0.91,
        )

        val decision = AcousticRecognitionPolicy.evaluate(AcousticTestFixtures.authority(), request, outcome)

        assertEquals(AcousticPolicyDecision.Accepted(outcome), decision)
    }

    @Test fun rejectsLowConfidenceAmbiguousUnknownWrongSessionAndLexiconEntry() {
        val request = AcousticTestFixtures.request()
        fun match(entryId: String = "lumos", confidence: Double = 0.91, sessionId: String = request.sessionId) =
            AcousticOutcome.Match(sessionId, request.identity, entryId, confidence)

        assertRejected(AcousticPolicyRejection.LOW_CONFIDENCE, request, match(confidence = 0.84))
        assertRejected(
            AcousticPolicyRejection.AMBIGUOUS,
            request,
            AcousticOutcome.Unknown(request.sessionId, request.identity, AcousticUnknownReason.AMBIGUOUS),
        )
        assertRejected(
            AcousticPolicyRejection.UNKNOWN,
            request,
            AcousticOutcome.Unknown(request.sessionId, request.identity, AcousticUnknownReason.NO_MATCH),
        )
        assertRejected(AcousticPolicyRejection.WRONG_SESSION, request, match(sessionId = "another-session"))
        assertRejected(AcousticPolicyRejection.INVALID_LEXICON, request, match(entryId = "not-in-snapshot"))
    }

    @Test fun rejectsWrongIdentityInvalidSecurityContextAndProfileLeak() {
        val request = AcousticTestFixtures.request()
        val wrongIdentity = request.identity.copy(engineVersion = "2.0")
        assertRejected(
            AcousticPolicyRejection.WRONG_IDENTITY,
            request,
            AcousticOutcome.Match(request.sessionId, wrongIdentity, "lumos", 0.99),
        )
        val invalidSecurity = request.copy(security = SecurityContext(-1, "profile-a"))
        assertRejected(
            AcousticPolicyRejection.INVALID_SECURITY_CONTEXT,
            invalidSecurity,
            AcousticOutcome.Match(invalidSecurity.sessionId, invalidSecurity.identity, "lumos", 0.99),
        )
        val revokedAuthority = AcousticTestFixtures.authority()
        assertEquals(PolicyDecision.LOCAL_ONLY, revokedAuthority.decisionForLocalContext(request.security))
        revokedAuthority.revokeAll()
        assertRejected(
            AcousticPolicyRejection.INVALID_SECURITY_CONTEXT,
            request,
            AcousticOutcome.Match(request.sessionId, request.identity, "lumos", 0.99),
            revokedAuthority,
        )
        val wrongProfile = request.copy(security = SecurityContext(1, "profile-b"))
        assertRejected(
            AcousticPolicyRejection.WRONG_PROFILE,
            wrongProfile,
            AcousticOutcome.Match(wrongProfile.sessionId, wrongProfile.identity, "personal-1", 0.99),
            AcousticTestFixtures.authority("profile-b"),
        )
    }

    private fun assertRejected(
        expected: AcousticPolicyRejection,
        request: AcousticSessionRequest,
        outcome: AcousticOutcome,
        authority: ProtectedSessionAuthority = AcousticTestFixtures.authority(),
    ) {
        assertEquals(
            AcousticPolicyDecision.Rejected(expected),
            AcousticRecognitionPolicy.evaluate(authority, request, outcome),
        )
    }
}

internal object AcousticTestFixtures {
    fun lexicon(): AcousticLexicon {
        val personal = personal("profile-a")
        return AcousticLexiconCodec.fromCatalogue(
            SpellBook.entries,
            personal,
            "profile-a",
            pronunciations(),
        )
    }

    fun personal(profileId: String) = listOf(
        PersonalSpell("personal-1", profileId, "Brilho Uno", LabGesture.UP, LabGesture.CIRCLE, PersonalEffect.STAR),
        PersonalSpell("personal-2", profileId, "Folha Serena", LabGesture.DOWN, LabGesture.ZIGZAG, PersonalEffect.FLOWER),
        PersonalSpell("personal-3", profileId, "Escudo Azul", LabGesture.LEFT, LabGesture.RIGHT, PersonalEffect.SHIELD),
        PersonalSpell("personal-4", profileId, "Estrela Longe", LabGesture.UP, LabGesture.RIGHT, PersonalEffect.STAR),
        PersonalSpell("personal-5", profileId, "Flor Clara", LabGesture.DOWN, LabGesture.CIRCLE, PersonalEffect.FLOWER),
    )

    fun pronunciations(): Map<String, List<AcousticPronunciation>> {
        val ids = SpellBook.entries.map { it.id } + personal("profile-a").map { it.id }
        return ids.mapIndexed { index, id ->
            id to listOf(ipaPronunciation(index))
        }.toMap()
    }

    fun ipaPronunciation(index: Int): AcousticPronunciation {
        var value = index + 1
        val encoded = mutableListOf<String>()
        val symbols = listOf("a", "b", "d", "e")
        do {
            encoded += symbols[value % symbols.size]
            value /= symbols.size
        } while (value > 0)
        return AcousticPronunciation(PhonemeAlphabet.IPA, encoded, 1)
    }

    fun manifest() = AcousticModelManifest(
        schemaVersion = 1,
        engineId = "offline-en-us-engine",
        engineVersion = "1.0.0",
        modelId = "offline-en-us-model",
        modelVersion = "2026.1",
        localeTag = "en-US",
        licenseId = "MIT",
        artifacts = listOf(AcousticArtifact("models/en-us.bin", 128, Sha256.parse("a".repeat(64)))),
    )

    fun request() = AcousticSessionRequest(
        sessionId = "session-a",
        security = SecurityContext(1, "profile-a"),
        model = manifest(),
        lexicon = lexicon(),
        sampleRateHz = 16_000,
        channels = 1,
        sampleFormat = "PCM_S16LE",
        startedAtElapsedMs = 1_000,
        maximumDurationMs = 5_000,
    )

    fun authority(profileId: String = "profile-a"): ProtectedSessionAuthority =
        ProtectedSessionAuthority { 0L }.also { it.bindProfile(profileId) }

    fun capabilities() = AcousticCapabilities(
        pcm16MonoSupported = true,
        sampleRatesHz = setOf(16_000),
        customLexiconSupported = true,
        customPhonemesSupported = true,
        supportedPhonemeAlphabets = setOf(PhonemeAlphabet.ARPABET, PhonemeAlphabet.IPA),
        explicitUnknownSupported = true,
        confidenceCalibrated = true,
        offlineVerified = true,
        maxConcurrentSessions = 1,
        lifecycleCancellable = true,
    )
}

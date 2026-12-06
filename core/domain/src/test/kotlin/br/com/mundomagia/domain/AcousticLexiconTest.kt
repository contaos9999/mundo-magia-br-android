package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class AcousticLexiconTest {
    @Test fun builds52CanonicalEntriesAndOnlyTheSelectedProfilesPersonalEntries() {
        val lexicon = AcousticTestFixtures.lexicon()

        assertEquals(57, lexicon.entries.size)
        assertEquals(52, lexicon.entries.count { it.kind == AcousticEntryKind.CANONICAL })
        assertEquals(5, lexicon.entries.count { it.kind == AcousticEntryKind.PERSONAL })
        assertEquals(setOf("profile-a"), lexicon.entries.mapNotNull { it.profileId }.toSet())
        assertEquals(SpellBook.entries.map { it.id }, lexicon.entries.take(52).map { it.entryId })
    }

    @Test fun hashIsDeterministicAcrossListOrderingButChangesWithARevision() {
        val lexicon = AcousticTestFixtures.lexicon()
        val reordered = lexicon.copy(
            entries = lexicon.entries.reversed().map {
                it.copy(pronunciations = it.pronunciations.reversed())
            },
        )
        val changed = lexicon.copy(
            entries = lexicon.entries.map {
                if (it.entryId == "lumos") {
                    it.copy(pronunciations = listOf(AcousticPronunciation(PhonemeAlphabet.ARPABET, listOf("L", "UW"), 2)))
                } else {
                    it
                }
            },
        )

        assertEquals(lexicon.sha256, reordered.sha256)
        assertTrue(lexicon.sha256.hex.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(lexicon.sha256, changed.sha256)
        assertEquals(lexicon.sha256, Sha256.parse(lexicon.sha256.hex.uppercase()))
    }

    @Test fun creationFreezesMutableEntriesPhonemesAndHash() {
        val phonemes = mutableListOf("L", "UW")
        val pronunciations = mutableListOf(
            AcousticPronunciation(PhonemeAlphabet.ARPABET, phonemes, 1),
        )
        val source = AcousticTestFixtures.lexicon()
        val entries = source.entries.mapTo(mutableListOf()) { entry ->
            if (entry.entryId == "lumos") {
                entry.copy(pronunciations = pronunciations)
            } else {
                entry
            }
        }
        val frozen = AcousticLexicon(source.schemaVersion, source.localeTag, entries)
        val originalHash = frozen.sha256

        phonemes[0] = "R"
        pronunciations.clear()
        entries.clear()

        val entry = frozen.entries.first { it.entryId == "lumos" }
        val pronunciation = entry.pronunciations.single()
        assertFailsWith<UnsupportedOperationException> { (frozen.entries as MutableList<AcousticLexiconEntry>).clear() }
        assertFailsWith<UnsupportedOperationException> { (entry.pronunciations as MutableList<AcousticPronunciation>).clear() }
        assertFailsWith<UnsupportedOperationException> { (pronunciation.phonemes as MutableList<String>)[0] = "R" }
        assertEquals(originalHash, frozen.sha256)
        assertEquals(originalHash, AcousticLexiconCodec.sha256(frozen))
        assertEquals(listOf("L", "UW"), pronunciation.phonemes)
    }

    @Test fun rejectsIncompleteDuplicateWrongProfileAndInvalidPronunciationLexicons() {
        assertFailsWith<IllegalArgumentException> {
            AcousticLexicon(
                AcousticLexicon.SCHEMA_VERSION,
                "en-US",
                AcousticTestFixtures.lexicon().entries.filter { it.kind == AcousticEntryKind.CANONICAL }.dropLast(1),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            val entries = AcousticTestFixtures.lexicon().entries
            AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, "en-US", entries + entries.first())
        }
        assertFailsWith<IllegalArgumentException> {
            AcousticLexiconCodec.fromCatalogue(
                SpellBook.entries,
                AcousticTestFixtures.personal("profile-a") + listOf(
                    PersonalSpell("intruder", "profile-b", "Intruso", LabGesture.UP, LabGesture.DOWN, PersonalEffect.STAR),
                ),
                "profile-a",
                AcousticTestFixtures.pronunciations(),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            AcousticPronunciation(PhonemeAlphabet.IPA, listOf(""), 1)
        }
    }

    @Test fun rejectsPersonalNameAndPhoneticConflictsWithOfficialOrOtherPersonalEntries() {
        val officialConflict = PersonalSpell(
            "conflict-official",
            "profile-a",
            "Lumoz",
            LabGesture.DOWN,
            LabGesture.ZIGZAG,
            PersonalEffect.STAR,
        )
        val duplicatedPersonal = AcousticTestFixtures.personal("profile-a").last().copy(
            id = "duplicate-personal",
            name = "Folha Serenna",
        )
        assertFailsWith<IllegalArgumentException> {
            AcousticLexiconCodec.fromCatalogue(
                SpellBook.entries,
                listOf(officialConflict),
                "profile-a",
                pronunciationsFor("conflict-official"),
            )
        }
        assertFailsWith<IllegalArgumentException> {
            AcousticLexiconCodec.fromCatalogue(
                SpellBook.entries,
                listOf(AcousticTestFixtures.personal("profile-a")[1], duplicatedPersonal),
                "profile-a",
                pronunciationsFor("personal-2", "duplicate-personal"),
            )
        }

        val source = AcousticTestFixtures.lexicon()
        val conflicting = source.entries.map { entry ->
            if (entry.entryId == "personal-1") {
                entry.copy(
                    pronunciations = listOf(
                        AcousticPronunciation(PhonemeAlphabet.ARPABET, listOf("L", "UW", "M"), 1),
                    ),
                )
            } else if (entry.entryId == "lumos") {
                entry.copy(
                    pronunciations = listOf(
                        AcousticPronunciation(PhonemeAlphabet.ARPABET, listOf("L", "UW", "M"), 1),
                    ),
                )
            } else {
                entry
            }
        }
        assertFailsWith<IllegalArgumentException> { AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, "en-US", conflicting) }
    }

    @Test fun comparesIpaAndArpabetCanonicallyAndRejectsUnadaptedEngineSymbols() {
        val source = AcousticTestFixtures.lexicon()
        val crossAlphabetConflict = source.entries.map { entry ->
            when (entry.entryId) {
                "lumos" -> entry.copy(
                    pronunciations = listOf(AcousticPronunciation(PhonemeAlphabet.IPA, listOf("l", "u"), 1)),
                )
                "personal-1" -> entry.copy(
                    pronunciations = listOf(AcousticPronunciation(PhonemeAlphabet.ARPABET, listOf("L", "UW"), 1)),
                )
                else -> entry
            }
        }
        assertFailsWith<IllegalArgumentException> { AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, "en-US", crossAlphabetConflict) }

        val unsupportedAdapter = source.entries.map { entry ->
            if (entry.entryId == "personal-1") {
                entry.copy(
                    pronunciations = listOf(
                        AcousticPronunciation(PhonemeAlphabet.ENGINE_SPECIFIC, listOf("TOKEN"), 1),
                    ),
                )
            } else {
                entry
            }
        }
        assertFailsWith<IllegalArgumentException> { AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, "en-US", unsupportedAdapter) }
    }

    @Test fun rejectsEquivalentArpabetAndIpaAffricatesAndUnstressedVowels() {
        val source = AcousticTestFixtures.lexicon()
        listOf(
            "CH" to "tʃ",
            "JH" to "dʒ",
            "AH0" to "ə",
            "ER0" to "ɚ",
        ).forEach { (arpabet, ipa) ->
            val entries = source.entries.map { entry ->
                when (entry.entryId) {
                    "lumos" -> entry.copy(
                        pronunciations = listOf(
                            AcousticPronunciation(PhonemeAlphabet.ARPABET, listOf(arpabet), 1),
                        ),
                    )
                    "personal-1" -> entry.copy(
                        pronunciations = listOf(
                            AcousticPronunciation(PhonemeAlphabet.IPA, listOf(ipa), 1),
                        ),
                    )
                    else -> entry
                }
            }
            assertFailsWith<IllegalArgumentException> { AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, "en-US", entries) }
        }
    }

    private fun pronunciationsFor(vararg personalIds: String): Map<String, List<AcousticPronunciation>> {
        val result = AcousticTestFixtures.pronunciations().toMutableMap()
        personalIds.forEachIndexed { index, id ->
            result[id] = listOf(AcousticTestFixtures.ipaPronunciation(52 + index))
        }
        result.keys.removeAll { key ->
            key.startsWith("personal-") && key !in personalIds
        }
        return result
    }
}

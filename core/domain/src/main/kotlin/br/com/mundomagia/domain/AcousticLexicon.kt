package br.com.mundomagia.domain

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Collections
import java.util.Locale

object AcousticPhonetics {
    const val CANONICAL_SCHEMA_VERSION = 2

    private val arpabetToCanonical = mapOf(
        "AA" to "ɑ", "AE" to "æ", "AH" to "ʌ", "AO" to "ɔ", "AW" to "aʊ",
        "AY" to "aɪ", "B" to "b", "CH" to "tʃ", "D" to "d", "DH" to "ð",
        "EH" to "ɛ", "ER" to "ɝ", "EY" to "eɪ", "F" to "f", "G" to "ɡ",
        "HH" to "h", "IH" to "ɪ", "IY" to "i", "JH" to "dʒ", "K" to "k",
        "L" to "l", "M" to "m", "N" to "n", "NG" to "ŋ", "OW" to "oʊ",
        "OY" to "ɔɪ", "P" to "p", "R" to "ɹ", "S" to "s", "SH" to "ʃ",
        "T" to "t", "TH" to "θ", "UH" to "ʊ", "UW" to "u", "V" to "v",
        "W" to "w", "Y" to "j", "Z" to "z", "ZH" to "ʒ",
    )
    private val canonicalIpa = arpabetToCanonical.values.toSet() + setOf(
        "a", "e", "o", "i", "u", "ə", "ɚ", "ɐ", "r", "t͡ʃ", "d͡ʒ",
    )

    fun canonicalize(pronunciation: AcousticPronunciation): List<String>? =
        when (pronunciation.alphabet) {
            PhonemeAlphabet.ARPABET -> pronunciation.phonemes.map { phoneme ->
                val normalized = Normalizer.normalize(phoneme.trim().uppercase(Locale.ROOT), Normalizer.Form.NFKC)
                when (normalized) {
                    "AH0" -> "ə"
                    "ER0" -> "ɚ"
                    else -> arpabetToCanonical[normalized.replace(Regex("[0-2]$"), "")]
                }
            }.takeIf { it.none { value -> value == null } }?.filterNotNull()?.map(::normalizeCanonicalIpa)
            PhonemeAlphabet.IPA -> pronunciation.phonemes.map { phoneme ->
                Normalizer.normalize(phoneme.trim().lowercase(Locale.ROOT), Normalizer.Form.NFKC)
                    .replace("ˈ", "")
                    .replace("ˌ", "")
                    .replace("ː", "")
                    .replace("g", "ɡ")
                    .replace("tʃ", "t͡ʃ")
                    .replace("dʒ", "d͡ʒ")
            }.takeIf { it.all { value -> value in canonicalIpa } }
            PhonemeAlphabet.ENGINE_SPECIFIC -> null
        }

    fun key(pronunciation: AcousticPronunciation): String =
        CANONICAL_SCHEMA_VERSION.toString() + ":" +
            requireNotNull(canonicalize(pronunciation)) {
                "No validated phonetic adapter for ${pronunciation.alphabet}"
            }.joinToString(separator = "\u001f")

    private fun normalizeCanonicalIpa(value: String): String =
        value.replace("tʃ", "t͡ʃ").replace("dʒ", "d͡ʒ")
}

private fun pronunciationKey(pronunciation: AcousticPronunciation): String =
    AcousticPhonetics.key(pronunciation)

data class Sha256 private constructor(val hex: String) {
    init {
        require(hex.matches(Regex("[0-9a-f]{64}")))
    }

    companion object {
        fun parse(value: String): Sha256 = Sha256(value.lowercase()).also {
            require(value.trim() == value)
        }
    }
}

enum class AcousticEntryKind { CANONICAL, PERSONAL }
enum class PhonemeAlphabet { IPA, ARPABET, ENGINE_SPECIFIC }

data class AcousticPronunciation(
    val alphabet: PhonemeAlphabet,
    val phonemes: List<String>,
    val revision: Int,
) {
    init {
        require(revision >= 1)
        require(phonemes.isNotEmpty() && phonemes.size <= 64)
        require(phonemes.all { it.isNotBlank() && it.length <= 32 && it.none(Char::isISOControl) })
    }
}

data class AcousticLexiconEntry(
    val entryId: String,
    val displayName: String,
    val profileId: String?,
    val kind: AcousticEntryKind,
    val pronunciations: List<AcousticPronunciation>,
) {
    init {
        require(entryId.isNotBlank() && entryId.length <= 128 && entryId.none(Char::isISOControl))
        require(displayName.isNotBlank() && displayName.length <= 80 && displayName.none(Char::isISOControl))
        require(pronunciations.isNotEmpty() && pronunciations.size <= 8)
        require(kind != AcousticEntryKind.PERSONAL || !profileId.isNullOrBlank())
        require(kind != AcousticEntryKind.CANONICAL || profileId == null)
        require(profileId == null || (profileId.length <= 128 && profileId.none(Char::isISOControl)))
    }
}

class AcousticLexicon(
    val schemaVersion: Int,
    val localeTag: String,
    entries: List<AcousticLexiconEntry>,
) {
    val entries: List<AcousticLexiconEntry> = Collections.unmodifiableList(entries.map { entry ->
        entry.copy(
            pronunciations = Collections.unmodifiableList(entry.pronunciations.map { pronunciation ->
                pronunciation.copy(phonemes = Collections.unmodifiableList(ArrayList(pronunciation.phonemes)))
            }),
        )
    })
    val sha256: Sha256 = AcousticLexiconCodec.sha256(this)

    init {
        require(schemaVersion == SCHEMA_VERSION)
        require(localeTag == AcousticLimits.LOCALE_EN_US)
        require(this.entries.isNotEmpty())
        require(this.entries.map { it.entryId }.distinct().size == this.entries.size)
        val canonical = this.entries.filter { it.kind == AcousticEntryKind.CANONICAL }
        require(canonical.size == SpellBook.entries.size)
        require(canonical.associate { it.entryId to it.displayName } ==
            SpellBook.entries.associate { it.id to it.name })
        val personal = this.entries.filter { it.kind == AcousticEntryKind.PERSONAL }
        require(personal.size <= 30)
        val personalProfiles = personal.map { it.profileId }.distinct()
        require(personalProfiles.size <= 1)
        require(personal.none { personalEntry ->
            canonical.any { PersonalSpellRules.conflicts(personalEntry.displayName, it.displayName) }
        })
        require(personal.indices.all { left ->
            personal.indices.drop(left + 1).all { right ->
                !PersonalSpellRules.conflicts(personal[left].displayName, personal[right].displayName)
            }
        })
        val pronunciationKeys = this.entries.flatMap { entry ->
            entry.pronunciations.map { pronunciation ->
                entry.entryId to pronunciationKey(pronunciation)
            }
        }
        require(pronunciationKeys.groupBy { it.second }.values.all { matches ->
            matches.map { it.first }.distinct().size == 1
        })
    }

    companion object {
        const val SCHEMA_VERSION = 2
    }

    fun copy(
        schemaVersion: Int = this.schemaVersion,
        localeTag: String = this.localeTag,
        entries: List<AcousticLexiconEntry> = this.entries,
    ) = AcousticLexicon(schemaVersion, localeTag, entries)

    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is AcousticLexicon &&
                schemaVersion == other.schemaVersion &&
                localeTag == other.localeTag &&
                entries == other.entries)

    override fun hashCode(): Int = 31 * (31 * schemaVersion + localeTag.hashCode()) + entries.hashCode()

    override fun toString(): String =
        "AcousticLexicon(schemaVersion=$schemaVersion, localeTag=$localeTag, entries=$entries)"
}

object AcousticLexiconCodec {
    private val domain = "MMBR_ACOUSTIC_LEXICON_V2".toByteArray(Charsets.UTF_8)

    fun canonicalBytes(lexicon: AcousticLexicon): ByteArray {
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.writeInt(domain.size)
            data.write(domain)
            data.writeInt(lexicon.schemaVersion)
            data.writeInt(AcousticPhonetics.CANONICAL_SCHEMA_VERSION)
            writeText(data, lexicon.localeTag)
            val entries = lexicon.entries.sortedWith(
                compareBy<AcousticLexiconEntry> { it.entryId }
                    .thenBy { it.kind.name }
                    .thenBy { it.profileId ?: "" },
            )
            data.writeInt(entries.size)
            entries.forEach { entry ->
                writeText(data, entry.entryId)
                writeText(data, entry.displayName)
                writeText(data, entry.kind.name)
                if (entry.profileId == null) {
                    data.writeBoolean(false)
                } else {
                    data.writeBoolean(true)
                    writeText(data, entry.profileId)
                }
                val pronunciations = entry.pronunciations.sortedWith(
                    compareBy<AcousticPronunciation> { it.alphabet.name }
                        .thenBy { it.revision }
                        .thenBy { it.phonemes.joinToString("\u0000") },
                )
                data.writeInt(pronunciations.size)
                pronunciations.forEach { pronunciation ->
                    writeText(data, pronunciation.alphabet.name)
                    data.writeInt(pronunciation.revision)
                    data.writeInt(pronunciation.phonemes.size)
                    pronunciation.phonemes.forEach { writeText(data, it) }
                }
            }
        }
        return output.toByteArray()
    }

    fun sha256(lexicon: AcousticLexicon): Sha256 {
        val digest = MessageDigest.getInstance("SHA-256").digest(canonicalBytes(lexicon))
        return Sha256.parse(digest.joinToString(separator = "") { "%02x".format(it.toInt() and 0xff) })
    }

    fun fromCatalogue(
        spellBook: List<SpellEntry>,
        personal: List<PersonalSpell>,
        profileId: String,
        pronunciations: Map<String, List<AcousticPronunciation>>,
    ): AcousticLexicon {
        require(profileId.isNotBlank() && profileId.length <= 128 && profileId.none(Char::isISOControl))
        require(spellBook.map { it.id } == SpellBook.entries.map { it.id })
        require(spellBook.map { it.name } == SpellBook.entries.map { it.name })
        require(personal.all { it.profileId == profileId })
        require(personal.all { PersonalSpellRules.valid(it, personal) })
        require(personal.map { it.id }.distinct().size == personal.size)
        require(personal.map { it.id }.none { id -> spellBook.any { it.id == id } })
        val required = spellBook.map { it.id } + personal.map { it.id }
        require(pronunciations.keys == required.toSet())
        val canonical = spellBook.map { spell ->
            AcousticLexiconEntry(
                entryId = spell.id,
                displayName = spell.name,
                profileId = null,
                kind = AcousticEntryKind.CANONICAL,
                pronunciations = pronunciations.getValue(spell.id),
            )
        }
        val personalEntries = personal.map { spell ->
            AcousticLexiconEntry(
                entryId = spell.id,
                displayName = spell.name,
                profileId = profileId,
                kind = AcousticEntryKind.PERSONAL,
                pronunciations = pronunciations.getValue(spell.id),
            )
        }
        return AcousticLexicon(AcousticLexicon.SCHEMA_VERSION, AcousticLimits.LOCALE_EN_US, canonical + personalEntries)
    }

    private fun writeText(data: DataOutputStream, value: String) {
        val bytes = value.toByteArray(Charsets.UTF_8)
        data.writeInt(bytes.size)
        data.write(bytes)
    }
}

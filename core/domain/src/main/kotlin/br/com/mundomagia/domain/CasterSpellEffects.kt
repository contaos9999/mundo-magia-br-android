package br.com.mundomagia.domain

data class CasterEffectCapabilities(val led: Boolean = false, val vibration: Boolean = false)

class CasterSpellEffect internal constructor(
    val spellId: String,
    val audioId: String,
    val localOnly: Boolean,
    private val color: CasterMacroCommand.Led,
    private val holdMs: Int,
    private val vibrationMs: Int,
) {
    fun frame(capabilities: CasterEffectCapabilities, attPayload: Int): ByteArray? {
        if (localOnly || !capabilities.led || attPayload !in CasterAtt.DEFAULT_PAYLOAD..CasterProtocol.MAX_ATTRIBUTE_BYTES) return null
        if (spellId == "nox") return CasterProtocol.clear()
        return sequence(capabilities, attPayload)?.next()
    }

    fun sequence(capabilities: CasterEffectCapabilities, attPayload: Int): CasterMacroSequence? {
        if (localOnly || spellId == "nox" || !capabilities.led ||
            attPayload !in CasterAtt.DEFAULT_PAYLOAD..CasterProtocol.MAX_ATTRIBUTE_BYTES) return null
        val commands = buildList {
            add(color)
            if (capabilities.vibration && vibrationMs > 0) add(CasterMacroCommand.Vibrate(vibrationMs))
            add(CasterMacroCommand.Wait(holdMs))
            add(CasterMacroCommand.Clear)
        }
        // The observed single-frame probe does not establish firmware continuation.
        return CasterMacro.sequence(commands, attPayload)
    }
}

object CasterSpellEffects {
    private data class Style(val rgb: Triple<Int, Int, Int>, val fadeMs: Int, val holdMs: Int, val vibrationMs: Int = 0)
    private val styles = mapOf(
        CanonicalSpellCategory.LIGHT to Style(Triple(32, 28, 16), 80, 380),
        CanonicalSpellCategory.SUMMONING to Style(Triple(30, 17, 6), 130, 320),
        CanonicalSpellCategory.MOVEMENT to Style(Triple(14, 25, 32), 140, 270, 120),
        CanonicalSpellCategory.PROTECTION to Style(Triple(8, 21, 32), 100, 400, 180),
        CanonicalSpellCategory.RESTORATION to Style(Triple(14, 32, 18), 150, 330),
        CanonicalSpellCategory.ELEMENTAL to Style(Triple(10, 28, 32), 110, 350),
        CanonicalSpellCategory.TRANSFORMATION to Style(Triple(28, 14, 29), 160, 300),
        CanonicalSpellCategory.ACCESS to Style(Triple(25, 19, 9), 100, 280),
        CanonicalSpellCategory.REVELATION to Style(Triple(19, 14, 32), 180, 330),
        CanonicalSpellCategory.SIGNAL to Style(Triple(32, 16, 8), 85, 300),
        CanonicalSpellCategory.DISRUPTION to Style(Triple(28, 9, 15), 95, 280, 120),
    )
    private val byId = CanonicalSpell62.records.associate { record ->
        val id = record.spell.id
        val policy = checkNotNull(CanonicalSpellPolicy.find(id))
        val style = styles.getValue(policy.category)
        val (red, green, blue) = style.rgb
        id to CasterSpellEffect(id, id, policy.restrictedFiction || id == "incendio",
            CasterMacroCommand.Led(0, red, green, blue, style.fadeMs), style.holdMs, style.vibrationMs)
    }

    fun find(spellId: String): CasterSpellEffect? = byId[spellId]
}

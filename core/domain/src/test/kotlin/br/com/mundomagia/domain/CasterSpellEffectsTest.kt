package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class CasterSpellEffectsTest {
    @Test fun everyCanonicalSpellKeepsItsAudioAndHasAConservativePhysicalPolicy() {
        val ids = CanonicalSpell62.records.map { it.spell.id }
        assertEquals(62, ids.size)
        val enabled = CasterEffectCapabilities(led = true, vibration = true)
        for (id in ids) {
            val effect = assertNotNull(CasterSpellEffects.find(id))
            assertEquals(id, effect.spellId)
            assertEquals(id, effect.audioId)
            assertNull(effect.frame(CasterEffectCapabilities(), CasterAtt.DEFAULT_PAYLOAD))
            assertNull(effect.frame(enabled, CasterAtt.DEFAULT_PAYLOAD - 1))
            val restricted = checkNotNull(CanonicalSpellPolicy.find(id)).restrictedFiction || id == "incendio"
            val frame = effect.frame(enabled, CasterAtt.DEFAULT_PAYLOAD)
            if (restricted) {
                assertNull(frame, id)
            } else if (id == "nox") {
                assertContentEquals(CasterProtocol.clear(), frame)
            } else {
                val encoded = assertNotNull(frame, id)
                assertEquals(0x68, encoded.first().toInt())
                assertEquals(0x22, encoded[1].toInt())
                assertTrue(encoded.size <= CasterAtt.DEFAULT_PAYLOAD)
                assertEquals(0x20, encoded.last().toInt())
            }
        }
        assertNull(CasterSpellEffects.find("unknown"))
    }

    @Test fun optionalMotorRequiresSeparateEvidenceAndEffectUsesTheExistingRateGate() {
        val effect = assertNotNull(CasterSpellEffects.find("protego"))
        val light = assertNotNull(effect.frame(CasterEffectCapabilities(led = true), 20))
        val both = assertNotNull(effect.frame(CasterEffectCapabilities(led = true, vibration = true), 20))
        assertEquals(light.size + 3, both.size)
        assertEquals(0x10, light[8].toInt())
        assertEquals(0x50, both[8].toInt())
        val gate = LabSecurity()
        assertTrue(gate.grant(gate.bind(CasterKind.WAND), true, 0))
        assertFalse(gate.allow(LabAction.SPELL_EFFECT, Source.SIMULATED, 0, true))
        assertFalse(gate.allow(LabAction.SPELL_EFFECT, Source.REAL, 0, false))
        assertTrue(gate.allow(LabAction.SPELL_EFFECT, Source.REAL, 0, true))
        assertFalse(gate.allow(LabAction.VIBRATION, Source.REAL, 2499, true))
        assertTrue(gate.allow(LabAction.SPELL_EFFECT, Source.REAL, 2500, true))
        gate.revoke()
        assertFalse(gate.allow(LabAction.SPELL_EFFECT, Source.REAL, 5000, true))
        assertTrue(gate.grant(gate.bind(CasterKind.BOX), true, 5000))
        assertFalse(gate.allow(LabAction.SPELL_EFFECT, Source.REAL, 5000, true))
    }
}

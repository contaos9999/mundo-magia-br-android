package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class IndependentAudioV3HTest {
    @Test fun legacySettingsRetainBothChannelsAndMasterGate(){
        val legacy=PreferencesSchema.decode(1,true,"STANDARD",false)
        assertTrue(legacy.narrationSound)
        assertTrue(legacy.spellSound)
        val separated=PreferencesSchema.decode(1,true,"STRICT",true,false,true)
        assertFalse(separated.narrationSound)
        assertTrue(separated.spellSound)
        assertTrue(separated.sound)
        val masterOff=separated.copy(sound=false)
        assertFalse(masterOff.sound)
        assertFails{PreferencesSchema.decode(999,true,"STANDARD")}
    }
}

package br.com.mundomagia.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CinematicGestureSoundV3ITest {
    @Test fun eachSimulatorGestureUsesItsOwnBundledClip(){
        val paths=LabGesture.entries.map(CinematicGestureSound::asset)
        assertEquals(6,paths.size)
        assertEquals(6,paths.distinct().size)
        assertTrue(paths.all{it.matches(Regex("cinematic_sfx_v34/[a-z]+\\.ogg"))})
        assertEquals("cinematic_sfx_v34/ascensao.ogg",CinematicGestureSound.asset(LabGesture.UP))
        assertEquals("cinematic_sfx_v34/descida.ogg",CinematicGestureSound.asset(LabGesture.DOWN))
    }
}

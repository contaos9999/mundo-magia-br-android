package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*

class VirtualSceneCodecTest {
    @Test fun roundTripWithoutArmingSession() {
        val scene = VirtualScene("Luz mágica", listOf(VirtualAction(VirtualOperation.LIGHT_POWER,1),
            VirtualAction(VirtualOperation.LIGHT_BRIGHTNESS,32), VirtualAction(VirtualOperation.TV_POWER,0)),
            SceneWindow(480,1320,"America/Bahia"))
        val restored = VirtualSceneCodec.decode(VirtualSceneCodec.encode(scene))
        assertEquals(scene,restored)
        val engine = VirtualSceneEngine()
        val event = PreviewInvocation("e","s","p",Source.SIMULATED,Context.LAB,100)
        assertNotNull(engine.run(restored,event,100,0).blockedReason)
        assertTrue(engine.snapshot().values.all { it == 0 })
    }
    @Test fun rejectsVersionCorruptionAndOutOfRange() {
        val scene = VirtualScene("Cinema",listOf(VirtualAction(VirtualOperation.TV_POWER,1)))
        val raw = VirtualSceneCodec.encode(scene)
        assertFails { VirtualSceneCodec.decode("2"+raw.drop(1)) }
        assertFails { VirtualSceneCodec.decode(raw.replace("TV_POWER:1","TV_POWER:2")) }
        assertFails { VirtualSceneCodec.decode(raw.replace("TV_POWER","UNKNOWN")) }
        assertFails { VirtualSceneCodec.decode(raw+"|extra") }
        assertFails { VirtualSceneCodec.decode(raw.dropLast(1)) }
    }
}

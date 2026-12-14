package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.time.Instant

class VirtualSceneTest {
    private val scene=VirtualScene("Cinema",listOf(VirtualAction(VirtualOperation.LIGHT_BRIGHTNESS,25),VirtualAction(VirtualOperation.TV_POWER,1)))
    private val event=PreviewInvocation("e","s","p",Source.SIMULATED,Context.LAB,1000)
    @Test fun denyByDefaultAndNoRealOrGameAction(){
        val e=VirtualSceneEngine();assertNotNull(e.run(scene,event,1001,0).blockedReason)
        e.open(PreviewSession("s","p",0,10000))
        assertNotNull(e.run(scene,event.copy(source=Source.REAL),1001,0).blockedReason)
        assertNotNull(e.run(scene,event.copy(context=Context.GAME),1001,0).blockedReason)
        assertNotNull(e.run(scene,event.copy(profileId="q"),1001,0).blockedReason)
        assertNotNull(e.run(scene,event,7000,0).blockedReason)
        assertEquals(0,e.snapshot()[VirtualOperation.TV_POWER])
        assertNull(e.run(scene,event,1001,0).blockedReason)
        assertNotNull(e.run(scene,event,1002,0).blockedReason)
        e.stop();assertNotNull(e.run(scene,event.copy(eventId="f"),1003,0).blockedReason)
    }
    @Test fun partialFailureAndExplicitRestoration(){
        val e=VirtualSceneEngine();e.open(PreviewSession("s","p",0,10000))
        val r=e.run(scene,event,1001,0,VirtualDevice.TELEVISION)
        assertTrue(r.partial);assertEquals(25,e.snapshot()[VirtualOperation.LIGHT_BRIGHTNESS]);assertEquals(0,e.snapshot()[VirtualOperation.TV_POWER])
        assertTrue(e.restore(1002));assertEquals(0,e.snapshot()[VirtualOperation.LIGHT_BRIGHTNESS]);assertFalse(e.restore(1003))
    }
    @Test fun limitsAndOvernightWindow(){
        assertFalse(VirtualScene("a",listOf(VirtualAction(VirtualOperation.TV_VOLUME,31))).valid())
        val w=SceneWindow(22*60,6*60,"America/Bahia")
        assertTrue(w.permits(Instant.parse("2026-11-30T04:00:00Z").toEpochMilli()))
        assertFalse(w.permits(Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()))
        val e=VirtualSceneEngine();e.open(PreviewSession("s","p",0,10000))
        assertNotNull(e.run(scene.copy(window=w),event,1001,Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()).blockedReason)
    }
    @Test fun rejectsCustomNameCollisions(){
        assertFalse(CustomSpellRules.validName(" LÚMOS ",emptyList()))
        assertFalse(CustomSpellRules.validName("Brilho local",listOf("brilho local")))
        assertTrue(CustomSpellRules.validName("Brilho azul",emptyList()))
    }
}

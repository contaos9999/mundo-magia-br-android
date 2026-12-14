package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.time.Instant
class LightingScheduleTest {
    val start=Instant.parse("2026-11-30T14:00:00Z").toEpochMilli()
    val scene=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(480,1320,"America/Bahia"))
    val s=LightingSchedule(scene,720,setOf(1,3),start,1000,4)
    val due=start+3600000
    @Test fun dueOnceNoCatchup(){
        assertNull(s.due(due-1,3600999,4,0))
        assertEquals(due,s.due(due,3601000,4,0))
        assertNull(s.due(due+1,3601001,4,due))
        assertNull(s.due(due+1200000,4801000,4,0))
        assertNull(s.due(due+86400000,90001000,4,0))
    }
    @Test fun boundsAndClockChanges(){
        assertNull(s.due(due,3601000,5,0));assertNull(s.due(due,1000,4,0))
        assertFalse(s.copy(scene=scene.copy(steps=listOf(ResidentialStep("media_player.tv",true)))).valid())
        assertFalse(s.copy(scene=scene.copy(steps=scene.steps+ResidentialStep("light.b",true))).valid())
        assertFalse(s.live(s.expires,1000+7*86400000,4))
    }
}

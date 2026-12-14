package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.time.Instant
class SceneSpellPolicyTest {
    private val scene=ResidentialScene("Luzes",SceneProvider.HA,"https://192.168.1.8",listOf(ResidentialStep("light.a",true)),SceneWindow(480,1320,"America/Bahia"),"lumos")
    private val wall=Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
    private val event=VoiceLightEvent("id","lumos",.97,Source.REAL,1100)
    @Test fun limitsBindingsByOperationAndDevice(){
        assertTrue(scene.valid());assertFalse(scene.copy(spellId="nox").valid())
        assertFalse(scene.copy(spellId="accio").valid());assertFalse(scene.copy(spellId="incendio").valid())
        assertFalse(scene.copy(steps=listOf(ResidentialStep("light.a",false))).valid())
        assertTrue(scene.copy(spellId="accio",steps=listOf(ResidentialStep("media_player.tv",true))).valid())
    }
    @Test fun freshRealVoiceOnlyAndOneShot(){
        val grant=ArmedSceneSpell(scene,1000)
        assertFalse(grant.accept(event.copy(source=Source.SIMULATED),1200,wall,true,true))
        assertFalse(grant.accept(event.copy(confidence=.94),1200,wall,true,true))
        assertFalse(grant.accept(event,1200,wall,false,true))
        assertFalse(grant.accept(event,1200,wall,true,false))
        assertFalse(grant.accept(event,1200,wall-12*3600000,true,true))
        assertTrue(grant.accept(event,1200,wall,true,true))
        assertFalse(grant.accept(event,1200,wall,true,true))
        val revoked=ArmedSceneSpell(scene,1000);revoked.revoke();assertFalse(revoked.accept(event,1200,wall,true,true))
        assertFalse(ArmedSceneSpell(scene,1000).accept(event,16000,wall,true,true))
    }
    @Test fun independentMatterPermitsOnlyExplicitLightSpells(){
        val matter=scene.copy(provider=SceneProvider.INDEPENDENT_MATTER,base="https://controller.example",steps=listOf(ResidentialStep("lamp",true)))
        assertTrue(matter.valid())
        assertFalse(matter.copy(spellId="accio").valid())
        assertFalse(matter.copy(spellId="nox").valid())
        val off=matter.copy(steps=listOf(ResidentialStep("lamp",false)),spellId="nox")
        assertTrue(off.valid())
        val grant=ArmedSceneSpell(matter,1000)
        assertFalse(grant.accept(event.copy(source=Source.SIMULATED),1200,wall,true,true))
        assertTrue(grant.accept(event,1200,wall,true,true))
        assertFalse(grant.accept(event,1200,wall,true,true))
    }

}

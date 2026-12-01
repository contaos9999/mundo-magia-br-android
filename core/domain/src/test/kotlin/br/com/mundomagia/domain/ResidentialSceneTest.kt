package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.time.Instant
class ResidentialSceneTest {
    private val scene=ResidentialScene("Luzes",SceneProvider.HA,"https://192.168.1.8",listOf(ResidentialStep("light.a",true),ResidentialStep("light.b",true)),SceneWindow(480,1320,"America/Bahia"))
    private val wall=Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
    private class Port:ResidentialPort{
        var writes=0;var fail=false;var active=true;var state=mutableMapOf("light.a" to false,"light.b" to false)
        override fun read(step:ResidentialStep)=state[step.resource]
        override fun write(step:ResidentialStep):Boolean{writes++;if(fail)return false;state[step.resource]=step.on;return true}
    }
    @Test fun oneShotAndReadback(){
        val p=Port();val g=ResidentialGrant(scene,100)
        assertTrue(scene.valid());assertEquals(0,g.execute(true,true,p,{101},{wall},{true}).remaining)
        assertEquals(2,p.writes);assertEquals(2,g.execute(true,true,p,{102},{wall},{true}).remaining);assertEquals(2,p.writes)
    }
    @Test fun denialExpiryAndUncertainStop(){
        val p=Port()
        for(g in listOf(ResidentialGrant(scene,0),ResidentialGrant(scene,100))){
            val res=g.execute(false,true,p,{101},{wall},{true});assertEquals(2,res.remaining)
        }
        assertEquals(2,ResidentialGrant(scene,0).execute(true,true,p,{60000},{wall},{true}).remaining)
        assertEquals(2,ResidentialGrant(scene,0).execute(true,true,p,{1},{wall-12*3600000},{true}).remaining)
        assertEquals(0,p.writes)
        p.fail=true;val res=ResidentialGrant(scene,0).execute(true,true,p,{1},{wall},{true})
        assertEquals(1,res.remaining);assertEquals(HomeResult.REQUESTED_UNCONFIRMED,res.steps.single().result.result);assertEquals(1,p.writes)
    }
    @Test fun invalidAndRevocation(){
        val tv=scene.copy(provider=SceneProvider.SAMSUNG_HA,steps=listOf(ResidentialStep("media_player.tv",true)))
        assertTrue(tv.valid());assertFalse(tv.copy(steps=listOf(ResidentialStep("light.tv",true))).valid())
        assertEquals("webostv",SceneProvider.LG_WEBOS_HA.platform)
        assertFalse(scene.copy(base="http://192.168.1.8").valid())
        assertFalse(scene.copy(steps=listOf(ResidentialStep("lock.front",true))).valid())
        assertFalse(scene.copy(steps=scene.steps+scene.steps.first()).valid())
        val p=Port();var checks=0
        val res=ResidentialGrant(scene,0).execute(true,true,p,{1},{wall},{++checks<3})
        assertEquals(1,p.writes);assertEquals(1,res.remaining);assertEquals(HomeResult.REQUESTED_UNCONFIRMED,res.steps.single().result.result)
    }
    @Test fun independentMatterSceneValidatesRealBrokerAddressAndRestrictedSpellBindings() {
        val step = ResidentialStep("luz-escritorio", true)
        val scene = ResidentialScene(
            "Escritório", SceneProvider.INDEPENDENT_MATTER, "https://matter.lan:8443",
            listOf(step), SceneWindow(0, 60, "America/Bahia"),
        )
        assertTrue(scene.valid())
        assertTrue(scene.copy(spellId = "lumos").valid())
        assertFalse(scene.copy(spellId = "nox").valid())
        assertFalse(scene.copy(spellId = "accio").valid())
        assertTrue(scene.copy(steps=listOf(step.copy(on=false)),spellId="nox").valid())
        assertFalse(scene.copy(base = "http://matter.lan").valid())
        assertFalse(scene.copy(base = "https://matter.lan/api").valid())
        assertFalse(scene.copy(steps = listOf(step.copy(resource = "light.invalid"))).valid())
    }
}

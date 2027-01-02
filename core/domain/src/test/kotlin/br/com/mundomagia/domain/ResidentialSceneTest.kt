package br.com.mundomagia.domain
import org.junit.Test
import kotlin.test.*
import java.time.Instant
class ResidentialSceneTest {
    @Test fun identifiedDefinitionsBindRevisionAndIsolateOwners(){
        val owner=java.util.UUID.randomUUID().toString()
        val other=java.util.UUID.randomUUID().toString()
        val one=ResidentialScene("Luz A",SceneProvider.HA,"https://192.168.1.2",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"UTC"),
            definitionId=java.util.UUID.randomUUID().toString(),revision=1,ownerProfileId=owner)
        val two=one.copy(name="Luz B",definitionId=java.util.UUID.randomUUID().toString(),ownerProfileId=other)
        val changed=one.copy(name="Luz A revisada",revision=2)
        assertTrue(ResidentialDefinitions.permitsEdit(listOf(one,two),listOf(changed,two),owner))
        assertFalse(ResidentialDefinitions.permitsEdit(listOf(one,two),listOf(changed),owner))
        assertFalse(ResidentialDefinitions.permitsEdit(listOf(one,two),listOf(changed,two),other))
        assertFalse(ResidentialDefinitions.permitsEdit(listOf(one),listOf(changed.copy(revision=1)),owner))
        assertFalse(ResidentialDefinitions.permitsEdit(listOf(one),listOf(changed.copy(ownerProfileId=other)),owner))
        assertFalse(ResidentialDefinitions.permitsEdit(emptyList(),listOf(changed),owner))
        assertFalse(ResidentialDefinitions.valid(listOf(one,changed)))
        assertNotEquals(residentialExecutionTarget(one,false,""),residentialExecutionTarget(changed,false,""))
        assertNotEquals(residentialExecutionTarget(one,false,""),residentialExecutionTarget(one.copy(revision=2),false,""))
    }

    @Test fun deliveredAdapterCannotSubstituteRouteOrRetryUncertainWrite(){
        val a=ProtectedSessionAuthority{100L}
        val s=ResidentialScene("Luz",SceneProvider.HA,"https://192.168.1.8",listOf(ResidentialStep("light.a",true)),SceneWindow(0,1439,"UTC"))
        val b=residentialExecutionTarget(s,false,"")
        val g=assertNotNull(a.issue(a.generation(),ProtectedScope.RESIDENTIAL_SCENE,b,true,true))
        val context=a.securityContext()
        var reads=0;var writes=0
        val port=object:ResidentialPort{
            override fun read(step:ResidentialStep):Boolean?{reads++;return false}
            override fun write(step:ResidentialStep):Boolean{writes++;return false}
        }
        val valid=ResidentialAdapterDelivery.forScene(s,port)
        val runner=ResidentialGrant(s,100)
        fun execute(delivery:ResidentialAdapterDelivery?)=runner.executeDelivered(delivery,true,{101},{0},a,g,false,"",context){true}
        for(bad in listOf(null,valid.copy(schemaVersion=0),valid.copy(schemaVersion=2),valid.copy(port=null),valid.copy(base="https://192.168.1.9"),
            valid.copy(provider=SceneProvider.HUE),valid.copy(steps=listOf(ResidentialStep("light.a",false))))){
            assertEquals(1,execute(bad).remaining)
        }
        assertEquals(0,reads);assertEquals(0,writes)
        assertEquals(HomeResult.REQUESTED_UNCONFIRMED,execute(valid).steps.single().result.result)
        assertEquals(1,writes)
        assertEquals(1,execute(valid).remaining)
        assertEquals(1,writes)
    }
    private val scene=ResidentialScene("Luzes",SceneProvider.HA,"https://192.168.1.8",listOf(ResidentialStep("light.a",true),ResidentialStep("light.b",true)),SceneWindow(480,1320,"America/Bahia"))
    private val wall=Instant.parse("2026-11-30T15:00:00Z").toEpochMilli()
    private class Port:ResidentialPort{
        var writes=0;var fail=false;var active=true;var state=mutableMapOf("light.a" to false,"light.b" to false)
        override fun read(step:ResidentialStep)=state[step.resource]
        override fun write(step:ResidentialStep):Boolean{writes++;if(fail)return false;state[step.resource]=step.on;return true}
    }
    @Test fun centralSceneGrantCannotBeReusedByOtherSceneOrNewExecutor(){
        val a=ProtectedSessionAuthority{100L}
        val target=residentialExecutionTarget(scene,false,"")
        val grant=assertNotNull(a.issue(a.generation(),ProtectedScope.RESIDENTIAL_SCENE,target,true,true))
        val live=a.securityContext()
        val p=Port()
        fun run(s:ResidentialScene,voice:Boolean=false,cert:String="",context:SecurityContext?=live)=
            ResidentialGrant(s,100).executeAuthorized(true,p,{101},{wall},a,grant,voice,cert,context){true}
        assertEquals(2,run(scene.copy(steps=scene.steps.reversed())).remaining)
        assertEquals(2,run(scene.copy(base="https://192.168.1.9")).remaining)
        assertEquals(2,run(scene.copy(steps=scene.steps.map{it.copy(on=false)})).remaining)
        assertEquals(2,run(scene,true).remaining)
        assertEquals(2,run(scene,cert="other").remaining)
        assertEquals(2,run(scene,context=live.copy(schemaVersion=0)).remaining)
        assertEquals(0,p.writes)
        assertEquals(0,run(scene).remaining)
        assertEquals(2,p.writes)
        p.state.keys.toList().forEach{p.state[it]=false}
        assertEquals(2,run(scene).remaining)
        assertEquals(2,p.writes)
    }
    @Test fun oneShotAndReadback(){
        val p=Port();val g=ResidentialGrant(scene,100)
        assertTrue(scene.valid());assertEquals(0,g.execute(true,p,{101},{wall},{true}).remaining)
        assertEquals(2,p.writes);assertEquals(2,g.execute(true,p,{102},{wall},{true}).remaining);assertEquals(2,p.writes)
    }
    @Test fun aSlowLampDoesNotStopTheSceneAndNoOrderIsRepeated(){
        val p=Port();var late=0;var waits=0
        val slow=object:ResidentialPort{
            override fun read(step:ResidentialStep)=if(step.resource=="light.a"&&p.writes>0&&late<3){late++;false} else p.read(step)
            override fun write(step:ResidentialStep)=p.write(step)
        }
        val done=ResidentialGrant(scene,100){waits++}.execute(true,slow,{101},{wall},{true})
        assertEquals(listOf(HomeResult.CONFIRMED,HomeResult.CONFIRMED),done.steps.map{it.result.result})
        assertEquals(2,p.writes);assertEquals(3,waits)
        // A lamp that never changes still ends the scene, after a counted number of looks.
        var reads=0;var writes=0;waits=0
        val stuck=object:ResidentialPort{
            override fun read(step:ResidentialStep):Boolean{reads++;return false}
            override fun write(step:ResidentialStep):Boolean{writes++;return true}
        }
        val ended=ResidentialGrant(scene,100){waits++}.execute(true,stuck,{101},{wall},{true})
        assertEquals(HomeResult.REQUESTED_UNCONFIRMED,ended.steps.single().result.result);assertEquals(1,ended.remaining)
        assertEquals(1,writes);assertEquals(1+LateReport.LOOKS,reads);assertEquals(LateReport.LOOKS-1,waits)
    }
    @Test fun theHoursOfASceneAreTheSameForTheClockAndForTheSchedule(){
        assertTrue(scene.window.covers(480));assertFalse(scene.window.covers(1320));assertEquals("das 08:00 às 22:00",HomeSentences.hours(scene.window))
        val night=SceneWindow(1320,360,"UTC")
        assertTrue(night.covers(0));assertTrue(night.covers(1439));assertFalse(night.covers(360));assertFalse(SceneWindow(5,5,"UTC").covers(5))
    }
    @Test fun denialExpiryAndUncertainStop(){
        val p=Port()
        for(g in listOf(ResidentialGrant(scene,0),ResidentialGrant(scene,100))){
            val res=g.execute(false,p,{101},{wall},{true});assertEquals(2,res.remaining)
        }
        assertEquals(2,ResidentialGrant(scene,0).execute(true,p,{60000},{wall},{true}).remaining)
        assertEquals(2,ResidentialGrant(scene,0).execute(true,p,{1},{wall-12*3600000},{true}).remaining)
        assertEquals(0,p.writes)
        p.fail=true;val res=ResidentialGrant(scene,0).execute(true,p,{1},{wall},{true})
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
        val res=ResidentialGrant(scene,0).execute(true,p,{1},{wall},{++checks<3})
        assertEquals(1,p.writes);assertEquals(1,res.remaining);assertEquals(HomeResult.REQUESTED_UNCONFIRMED,res.steps.single().result.result)
    }
    @Test fun nativeMatterSceneBindsFabricNodeEndpointAndOneShotVoice(){
        val base=NativeMatterSceneTarget.fabricReference(-1L)
        val step=ResidentialStep("123/1",true)
        val native=scene.copy(provider=SceneProvider.NATIVE_MATTER,base=base,steps=listOf(step),spellId="lumos")
        assertTrue(native.valid())
        assertFalse(native.copy(base="https://matter.lan").valid())
        assertFalse(native.copy(steps=listOf(step.copy(resource="0123/1"))).valid())
        assertFalse(native.copy(steps=listOf(step.copy(resource="123/65535"))).valid())
        assertFalse(native.copy(spellId="accio").valid())
        assertFalse(native.copy(spellId="nox").valid())
        assertTrue(native.copy(steps=listOf(step.copy(on=false)),spellId="nox").valid())
        val armed=ArmedSceneSpell(native,1000)
        val event=VoiceLightEvent("fixture","lumos",.98,Source.REAL,1100)
        assertFalse(armed.accept(event.copy(source=Source.SIMULATED),1200,wall,true,true))
        assertFalse(armed.accept(event,1200,wall,true,false))
        assertTrue(armed.accept(event,1200,wall,true,true))
        assertFalse(armed.accept(event,1200,wall,true,true))
        val port=object:ResidentialPort{
            var on=false
            var writes=0
            override fun read(step:ResidentialStep):Boolean?=on
            override fun write(step:ResidentialStep):Boolean{writes++;on=step.on;return true}
        }
        val grant=ResidentialGrant(native,1000)
        assertEquals(0,grant.execute(true,port,{1200},{wall},{true}).remaining)
        assertEquals(1,port.writes)
        assertEquals(1,grant.execute(true,port,{1201},{wall},{true}).remaining)
        assertEquals(1,port.writes)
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

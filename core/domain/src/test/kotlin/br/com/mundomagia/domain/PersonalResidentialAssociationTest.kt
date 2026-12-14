package br.com.mundomagia.domain
import kotlin.test.*
import org.junit.Test
import java.time.Instant

class PersonalResidentialAssociationTest {
    private val profile="11111111-1111-4111-8111-111111111111"
    private val spell=PersonalSpell("22222222-2222-4222-8222-222222222222",profile,"Estrela Serena",LabGesture.UP,LabGesture.DOWN,PersonalEffect.STAR)
    private val scene=ResidentialScene("Sala",SceneProvider.HA,"https://192.168.1.5",listOf(ResidentialStep("light.sala",true)),
        SceneWindow(0,1439,"UTC"),PersonalResidentialAssociation.reference(spell),"33333333-3333-4333-8333-333333333333",1,profile)
    private val wall=Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
    @Test fun explicitOptInAndUnavailableProviderNeverResolveAssociation(){
        assertNotNull(PersonalResidentialAssociation.reference(spell))
        assertTrue(scene.valid())
        assertTrue(PersonalResidentialAssociation.matches(scene,spell,true,listOf(spell)))
        assertFalse(PersonalResidentialAssociation.matches(scene,spell,false,listOf(spell)))
        assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,null))
        assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,emptyList()))
        assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,listOf(spell.copy(name="Brilho Sereno"))))
        assertFalse(PersonalResidentialAssociation.matches(scene,spell,true,listOf(spell,spell)))
        assertFalse(PersonalResidentialAssociation.matches(scene.copy(spellId=null),spell,true,listOf(spell)))
        assertFalse(PersonalResidentialAssociation.matches(scene.copy(ownerProfileId="44444444-4444-4444-8444-444444444444"),spell,true,listOf(spell)))
        assertFalse(scene.copy(steps=listOf(ResidentialStep("media_player.tv",false))).valid())
        assertFalse(ResidentialDefinitions.valid(listOf(scene,scene.copy(name="Outra",definitionId="55555555-5555-4555-8555-555555555555"))))
        assertFalse(LightingSchedule(scene,900,setOf(1),wall,100,1).valid())
    }
    private class Fixture(val spell:PersonalSpell){
        var now=10000L
        val authority=ProtectedSessionAuthority{now}.apply{bindProfile(spell.profileId)}
        val context=authority.securityContext()
        val grant=assertNotNull(authority.issue(context.generation,ProtectedScope.CASTER_LAB,"caster",true,true))
        val fence=PhysicalLinkFence(authority).also{assertTrue(it.bind(grant))}
        val watcher=assertNotNull(authority.watchForContext(grant,ProtectedScope.CASTER_LAB,"caster",context){})
        val calibration=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)
        val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{g->ImuFeature(List(96){if(it%6==g.ordinal).8 else 0.0})},calibration)
        fun recognize():PhysicalGestureIntent{
            val attempt=assertNotNull(GestureSpellSession.physicalPersonal(authority,context,now,.85,grant,"caster",17,"model",1,model,listOf(spell)))
            for(g in listOf(spell.first,spell.second)){
                val start=now
                now+=500
                assertEquals(g,attempt.imu(TimedImuFeature(model.templates.getValue(g),start+50,start+400,calibration),model,now))
            }
            val intent=assertNotNull(attempt.finishPhysical(now))
            assertEquals(spell,intent.personalSpell)
            assertNull(attempt.finishPhysical(now))
            return intent
        }
    }
    @Test fun personalIntentRequiresLiveProviderAndPinAndIsConsumedOnDenial(){
        for(kind in 0..7){
            val f=Fixture(spell);val i=f.recognize()
            val target=if(kind==5)scene.copy(spellId=null)else scene
            val current=when(kind){1->null;2->listOf(spell.copy(name="Brilho Sereno"));else->listOf(spell)}
            if(kind==4)f.fence.lose()
            if(kind==6)f.now+=PhysicalGestureIntent.CONFIRM_MS
            if(kind==7)f.authority.bindProfile("other")
            assertNull(f.authority.handoffPhysicalScene(i,target,"",17,"model",1,kind!=3,true,wall,kind!=0,current))
            assertNull(f.authority.handoffPhysicalScene(i,scene,"",17,"model",1,true,true,wall,true,listOf(spell)))
        }
    }
    @Test fun exactPhysicalHandoffUsesOneProtectedSceneAndNeverReplays(){
        val f=Fixture(spell);val i=f.recognize()
        val next=assertNotNull(f.authority.handoffPhysicalScene(i,scene,"",17,"model",1,true,true,wall,true,listOf(spell)))
        val target=residentialExecutionTarget(scene,false,"")
        assertEquals(PolicyDecision.ALLOW,f.authority.decisionForContext(next,ProtectedScope.RESIDENTIAL_SCENE,target,f.context))
        var state=false;var writes=0
        val port=object:ResidentialPort{
            override fun read(step:ResidentialStep)=state
            override fun write(step:ResidentialStep):Boolean{writes++;state=step.on;return true}
        }
        assertEquals(0,ResidentialGrant(scene,f.now).executeAuthorized(true,true,port,{f.now},{wall},f.authority,next,false,"",f.context){true}.remaining)
        assertEquals(1,writes)
        assertEquals(1,ResidentialGrant(scene,f.now).executeAuthorized(true,true,port,{f.now},{wall},f.authority,next,false,"",f.context){true}.remaining)
        assertNull(f.authority.handoffPhysicalScene(i,scene,"",17,"model",1,true,true,wall,true,listOf(spell)))
        f.fence.lose()
        assertFalse(f.authority.allows(next,ProtectedScope.RESIDENTIAL_SCENE,target))
    }
    @Test fun legacyVoiceAndManualNativeAdmissionCannotUsePersonalReference(){
        val event=VoiceLightEvent("personal-voice",checkNotNull(scene.spellId),.99,Source.REAL,10100)
        assertFalse(ArmedSceneSpell(scene,10000).accept(event,10200,wall,true,true))
        val native=scene.copy(provider=SceneProvider.NATIVE_MATTER,base="matter-fabric:a",steps=listOf(ResidentialStep("42/1",true)))
        assertTrue(native.valid())
        val a=ProtectedSessionAuthority{10000L}.apply{bindProfile(profile)}
        val context=a.securityContext()
        val bound=residentialExecutionTarget(native,false,"")
        val manual=assertNotNull(a.issue(context.generation,ProtectedScope.RESIDENTIAL_SCENE,bound,true,true))
        assertTrue(a.beginOnceForContext(manual,ProtectedScope.RESIDENTIAL_SCENE,bound,context))
        val gate=NativeMatterSceneAdmission(a,manual,context,native){wall}
        val target=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/1"))
        assertFalse(gate.allowed(target))
        synchronized(gate.monitor){assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.ON))}
    }
    @Test fun catalogueChangeRevokesExactActiveGrantAndCannotReviveIt(){
        for(kind in 0..4){
            val f=Fixture(spell)
            val grant=assertNotNull(f.authority.handoffPhysicalScene(f.recognize(),scene,"",17,"model",1,true,true,wall,true,listOf(spell)))
            val target=residentialExecutionTarget(scene,false,"")
            var cancellations=0
            val watch=assertNotNull(f.authority.watchForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,f.context){cancellations++})
            assertTrue(f.authority.revalidatePersonalScene(grant,true,listOf(spell)))
            val changed=when(kind){1->null;2->emptyList();3->listOf(spell.copy(name="Brilho Sereno"));4->listOf(spell,spell);else->listOf(spell)}
            assertFalse(f.authority.revalidatePersonalScene(grant,kind!=0,changed))
            assertEquals(1,cancellations)
            assertFalse(f.authority.dispatchForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,target,f.context){fail("revoked write")})
            assertFalse(f.authority.revalidatePersonalScene(grant,true,listOf(spell)))
            val newer=assertNotNull(f.authority.issue(f.authority.generation(),ProtectedScope.RESIDENTIAL_SCENE,"new",true,true))
            assertFalse(f.authority.revalidatePersonalScene(grant,false,null))
            assertTrue(f.authority.allows(newer,ProtectedScope.RESIDENTIAL_SCENE,"new"))
            watch.close()
        }
    }
    @Test fun genuinePersonalNativeGrantBindsExactTargetAndStopsAfterCatalogueRevocation(){
        val f=Fixture(spell)
        val native=scene.copy(provider=SceneProvider.NATIVE_MATTER,base="matter-fabric:a",steps=listOf(ResidentialStep("42/1",true)))
        val grant=assertNotNull(f.authority.handoffPhysicalScene(f.recognize(),native,"",17,"model",1,true,true,wall,true,listOf(spell)))
        val bound=residentialExecutionTarget(native,false,"")
        assertTrue(f.authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,bound,f.context))
        val gate=NativeMatterSceneAdmission(f.authority,grant,f.context,native){wall}
        val target=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/1"))
        val other=assertNotNull(NativeMatterSceneTarget.parse(native.base,"43/1"))
        assertTrue(gate.allowed(target));assertFalse(gate.allowed(other))
        synchronized(gate.monitor){
            assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.OFF))
            assertTrue(gate.admit(target,NativeMatterSceneAdmission.Operation.ON))
            assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.ON))
        }
        assertFalse(f.authority.revalidatePersonalScene(grant,true,emptyList()))
        assertFalse(gate.allowed(target))
        synchronized(gate.monitor){assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.STATE))}
    }
    @Test fun directManualAndSimulatedPathsCannotUsePersonalAssociation(){
        val f=Fixture(spell)
        val session=assertNotNull(GestureSpellSession.personal(f.authority,f.context,Source.SIMULATED,f.now,.85,listOf(spell)))
        assertNull(session.finishPhysical(f.now))
        f.authority.revokeAll()
        val g=assertNotNull(f.authority.issue(f.authority.generation(),ProtectedScope.RESIDENTIAL_SCENE,residentialExecutionTarget(scene,false,""),true,true))
        val port=object:ResidentialPort{override fun read(step:ResidentialStep):Boolean?=fail("unauthorized read");override fun write(step:ResidentialStep):Boolean=fail("unauthorized write")}
        assertEquals(1,ResidentialGrant(scene,f.now).executeAuthorized(true,true,port,{f.now},{wall},f.authority,g,false,"",f.authority.securityContext()){true}.remaining)
        assertEquals(1,ResidentialGrant(scene,f.now).execute(true,true,port,{f.now},{wall}){true}.remaining)
    }
}

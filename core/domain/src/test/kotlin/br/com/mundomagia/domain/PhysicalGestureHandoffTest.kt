package br.com.mundomagia.domain

import org.junit.Test
import kotlin.test.*
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Synthetic IMU features prove the JVM protocol, not a calibrated physical wand. */
class PhysicalGestureHandoffTest {
    private class Fixture {
        var now=10_000L
        val wall=Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
        val authority=ProtectedSessionAuthority{now}.apply{bindProfile("profile-a")}
        val context=authority.securityContext()
        val target="caster-fixture"
        val connection=17L
        val binding="binding-a"
        val version=1
        val caster=assertNotNull(authority.issue(context.generation,ProtectedScope.CASTER_LAB,target,true,true))
        val fence=PhysicalLinkFence(authority).also{assertTrue(it.bind(caster))}
        var oldCancelled=0
        val watcher=assertNotNull(authority.watchForContext(caster,ProtectedScope.CASTER_LAB,target,context){oldCancelled++})
        val model=PhysicalTemplateModel(version,LabGesture.entries.associateWith{label->
            ImuFeature(List(96){if(it%6==label.ordinal).8 else 0.0})
        })
        val scene=ResidentialScene("Sala",SceneProvider.HA,"https://192.168.1.5",
            listOf(ResidentialStep("light.sala",true)),SceneWindow(0,1439,"UTC"),"lumos")
        fun open()=assertNotNull(GestureSpellSession.physicalOfficial(authority,context,now,.85,caster,target,connection,binding,version))
        fun recognize():PhysicalGestureIntent{
            val start=now
            val session=open()
            now=start+500
            assertEquals(LabGesture.UP,session.imu(TimedImuFeature(model.templates.getValue(LabGesture.UP),start+50,start+400),model,now))
            return assertNotNull(session.finishPhysical(now)).also{assertEquals("lumos",it.spellId);assertNull(session.finishPhysical(now))}
        }
        fun handoff(intent:PhysicalGestureIntent,scene:ResidentialScene=this.scene,connection:Long=this.connection,
            binding:String=this.binding,version:Int=this.version,pin:Boolean=true,confirmed:Boolean=true,wall:Long=this.wall)=
            authority.handoffPhysicalScene(intent,scene,"",connection,binding,version,pin,confirmed,wall)
    }

    @Test fun boundImuSessionRejectsWrongCalibrationAndSameVersionSubstitution(){
        val reference=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)
        val other=reference.copy(gravity=listOf(1000.0,0.0,0.0))
        fun capture(start:Long,cal:PhysicalImuCalibration):TimedImuFeature{
            val raw=List(36){i->ImuSample((i-4).coerceAtLeast(0)*100,0,0,
                cal.gravity[0].toInt(),cal.gravity[1].toInt(),cal.gravity[2].toInt())}
            val input=IndexedImuCapture()
            raw.chunked(12).forEachIndexed{i,packet->input.append(CasterReport.Imu(i*12,packet),true,start+50+i*120L)}
            return assertNotNull(input.finishTimed(cal))
        }
        val first=capture(10_000L,reference)
        val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{g->
            if(g==LabGesture.UP)first.feature else ImuFeature(List(96){-.9})
        },reference)
        fun open(f:Fixture)=assertNotNull(GestureSpellSession.physicalOfficial(f.authority,f.context,f.now,.85,
            f.caster,f.target,f.connection,f.binding,1,model))
        for(kind in 0..3){
            val f=Fixture()
            val attempt=open(f)
            val good=capture(f.now,reference)
            val wrong=when(kind){
                0->capture(f.now,other)
                1->TimedImuFeature(good.feature,good.firstPacketAt,good.lastPacketAt)
                else->good
            }
            val supplied=when(kind){
                2->model.copy(version=2)
                3->model.copy(templates=model.templates+(LabGesture.DOWN to ImuFeature(List(96){-.8})))
                else->model
            }
            f.now+=500
            assertNull(attempt.imu(wrong,supplied,f.now))
            assertNull(attempt.finishPhysical(f.now))
        }
        val f=Fixture()
        val attempt=open(f)
        val good=capture(f.now,reference)
        f.now+=500
        assertEquals(LabGesture.UP,attempt.imu(good,model,f.now))
        assertEquals("lumos",assertNotNull(attempt.finishPhysical(f.now)).spellId)
        assertNull(attempt.finishPhysical(f.now))
    }

    @Test fun oneGrantTransferBindsExactSceneAndTransportWatcher(){
        val f=Fixture()
        val intent=f.recognize()
        val next=assertNotNull(f.handoff(intent))
        val target=residentialExecutionTarget(f.scene,false,"")
        val scope=ProtectedScope.RESIDENTIAL_SCENE
        assertEquals(f.context,f.authority.securityContext())
        assertEquals(PolicyDecision.STALE_CONTEXT,f.authority.decisionForContext(f.caster,ProtectedScope.CASTER_LAB,f.target,f.context))
        assertEquals(0,f.oldCancelled)
        f.watcher.close()
        assertNull(f.authority.issue(f.context.generation,ProtectedScope.CASTER_LAB,f.target,true,true))
        assertFalse(f.authority.dispatchForContext(next,scope,residentialExecutionTarget(f.scene.copy(steps=listOf(ResidentialStep("light.other",true))),false,""),f.context){fail("Wrong target")})
        assertNull(f.handoff(intent))
        var cancelled=0
        val watch=assertNotNull(f.authority.watchForContext(next,scope,target,f.context){cancelled++})
        assertTrue(f.authority.beginOnceForContext(next,scope,target,f.context))
        assertFalse(f.authority.beginOnceForContext(next,scope,target,f.context))
        assertTrue(f.authority.dispatchForContext(next,scope,target,f.context){true})
        f.fence.lose()
        f.fence.lose()
        assertEquals(1,cancelled)
        assertFalse(f.authority.dispatchForContext(next,scope,target,f.context){fail("Disconnected dispatch")})
        watch.close()
    }

    @Test fun failedConfirmationConsumesIntentAndNeverReusesIt(){
        for(attempt in listOf<(Fixture,PhysicalGestureIntent)->ProtectedSessionAuthority.Grant?>(
            {f,i->f.handoff(i,pin=false)},
            {f,i->f.handoff(i,confirmed=false)},
            {f,i->f.handoff(i,connection=f.connection+1)},
            {f,i->f.handoff(i,binding="other")},
            {f,i->f.handoff(i,version=2)},
            {f,i->f.handoff(i,scene=f.scene.copy(spellId="nox"))},
            {f,i->f.handoff(i,scene=f.scene.copy(window=SceneWindow(0,60,"UTC")))},
        )){
            val f=Fixture();val intent=f.recognize()
            assertNull(attempt(f,intent))
            assertNull(f.handoff(intent))
            assertTrue(f.authority.allows(f.caster,ProtectedScope.CASTER_LAB,f.target))
        }
    }

    @Test fun expirationProfileRevocationAndDiscardCannotBeRebound(){
        for(invalidate in listOf<(Fixture,PhysicalGestureIntent)->Unit>(
            {f,i->f.now=i.issuedAt+PhysicalGestureIntent.CONFIRM_MS},
            {f,_->f.authority.bindProfile("profile-b")},
            {f,_->f.authority.revokeAll()},
            {f,i->f.authority.discardPhysicalGesture(i)},
            {f,_->f.fence.lose()},
            {f,_->f.open()},
        )){
            val f=Fixture();val intent=f.recognize()
            invalidate(f,intent)
            assertNull(f.handoff(intent))
        }
    }

    @Test fun touchAndUnboundDiagnosticCannotMintPhysicalIntent(){
        val f=Fixture()
        val start=f.now
        val touch=assertNotNull(GestureSpellSession.official(f.authority,f.context,Source.SIMULATED,start,.85))
        f.now=start+800
        assertTrue(touch.trace(TrajectoryRecognizer.fixture(LabGesture.UP,"profile-a",f.now),f.now))
        assertNull(touch.finishPhysical(f.now))
        val diagnostic=assertNotNull(GestureSpellSession.official(f.authority,f.context,Source.REAL,f.now,.85,modelVersion=1))
        val t=f.now;f.now+=500
        assertEquals(LabGesture.UP,diagnostic.imu(TimedImuFeature(f.model.templates.getValue(LabGesture.UP),t+50,t+400),f.model,f.now))
        assertNull(diagnostic.finishPhysical(f.now))
        val old=f.open()
        f.open()
        val oldTime=f.now;f.now+=500
        assertNull(old.imu(TimedImuFeature(f.model.templates.getValue(LabGesture.UP),oldTime+50,oldTime+400),f.model,f.now))
        assertNull(old.finishPhysical(f.now))
    }

    @Test fun lossBeforeFenceBindingCannotInstallLateAuthorization(){
        val a=ProtectedSessionAuthority{100L}
        a.bindProfile("profile-a")
        val fence=PhysicalLinkFence(a)
        fence.lose()
        val grant=assertNotNull(a.issue(a.generation(),ProtectedScope.CASTER_LAB,"caster",true,true))
        assertFalse(fence.bind(grant))
        assertFalse(a.allows(grant,ProtectedScope.CASTER_LAB,"caster"))
        assertFalse(fence.live())
    }

    @Test fun lossConcurrentWithHandoffNeverLeavesAUsableSceneGrant(){
        val f=Fixture();val intent=f.recognize()
        val go=CountDownLatch(1)
        val pool=Executors.newFixedThreadPool(2)
        try{
            val transfer=pool.submit<ProtectedSessionAuthority.Grant?>{go.await();f.handoff(intent)}
            val loss=pool.submit<Unit>{go.await();f.fence.lose()}
            go.countDown()
            val grant=transfer.get(5,TimeUnit.SECONDS)
            loss.get(5,TimeUnit.SECONDS)
            assertFalse(f.authority.allows(grant,ProtectedScope.RESIDENTIAL_SCENE,residentialExecutionTarget(f.scene,false,"")))
            assertFalse(f.authority.allows(f.caster,ProtectedScope.CASTER_LAB,f.target))
        }finally{go.countDown();pool.shutdownNow()}
    }

    @Test fun delayedLossOfOldConnectionDoesNotRevokeNewGrant(){
        val f=Fixture();val intent=f.recognize();val g=assertNotNull(f.handoff(intent))
        f.authority.revoke(g)
        val newer=assertNotNull(f.authority.issue(f.authority.generation(),ProtectedScope.CASTER_LAB,"new",true,true))
        val newFence=PhysicalLinkFence(f.authority)
        assertTrue(newFence.bind(newer))
        f.fence.lose()
        assertTrue(f.authority.allows(newer,ProtectedScope.CASTER_LAB,"new"))
    }

    @Test fun nativeHandoffAdmitsOnlyStartedExactFabricDirectionOnce(){
        val f=Fixture()
        val native=f.scene.copy(provider=SceneProvider.NATIVE_MATTER,base="matter-fabric:a",steps=listOf(ResidentialStep("42/1",true)))
        val grant=assertNotNull(f.handoff(f.recognize(),scene=native))
        val target=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/1"))
        val otherNode=assertNotNull(NativeMatterSceneTarget.parse(native.base,"43/1"))
        val otherEndpoint=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/2"))
        val otherFabric=assertNotNull(NativeMatterSceneTarget.parse("matter-fabric:b","42/1"))
        val gate=NativeMatterSceneAdmission(f.authority,grant,f.context,native){f.wall}
        val op=NativeMatterSceneAdmission.Operation.ON
        assertFalse(gate.allowed(target))
        assertTrue(f.authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,residentialExecutionTarget(native,false,""),f.context))
        assertTrue(gate.allowed(target))
        assertFalse(gate.admit(target,op))
        synchronized(gate.monitor){
            for(wrong in listOf(otherNode,otherEndpoint,otherFabric))assertFalse(gate.admit(wrong,op))
            assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.OFF))
            assertTrue(gate.admit(target,NativeMatterSceneAdmission.Operation.CONNECT))
            assertTrue(gate.admit(target,NativeMatterSceneAdmission.Operation.DESCRIPTOR))
            assertTrue(gate.admit(target,NativeMatterSceneAdmission.Operation.STATE))
            assertTrue(gate.admit(target,op))
            assertFalse(gate.admit(target,op))
            assertFalse(NativeMatterSceneAdmission(f.authority,grant,f.context,native){f.wall}.admit(target,op))
            assertFalse(NativeMatterSceneAdmission(f.authority,grant,f.context,native.copy(name="Outra")){f.wall}.admit(target,op))
            assertFalse(NativeMatterSceneAdmission(f.authority,grant,f.context.copy(schemaVersion=2),native){f.wall}.admit(target,NativeMatterSceneAdmission.Operation.STATE))
        }
        f.fence.lose()
        synchronized(gate.monitor){assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.STATE))}
    }

    @Test fun nativeFinalAdmissionRechecksAfterPreflightAndOrdersLoss(){
        val f=Fixture()
        val native=f.scene.copy(provider=SceneProvider.NATIVE_MATTER,base="matter-fabric:a",steps=listOf(ResidentialStep("42/1",true)))
        val grant=assertNotNull(f.handoff(f.recognize(),scene=native))
        val target=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/1"))
        assertTrue(f.authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,residentialExecutionTarget(native,false,""),f.context))
        val gate=NativeMatterSceneAdmission(f.authority,grant,f.context,native){f.wall}
        val preflight=CountDownLatch(1);val continueSend=CountDownLatch(1)
        val pool=Executors.newSingleThreadExecutor()
        try{
            val attempt=pool.submit<Boolean>{
                check(gate.allowed(target));preflight.countDown();continueSend.await()
                synchronized(gate.monitor){gate.admit(target,NativeMatterSceneAdmission.Operation.ON)}
            }
            assertTrue(preflight.await(5,TimeUnit.SECONDS))
            f.fence.lose();continueSend.countDown()
            assertFalse(attempt.get(5,TimeUnit.SECONDS))
        }finally{continueSend.countDown();pool.shutdownNow()}
    }

    @Test fun nativeAdmissionAndLinkLossShareTheAuthorityMonitor(){
        val f=Fixture()
        val native=f.scene.copy(provider=SceneProvider.NATIVE_MATTER,base="matter-fabric:a",steps=listOf(ResidentialStep("42/1",true)))
        val grant=assertNotNull(f.handoff(f.recognize(),scene=native))
        val target=assertNotNull(NativeMatterSceneTarget.parse(native.base,"42/1"))
        assertTrue(f.authority.beginOnceForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,residentialExecutionTarget(native,false,""),f.context))
        val gate=NativeMatterSceneAdmission(f.authority,grant,f.context,native){f.wall}
        val entered=CountDownLatch(1);val releaseSend=CountDownLatch(1);val lossStarted=CountDownLatch(1)
        val pool=Executors.newFixedThreadPool(2)
        try{
            val submission=pool.submit<Boolean>{
                synchronized(gate.monitor){
                    val admitted=gate.admit(target,NativeMatterSceneAdmission.Operation.ON)
                    entered.countDown();releaseSend.await()
                    admitted&&f.fence.live()
                }
            }
            assertTrue(entered.await(5,TimeUnit.SECONDS))
            val loss=pool.submit<Unit>{lossStarted.countDown();f.fence.lose()}
            assertTrue(lossStarted.await(5,TimeUnit.SECONDS))
            releaseSend.countDown()
            assertTrue(submission.get(5,TimeUnit.SECONDS))
            loss.get(5,TimeUnit.SECONDS)
            synchronized(gate.monitor){assertFalse(gate.admit(target,NativeMatterSceneAdmission.Operation.STATE))}
        }finally{releaseSend.countDown();pool.shutdownNow()}
    }
}

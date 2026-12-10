package br.com.mundomagia.app

import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.os.Handler
import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import br.com.mundomagia.domain.*
import chip.devicecontroller.GetConnectedDeviceCallbackJni.GetConnectedDeviceCallback
import chip.devicecontroller.InvokeCallback
import chip.devicecontroller.model.InvokeElement
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import chip.devicecontroller.AttestationTrustStoreDelegate
import chip.devicecontroller.ChipDeviceController
import chip.devicecontroller.CommissionParameters
import chip.devicecontroller.ControllerParams
import chip.devicecontroller.DeviceAttestationDelegate
import chip.devicecontroller.ICDDeviceInfo
import chip.devicecontroller.UnpairDeviceCallback
import chip.platform.AndroidBleManager
import chip.platform.AndroidChipPlatform
import chip.platform.AndroidNfcCommissioningManager
import chip.platform.ChipMdnsCallbackImpl
import chip.platform.DiagnosticDataProviderImpl
import chip.platform.NsdManagerServiceBrowser
import chip.platform.ServiceResolver
import chip.platform.ChipMdnsCallback
import chip.platform.PreferencesConfigurationManager
import java.util.UUID
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Test-only interop, included only with the explicit Gradle fixture property.
 * A real native software light must be running on the isolated emulator host.
 * No production trust injection and no bypass of native attestation.
 */
@RunWith(AndroidJUnit4::class)
class NativeMatterVirtualInteropTest {
    private data class Attested(val pointer:Long,val dac:ByteArray,val pai:ByteArray)
    /** Emulator NAT cannot reliably carry multicast between guest and host.
     * Resolve only the exact fixture operational instance to the emulator host.
     * Native PASE/CASE, attestation, clusters and remote RemoveFabric remain real.
     * This is not a test of production mDNS or Bluetooth radio discovery.
     */
    private class LabResolver:ServiceResolver{
        val instance=AtomicReference<String?>(null)
        override fun resolve(name:String,type:String,callbackHandle:Long,contextHandle:Long,callback:ChipMdnsCallback){
            // Native lookup registration finishes after resolve() returns. A
            // callback posted immediately can run first on the main looper.
            // The host fixture's asynchronous reply must not race that registration.
            Handler(Looper.getMainLooper()).postDelayed({
                val expected=instance.get()
                val match=expected!=null&&name.equals(expected,ignoreCase=true)&&type.trimEnd('.')=="_matter._tcp"
                android.util.Log.i("MMBR_MATTER_LAB","operational_resolve name_match=${expected!=null&&name.equals(expected,ignoreCase=true)} type_match=${type.trimEnd('.')=="_matter._tcp"} match=$match")
                callback.handleServiceResolve(name,type,if(match)"mmb-fixture.local" else null,
                    if(match)"10.0.2.2" else null,if(match)5540 else 0,if(match)emptyMap() else null,callbackHandle,contextHandle)
            },100L)
        }
        override fun publish(name:String,host:String,type:String,port:Int,keys:Array<String>,values:Array<ByteArray>,subtypes:Array<String>){}
        override fun removeServices(){}
    }
    @Test fun commissionReadControlAndRemoveActualSoftwareLight(){
        val inst=InstrumentationRegistry.getInstrumentation()
        require(InstrumentationRegistry.getArguments().getString("mmbVirtualHost")=="10.0.2.2")
        require(Build.HARDWARE in setOf("ranchu","goldfish"))
        val context=inst.targetContext.applicationContext
        require(BuildConfig.MATTER_VIRTUAL_LAB&&context.packageName=="br.com.mundomagia.app.matterlab")
        fun fixture(name:String)=inst.context.assets.open("matter-virtual-lab/"+name).use{it.readBytes().also{raw->require(raw.size in 1..8192)}}
        val root=DirectMatterCrl.certificate(fixture("paa.der"))
        val pai=DirectMatterCrl.certificate(fixture("pai.der"))
        val dac=fixture("dac.der")
        val cd=fixture("cd.der")
        val signer=fixture("cd-signer.der")
        val wall=System.currentTimeMillis();val elapsed=SystemClock.elapsedRealtime()
        val rootProof=DirectMatterCrl.verify(fixture("paa.crl"),root,wall)
        val paiProof=DirectMatterCrl.verify(fixture("pai.crl"),pai,wall)
        val chain=MatterChainEvidence.fromReviewedDirectChain(root,pai,rootProof,paiProof,0xFFF1,0x8000,wall,elapsed)
        val active=AtomicBoolean(true)
        fun allowed()=active.get()&&SystemClock.elapsedRealtime()-elapsed in 0..240000
        val trust=object:AttestationTrustStoreDelegate{
            override fun getProductAttestationAuthorityCert(skid:ByteArray)=
                chain.rootFor(skid,System.currentTimeMillis(),SystemClock.elapsedRealtime()).takeIf{allowed()}
            override fun hasCurrentRevocationEvidence(d:ByteArray,p:ByteArray)=
                allowed()&&d.contentEquals(dac)&&p.contentEquals(pai.encoded)&&chain.checkDevice(d,p,System.currentTimeMillis(),SystemClock.elapsedRealtime())
        }
        assertTrue(trust.hasCurrentRevocationEvidence(dac,pai.encoded))
        assertFalse(trust.hasCurrentRevocationEvidence(dac,root.encoded))
        EmbeddedMatterSdkProbe.load()
        val namespace="mmb_virtual_fixture_"+UUID.randomUUID()
        val storage=MatterFabricStorage(context,namespace)
        val resolver=LabResolver()
        val platform=AndroidChipPlatform(AndroidBleManager(context),AndroidNfcCommissioningManager(),storage,
            PreferencesConfigurationManager(context),resolver,
            NsdManagerServiceBrowser(context),ChipMdnsCallbackImpl(),DiagnosticDataProviderImpl(context))
        val identity=storage.fabricIdentity()
        val controller=try{
            ChipDeviceController(ControllerParams.newBuilder().setFabricId(identity.id).setIpk(identity.ipk).setControllerVendorId(0xFFF4).build())
        }finally{identity.ipk.fill(0)}
        val node=1L
        val failed=AtomicBoolean(false)
        val attested=AtomicReference<Attested?>(null)
        val completed=AtomicReference<Long?>(null)
        val removed=AtomicReference<Boolean?>(null)
        var commissioned=false
        try{
            check(platform.getBLEManager()!=null)
            storage.confirmFabric(controller.compressedFabricId)
            resolver.instance.set(String.format(Locale.ROOT,"%016X-%016X",controller.compressedFabricId,node))
            // Only the isolated x86_64 lab derivative accepts this explicit pinned
            // development signer. The production SDK continues to reject it.
            controller.setAttestationTrustStoreDelegate(trust,listOf(signer))
            controller.setCompletionListener(object:ChipDeviceController.CompletionListener{
                override fun onConnectDeviceComplete(){}
                override fun onStatusUpdate(status:Int){}
                override fun onPairingComplete(errorCode:Long){if(errorCode!=0L)failed.set(true)}
                override fun onPairingDeleted(errorCode:Long){}
                override fun onCommissioningComplete(nodeId:Long,errorCode:Long){
                    if(nodeId!=node||!completed.compareAndSet(null,errorCode))failed.set(true)
                }
                override fun onReadCommissioningInfo(vendorId:Int,productId:Int,wifiEndpointId:Int,threadEndpointId:Int){
                    if(vendorId!=0xFFF1||productId!=0x8000)failed.set(true)
                }
                override fun onCommissioningStatusUpdate(nodeId:Long,stage:String,errorCode:Long){if(nodeId==node&&errorCode!=0L)failed.set(true)}
                override fun onCommissioningStageStart(nodeId:Long,stage:String){}
                override fun onNotifyChipConnectionClosed(){}
                override fun onCloseBleComplete(){}
                override fun onError(error:Throwable){failed.set(true)}
                override fun onOpCSRGenerationComplete(csr:ByteArray){}
                override fun onICDRegistrationInfoRequired(){failed.set(true)}
                override fun onICDRegistrationComplete(errorCode:Long,icdDeviceInfo:ICDDeviceInfo?){if(errorCode!=0L)failed.set(true)}
            })
            controller.setDeviceAttestationDelegate(90,DeviceAttestationDelegate{ptr,info,error->
                val deviceDac=info?.getDAC();val devicePai=info?.getPAI()
                if(error!=0L||ptr==0L||info==null||info.vendorId!=0xFFF1||info.productId!=0x8000||
                    deviceDac==null||devicePai==null||info.certificationDeclaration?.contentEquals(cd)!=true||
                    !trust.hasCurrentRevocationEvidence(deviceDac,devicePai)||
                    !attested.compareAndSet(null,Attested(ptr,deviceDac.clone(),devicePai.clone())))failed.set(true)
            })
            controller.pairDeviceWithAddress(node,"10.0.2.2",5540,3840,20202021L,CommissionParameters.Builder().build())
            val deadline=SystemClock.elapsedRealtime()+90_000L
            var continued=false
            while(allowed()&&!failed.get()&&completed.get()==null&&SystemClock.elapsedRealtime()<deadline){
                val p=attested.get()
                if(p!=null&&!continued){
                    check(controller.getDeviceBeingCommissionedPointer(node)==p.pointer&&trust.hasCurrentRevocationEvidence(p.dac,p.pai))
                    continued=true
                    controller.continueCommissioning(p.pointer,false)
                }
                Thread.sleep(50)
            }
            assertTrue("native attestation continuation not reached",continued)
            assertFalse("native commissioning callback reported failure",failed.get())
            assertEquals("native operational commissioning not completed before the deadline",0L,completed.get())
            commissioned=true
            controller.setAttestationTrustStoreDelegate(AttestationTrustStoreDelegate{null})
            fun command(action:NativeMatterLight.Action,level:Int?=null)=
                NativeMatterLight.execute(controller,node,1,action,level,::allowed)
            assertEquals(NativeMatterLight.State.REPORTED,command(NativeMatterLight.Action.READ).state)
            val on=command(NativeMatterLight.Action.ON)
            assertTrue(on.state==NativeMatterLight.State.ACKNOWLEDGED&&on.on==true)
            val level=command(NativeMatterLight.Action.LEVEL,127)
            assertTrue(level.state==NativeMatterLight.State.ACKNOWLEDGED&&level.on==true&&level.level==127)
            val off=command(NativeMatterLight.Action.OFF)
            assertTrue(off.state==NativeMatterLight.State.ACKNOWLEDGED&&off.on==false)
            assertEquals(NativeMatterLight.State.DENIED,NativeMatterLight.execute(controller,node,1,NativeMatterLight.Action.ON,null){false}.state)
            assertTrue(NativeMatterLight.idle())
            // Actual native CASE light; synthetic IMU packets and PIN verdict.
            val authority=ProtectedSessionAuthority(SystemClock::elapsedRealtime)
            authority.bindProfile("native-gesture-fixture")
            val security=authority.securityContext()
            val casterTarget="native-caster-fixture"
            val caster=checkNotNull(authority.issue(security.generation,ProtectedScope.CASTER_LAB,casterTarget,true,true))
            val fence=PhysicalLinkFence(authority).also{check(it.bind(caster))}
            val watch=checkNotNull(authority.watchForContext(caster,ProtectedScope.CASTER_LAB,casterTarget,security){})
            val start=SystemClock.elapsedRealtime()
            val session=checkNotNull(GestureSpellSession.physicalOfficial(authority,security,start,.85,caster,casterTarget,1,"native-binding",1))
            val raw=List(36){i->ImuSample((i-4).coerceAtLeast(0)*100,0,0,0,0,1000)}
            val capture=IndexedImuCapture()
            raw.chunked(12).forEachIndexed{index,packet->capture.append(CasterReport.Imu(index*12,packet),true,start+50+index*120)}
            val calibration=PhysicalImuCalibration(listOf(0.0,0.0,0.0),listOf(0.0,0.0,1000.0),10.0)
            val feature=checkNotNull(capture.finishTimed(calibration))
            val model=PhysicalTemplateModel(1,LabGesture.entries.associateWith{
                if(it==LabGesture.UP)feature.feature else ImuFeature(List(96){-.9})
            })
            // Fixture timestamps represent acquisition; finish only after the last timestamp.
            while(SystemClock.elapsedRealtime()<feature.lastPacketAt)Thread.sleep(10)
            assertEquals(LabGesture.UP,session.imu(feature,model,SystemClock.elapsedRealtime()))
            val intent=checkNotNull(session.finishPhysical(SystemClock.elapsedRealtime()))
            assertEquals("lumos",intent.spellId)
            val nativeFabric=NativeMatterSceneTarget.fabricReference(controller.compressedFabricId)
            val target=checkNotNull(NativeMatterSceneTarget.parse(nativeFabric,"1/1"))
            val scene=ResidentialScene("Virtual native scene",SceneProvider.NATIVE_MATTER,nativeFabric,
                listOf(ResidentialStep("1/1",true)),SceneWindow(0,1439,"UTC"),"lumos")
            val sceneWall=java.time.Instant.parse("2026-12-07T15:00:00Z").toEpochMilli()
            val grant=checkNotNull(authority.handoffPhysicalScene(intent,scene,"",1,"native-binding",1,true,true,sceneWall))
            watch.close()
            val bound=residentialExecutionTarget(scene,false,"")
            val gate=NativeMatterSceneAdmission(authority,grant,security,scene){sceneWall}
            val permitted={allowed()&&authority.decisionForContext(grant,ProtectedScope.RESIDENTIAL_SCENE,bound,security)==PolicyDecision.ALLOW}
            val port=object:ResidentialPort{
                override fun read(step:ResidentialStep)=NativeMatterLight.executeScene(controller,target,NativeMatterLight.Action.READ,gate,permitted).let{r->
                    r.on.takeIf{r.state==NativeMatterLight.State.REPORTED}
                }
                override fun write(step:ResidentialStep)=NativeMatterLight.executeScene(controller,target,NativeMatterLight.Action.ON,gate,permitted).let{
                    it.state==NativeMatterLight.State.ACKNOWLEDGED&&it.on==true
                }
            }
            fun executeScene()=ResidentialGrant(scene,SystemClock.elapsedRealtime()).executeAuthorized(true,true,port,
                SystemClock::elapsedRealtime,{sceneWall},authority,grant,false,"",security,false,permitted)
            val sceneReport=executeScene()
            assertEquals(HomeResult.CONFIRMED,sceneReport.steps.single().result.result)
            assertEquals(0,sceneReport.remaining)
            assertEquals(1,executeScene().remaining)
            assertNull(authority.handoffPhysicalScene(intent,scene,"",1,"native-binding",1,true,true,sceneWall))
            assertEquals(true,command(NativeMatterLight.Action.READ).on)
            fence.lose()
            assertEquals(1,executeScene().remaining)
            assertFalse(gate.allowed(target))

            // Isolate revocation from wrong direction/replay: a NEW OFF grant
            // is valid and unconsumed at preflight, then revoked before JNI.
            val offScene=scene.copy(name="Negative boundary",steps=listOf(ResidentialStep("1/1",false)),spellId="nox")
            val offContext=authority.securityContext()
            val offBound=residentialExecutionTarget(offScene,false,"")
            val offGrant=checkNotNull(authority.issue(offContext.generation,ProtectedScope.RESIDENTIAL_SCENE,offBound,true,true))
            assertTrue(authority.beginOnceForContext(offGrant,ProtectedScope.RESIDENTIAL_SCENE,offBound,offContext))
            val offGate=NativeMatterSceneAdmission(authority,offGrant,offContext,offScene){sceneWall}
            assertTrue(offGate.allowed(target))
            val pointerFuture=CompletableFuture<Long>()
            controller.getConnectedDevicePointer(node,object:GetConnectedDeviceCallback{
                override fun onDeviceConnected(devicePointer:Long){pointerFuture.complete(devicePointer)}
                override fun onConnectionFailure(nodeId:Long,error:Exception){pointerFuture.completeExceptionally(error)}
            })
            val pointer=pointerFuture.get(8,TimeUnit.SECONDS)
            assertTrue(pointer!=0L)
            try{
                authority.revoke(offGrant)
                var checks=0
                val unexpected=AtomicBoolean(false)
                val rejected=ChipDeviceController.withMmbSceneAdmission(offGate.monitor,{
                    checks++
                    check(Thread.holdsLock(offGate.monitor))
                    offGate.admit(target,NativeMatterSceneAdmission.Operation.OFF)
                },Runnable{
                    controller.invoke(object:InvokeCallback{
                        override fun onError(e:Exception){}
                        override fun onResponse(element:InvokeElement,successCode:Long){unexpected.set(true)}
                        override fun onDone(){}
                    },pointer,InvokeElement.newInstance(1,6,0,byteArrayOf(0x15,0x18),null),0,5000)
                })
                assertFalse(rejected)
                assertEquals(1,checks)
                assertFalse(unexpected.get())
            }finally{controller.releaseConnectedDevicePointer(pointer)}
            assertEquals(true,command(NativeMatterLight.Action.READ).on)
            assertTrue(NativeMatterLight.idle())
            assertEquals(NativeMatterLight.State.ACKNOWLEDGED,command(NativeMatterLight.Action.OFF).state)
            controller.unpairDeviceCallback(node,object:UnpairDeviceCallback{
                override fun onError(status:Int,remoteDeviceId:Long){if(remoteDeviceId==node)removed.compareAndSet(null,false)}
                override fun onSuccess(remoteDeviceId:Long){if(remoteDeviceId==node)removed.compareAndSet(null,true)}
            })
            val removalDeadline=SystemClock.elapsedRealtime()+30_000L
            while(allowed()&&removed.get()==null&&SystemClock.elapsedRealtime()<removalDeadline)Thread.sleep(50)
            assertEquals("native RemoveFabric not confirmed",true,removed.get())
            commissioned=false
            val after=command(NativeMatterLight.Action.READ)
            assertTrue("removed fabric still reported an operational state",after.state in setOf(NativeMatterLight.State.UNAVAILABLE,NativeMatterLight.State.DENIED))
        }finally{
            active.set(false)
            resolver.instance.set(null)
            if(!commissioned&&completed.get()==null)runCatching{controller.stopDevicePairing(node)}
            runCatching{controller.close()}
            context.deleteSharedPreferences(namespace)
            java.security.KeyStore.getInstance("AndroidKeyStore").apply{load(null);deleteEntry("br.com.mundomagia."+namespace)}
        }
    }
}

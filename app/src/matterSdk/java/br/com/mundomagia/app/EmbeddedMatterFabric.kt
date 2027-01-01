package br.com.mundomagia.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import chip.devicecontroller.CommissioningWindowStatus
import chip.devicecontroller.AttestationTrustStoreDelegate
import chip.devicecontroller.ChipDeviceController
import chip.devicecontroller.ControllerParams
import chip.devicecontroller.CommissionParameters
import chip.devicecontroller.NetworkCredentials
import chip.devicecontroller.DeviceAttestationDelegate
import chip.devicecontroller.ICDDeviceInfo
import chip.devicecontroller.UnpairDeviceCallback
import br.com.mundomagia.domain.MatterPairingRegistry
import br.com.mundomagia.domain.MatterProvisioningInput
import br.com.mundomagia.domain.NativeMatterSceneTarget
import br.com.mundomagia.domain.NativeMatterSceneAdmission
import matter.onboardingpayload.OnboardingPayloadParser
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import chip.platform.AndroidBleManager
import chip.platform.AndroidChipPlatform
import chip.platform.AndroidNfcCommissioningManager
import chip.platform.ChipMdnsCallbackImpl
import chip.platform.DiagnosticDataProviderImpl
import chip.platform.NsdManagerServiceBrowser
import chip.platform.NsdManagerServiceResolver
import chip.platform.PreferencesConfigurationManager

/** One controller per Android process, backed by the app's own fabric and encrypted storage. */
internal object EmbeddedMatterFabric {
    private data class Runtime(
        val platform: AndroidChipPlatform,
        val controller: ChipDeviceController,
        val storage: MatterFabricStorage,
    )

    private var runtime: Runtime? = null
    private var initializationFailed = false

    @Synchronized
    fun prepare(context: Context, authorized: () -> Boolean): Boolean {
        if (!authorized() || initializationFailed) return false
        val current = runtime
        if (current != null) return current.storage.healthy() && current.controller.fabricIndex in 1..254

        val app = context.applicationContext
        var stage = "load-sdk"
        try {
            EmbeddedMatterSdkProbe.load()
            stage = "fabric-storage"
            val storage = MatterFabricStorage(app)
            val identity = storage.fabricIdentity()
            val platform: AndroidChipPlatform
            val controller: ChipDeviceController
            try {
                if (!authorized()) return false
                stage = "platform-init"
                // SDK v1.6.1 initializes its NFC delegate even for on-network discovery.
                // The upstream manager does not access a tag until explicitly given one.
                platform = AndroidChipPlatform(
                    AndroidBleManager(app), AndroidNfcCommissioningManager(), storage, PreferencesConfigurationManager(app),
                    NsdManagerServiceResolver(app, NsdManagerServiceResolver.NsdManagerResolverAvailState()),
                    NsdManagerServiceBrowser(app), ChipMdnsCallbackImpl(), DiagnosticDataProviderImpl(app),
                )
                stage = "controller-init"
                controller = ChipDeviceController(
                    ControllerParams.newBuilder()
                        .setFabricId(identity.id)
                        .setIpk(identity.ipk)
                        .setControllerVendorId(LAB_VENDOR_ID)
                        .build(),
                )
            } finally {
                identity.ipk.fill(0)
            }
            // Keep the native controller and its platform alive together, including on local validation failure.
            runtime = Runtime(platform, controller, storage)
            // CHIP defaults to test PAA roots. This stage does not authorize commissioning.
            stage = "attestation-deny-all"
            controller.setAttestationTrustStoreDelegate(AttestationTrustStoreDelegate { null })
            stage = "fabric-confirmation"
            check(controller.fabricIndex in 1..254)
            storage.confirmFabric(controller.compressedFabricId)
            return authorized()
        } catch (e: Exception) {
            Log.e("MMBMatter", "Initialization failed at $stage (${e.javaClass.simpleName})")
            initializationFailed = true
            return false
        } catch (e: LinkageError) {
            Log.e("MMBMatter", "Initialization failed at $stage (${e.javaClass.simpleName})")
            initializationFailed = true
            return false
        }
    }

    /** Discovery is untrusted advertisement, never evidence of pairing or attestation. */
    data class Advertisement(val discriminator:Long,val vendor:Int,val product:Int,val deviceType:Long)

    @Synchronized
    fun discover(context:Context,authorized:()->Boolean):List<Advertisement>?{
        if(!authorized())return null
        val manager=context.getSystemService(ConnectivityManager::class.java)?:return null
        val network=manager.activeNetwork?:return null
        fun permitted():Boolean=runCatching{
            val caps=manager.getNetworkCapabilities(network)
            authorized()&&manager.activeNetwork==network&&caps!=null&&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
        if(!permitted()||!prepare(context,::permitted))return null
        val controller=runtime?.controller?:return null
        var started=false
        var stopped=false
        var result:List<Advertisement>?=null
        try{
            check(permitted())
            started=true
            controller.discoverCommissionableNodes()
            val deadline=SystemClock.elapsedRealtime()+5000
            while(permitted()&&SystemClock.elapsedRealtime()<deadline)Thread.sleep(100)
            if(permitted()){
                result=(0 until 32).mapNotNull{index->
                    if(!permitted())return@mapNotNull null
                    val node=controller.getDiscoveredDevice(index)?:return@mapNotNull null
                    if(node.commissioningMode !in setOf(CommissioningWindowStatus.BasicWindowOpen,CommissioningWindowStatus.EnhancedWindowOpen)||
                        node.discriminator !in 0L..4095L||node.vendorId !in 0..65535||node.productId !in 0..65535||
                        node.deviceType !in 0L..0xffffffffL||node.port !in 1..65535)return@mapNotNull null
                    Advertisement(node.discriminator,node.vendorId,node.productId,node.deviceType)
                }.distinct()
            }
        }catch(_:Exception){result=null}
        catch(_:LinkageError){initializationFailed=true;result=null}
        finally{
            if(started)stopped=runCatching{controller.stopCommissionableDiscovery();true}.getOrDefault(false)
            if(started&&!stopped)initializationFailed=true
        }
        return result?.takeIf{stopped&&permitted()&&!initializationFailed}
    }

    enum class PairOutcome{DENIED,CONFIRMED,REMOTE_STATE_UNCERTAIN}
    private data class Attested(val pointer:Long,val dac:ByteArray,val pai:ByteArray)

    @Synchronized
    fun pairOnNetwork(context:Context,code:String,authorized:()->Boolean):PairOutcome =
        pair(context,code,null,authorized)

    @Synchronized
    fun pairBleWifi(context:Context,code:String,ssid:String,password:CharArray,authorized:()->Boolean):PairOutcome{
        if(!authorized()||!MatterProvisioningInput.wifi(ssid,password))return PairOutcome.DENIED
        val credentials=NetworkCredentials.forWiFi(NetworkCredentials.WiFiCredentials(ssid,String(password)))
        return pair(context,code,credentials,authorized)
    }

    @Synchronized
    fun pairBleThread(context:Context,code:String,dataset:ByteArray,authorized:()->Boolean):PairOutcome{
        if(!authorized()||!MatterProvisioningInput.thread(dataset))return PairOutcome.DENIED
        // JNI retains its own references during commissioning; never overwrite its active buffer.
        val credentials=NetworkCredentials.forThread(NetworkCredentials.ThreadCredentials(dataset.clone()))
        return pair(context,code,credentials,authorized)
    }

    /** One explicit transport; never use SDK automatic discovery as a BLE fallback.
     * The same production attestation, exact pending node and terminal confirmation gate every route.
     */
    private fun pair(context:Context,code:String,credentials:NetworkCredentials?,authorized:()->Boolean):PairOutcome{
        if(!authorized()||initializationFailed||!NativeMatterLight.idle()||code.length !in 5..256||!code.startsWith("MT:"))return PairOutcome.DENIED
        val payload=runCatching{OnboardingPayloadParser().parseQrCode(code)}.getOrNull()?:return PairOutcome.DENIED
        val vendor=payload.vendorId;val product=payload.productId
        if(vendor !in 1..0xFFEF||product !in 1..65535)return PairOutcome.DENIED
        if(credentials!=null&&(payload.hasShortDiscriminator||payload.getLongDiscriminatorValue() !in 0..4095||
            !NativeMatterBleLink.available(context)))return PairOutcome.DENIED
        val manager=context.getSystemService(ConnectivityManager::class.java)?:return PairOutcome.DENIED
        val network=manager.activeNetwork?:return PairOutcome.DENIED
        val alive=AtomicBoolean(true)
        val linkRef=AtomicReference<NativeMatterBleLink?>(null)
        fun permitted():Boolean=runCatching{
            val caps=manager.getNetworkCapabilities(network)
            alive.get()&&authorized()&&(linkRef.get()?.healthy()!=false)&&(credentials==null||NativeMatterBleLink.available(context))&&
                manager.activeNetwork==network&&caps!=null&&
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
        if(!permitted()||!prepare(context,::permitted))return PairOutcome.DENIED
        val current=runtime?:return PairOutcome.DENIED
        val storage=current.storage
        if(runCatching{storage.pendingPair()!=null||storage.pendingRemoval()!=null||storage.pairedNodes().size>=MatterPairingRegistry.LIMIT}.getOrDefault(true))
            return PairOutcome.REMOTE_STATE_UNCERTAIN
        val trust=MatterProductionTrust.load(context,vendor,product,::permitted)?:return PairOutcome.DENIED
        if(!permitted())return PairOutcome.DENIED
        val controller=current.controller
        val node=runCatching{
            val used=storage.pairedNodes().map{it.id}.toSet()
            var id:Long
            do{id=SecureRandom().nextLong() and Long.MAX_VALUE}while(id==0L||id in used)
            MatterPairingRegistry.Node(id,vendor,product)
        }.getOrNull()?:return PairOutcome.DENIED
        val attested=AtomicReference<Attested?>(null)
        val completed=AtomicReference<CommissionEnd?>(null)
        val failed=AtomicBoolean(false)
        val listener=object:ChipDeviceController.CompletionListener{
            override fun onConnectDeviceComplete(){}
            override fun onStatusUpdate(status:Int){}
            override fun onPairingComplete(errorCode:Long){if(errorCode!=0L)failed.set(true)}
            override fun onPairingDeleted(errorCode:Long){}
            override fun onCommissioningComplete(nodeId:Long,errorCode:Long){
                if(nodeId==node.id&&!completed.compareAndSet(null,CommissionEnd(errorCode)))failed.set(true)
            }
            override fun onReadCommissioningInfo(vendorId:Int,productId:Int,wifiEndpointId:Int,threadEndpointId:Int){
                if(vendorId!=vendor||productId!=product)failed.set(true)
            }
            override fun onCommissioningStatusUpdate(nodeId:Long,stage:String,errorCode:Long){
                if(nodeId==node.id&&errorCode!=0L)failed.set(true)
            }
            override fun onCommissioningStageStart(nodeId:Long,stage:String){}
            override fun onNotifyChipConnectionClosed(){}
            override fun onCloseBleComplete(){}
            override fun onError(error:Throwable){failed.set(true)}
            override fun onOpCSRGenerationComplete(csr:ByteArray){}
            override fun onICDRegistrationInfoRequired(){failed.set(true)}
            override fun onICDRegistrationComplete(errorCode:Long,icdDeviceInfo:ICDDeviceInfo?){if(errorCode!=0L)failed.set(true)}
        }
        var pending=false
        var confirmed=false
        var started=false
        try{
            if(credentials!=null){
                val opened=NativeMatterBleLink.open(context,current.platform.getBLEManager(),payload.getLongDiscriminatorValue(),
                    vendor,product,::permitted)?:return PairOutcome.DENIED
                linkRef.set(opened)
                if(!opened.readyToSubmit())return PairOutcome.DENIED
            }
            controller.setCompletionListener(listener)
            controller.setAttestationTrustStoreDelegate(trust,trust.cdTrustKeys())
            controller.setDeviceAttestationDelegate(90,DeviceAttestationDelegate{ptr,info,error->
                // Never enter JNI or wait on the UI from this stack-thread callback.
                if(error!=0L||ptr==0L||info==null||!permitted()||info.vendorId!=vendor||info.productId!=product){
                    failed.set(true)
                }else{
                    val dac=info.getDAC();val pai=info.getPAI();val cd=info.certificationDeclaration
                    if(dac==null||pai==null||cd==null||cd.isEmpty()||cd.size>8192||
                        !trust.hasCurrentRevocationEvidence(dac,pai)||
                        !attested.compareAndSet(null,Attested(ptr,dac.clone(),pai.clone())))failed.set(true)
                }
            })
            if(!permitted())return PairOutcome.DENIED
            // Persist the exact pending node before any remote operation. It is not a paired node.
            pending=storage.beginPair(node)
            if(!pending)return PairOutcome.DENIED
            if(!permitted()||(credentials!=null&&linkRef.get()?.readyToSubmit()!=true))return PairOutcome.REMOTE_STATE_UNCERTAIN
            started=true
            if(credentials==null){
                controller.pairDeviceWithCode(node.id,code,true,true,CommissionParameters.Builder().build())
            }else{
                val connected=checkNotNull(linkRef.get())
                controller.pairDeviceThroughBLE(connected.gatt,connected.connectionId,node.id,payload.setupPinCode,
                    CommissionParameters.Builder().setNetworkCredentials(credentials).build())
            }
            val deadline=SystemClock.elapsedRealtime()+90_000L
            var continued=false
            while(permitted()&&!failed.get()&&SystemClock.elapsedRealtime()<deadline){
                val result=completed.get()
                if(result!=null){
                    val proof=attested.get()
                    if(result.errorCode==0L&&continued&&proof!=null&&!failed.get()&&permitted()&&
                        trust.hasCurrentRevocationEvidence(proof.dac,proof.pai)&&!failed.get()&&storage.confirmPair(node)){
                        confirmed=true
                        return PairOutcome.CONFIRMED
                    }
                    return PairOutcome.REMOTE_STATE_UNCERTAIN
                }
                val proof=attested.get()
                if(proof!=null&&!continued){
                    if(controller.getDeviceBeingCommissionedPointer(node.id)!=proof.pointer||
                        !permitted()||!trust.hasCurrentRevocationEvidence(proof.dac,proof.pai))return PairOutcome.REMOTE_STATE_UNCERTAIN
                    continued=true
                    // false preserves the native attestation result; no override is allowed in our SDK.
                    controller.continueCommissioning(proof.pointer,false)
                }
                Thread.sleep(50)
            }
            return PairOutcome.REMOTE_STATE_UNCERTAIN
        }catch(_:Exception){return if(pending)PairOutcome.REMOTE_STATE_UNCERTAIN else PairOutcome.DENIED}
        catch(_:LinkageError){initializationFailed=true;return if(pending)PairOutcome.REMOTE_STATE_UNCERTAIN else PairOutcome.DENIED}
        finally{
            alive.set(false)
            if(started&&!confirmed){
                // An already transmitted request can still take effect. Keep the pending record,
                // disable this runtime and do not retry or replace the verifier mid-operation.
                runCatching{controller.stopDevicePairing(node.id)}
                initializationFailed=true
            }else{
                val reset=runCatching{controller.setAttestationTrustStoreDelegate(AttestationTrustStoreDelegate{null});true}.getOrDefault(false)
                if(!reset)initializationFailed=true
            }
            if(linkRef.getAndSet(null)?.close()==false)initializationFailed=true
        }
    }

    @Synchronized fun knownNodes(context:Context,authorized:()->Boolean):List<MatterPairingRegistry.Node>?{
        if(!authorized()||!prepare(context,authorized))return null
        return runCatching{
            val storage=checkNotNull(runtime).storage
            (storage.pairedNodes()+listOfNotNull(storage.pendingPair(),storage.pendingRemoval())).distinctBy{it.id}.takeIf{authorized()}
        }.getOrNull()
    }

    @Synchronized fun sceneFabricReference(authorized:()->Boolean):String?{
        if(!authorized()||initializationFailed)return null
        val current=runtime?:return null
        return runCatching{
            if(!current.storage.healthy()||!authorized())null
            else NativeMatterSceneTarget.fabricReference(current.controller.compressedFabricId).takeIf{authorized()}
        }.getOrNull()
    }

    @Synchronized fun light(context:Context,node:Long,endpoint:Int,action:NativeMatterLight.Action,level:Int?,authorized:()->Boolean):NativeMatterLight.Result =
        lightBound(context,node,endpoint,action,level,null,null,authorized)

    @Synchronized fun lightForScene(context:Context,target:NativeMatterSceneTarget,action:NativeMatterLight.Action,gate:NativeMatterSceneAdmission,authorized:()->Boolean):NativeMatterLight.Result{
        if(action !in setOf(NativeMatterLight.Action.READ,NativeMatterLight.Action.ON,NativeMatterLight.Action.OFF))
            return NativeMatterLight.Result(NativeMatterLight.State.DENIED)
        return lightBound(context,target.node,target.endpoint,action,null,target,gate){authorized()&&gate.allowed(target)}
    }

    private fun lightBound(context:Context,node:Long,endpoint:Int,action:NativeMatterLight.Action,level:Int?,sceneTarget:NativeMatterSceneTarget?,sceneGate:NativeMatterSceneAdmission?,authorized:()->Boolean):NativeMatterLight.Result{
        val denied=NativeMatterLight.Result(NativeMatterLight.State.DENIED)
        if(!authorized()||!NativeMatterLight.idle())return denied
        val manager=context.getSystemService(ConnectivityManager::class.java)?:return denied
        val network=manager.activeNetwork?:return denied
        fun permitted()=runCatching{
            val caps=manager.getNetworkCapabilities(network)
            authorized()&&manager.activeNetwork==network&&caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
        if(!permitted()||!prepare(context,::permitted))return denied
        val current=runtime?:return denied
        if(sceneTarget!=null&&sceneFabricReference(::permitted)!=sceneTarget.fabric)return denied
        if(!runCatching{current.storage.pendingPair()==null&&current.storage.pendingRemoval()==null&&current.storage.pairedNodes().any{it.id==node}}.getOrDefault(false))return denied
        return if(sceneTarget!=null)NativeMatterLight.executeScene(current.controller,sceneTarget,action,checkNotNull(sceneGate),::permitted)
        else NativeMatterLight.execute(current.controller,node,endpoint,action,level,::permitted)
    }

    @Synchronized fun remove(context:Context,id:Long,authorized:()->Boolean):PairOutcome{
        if(id<=0||!authorized()||!NativeMatterLight.idle())return PairOutcome.DENIED
        val manager=context.getSystemService(ConnectivityManager::class.java)?:return PairOutcome.DENIED
        val network=manager.activeNetwork?:return PairOutcome.DENIED
        fun permitted()=runCatching{
            val caps=manager.getNetworkCapabilities(network)
            authorized()&&manager.activeNetwork==network&&caps!=null&&caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        }.getOrDefault(false)
        if(!permitted()||!prepare(context,::permitted))return PairOutcome.DENIED
        val current=runtime?:return PairOutcome.DENIED
        val node=current.storage.beginRemoval(id)?:return PairOutcome.DENIED
        val result=AtomicReference<RemovalAnswer?>(null)
        var submitted=false;var confirmed=false
        try{
            if(!permitted())return PairOutcome.REMOTE_STATE_UNCERTAIN
            submitted=true
            current.controller.unpairDeviceCallback(id,object:UnpairDeviceCallback{
                override fun onError(status:Int,remoteDeviceId:Long){if(remoteDeviceId==id)result.compareAndSet(null,RemovalAnswer.REFUSED)}
                override fun onSuccess(remoteDeviceId:Long){if(remoteDeviceId==id)result.compareAndSet(null,RemovalAnswer.ACCEPTED)}
            })
            val deadline=SystemClock.elapsedRealtime()+30_000
            while(permitted()&&SystemClock.elapsedRealtime()<deadline){
                val answer=result.get()
                if(answer!=null){
                    if(answer==RemovalAnswer.ACCEPTED&&permitted()&&current.storage.confirmRemoval(node)){confirmed=true;return PairOutcome.CONFIRMED}
                    return PairOutcome.REMOTE_STATE_UNCERTAIN
                }
                Thread.sleep(50)
            }
            return PairOutcome.REMOTE_STATE_UNCERTAIN
        }catch(_:Exception){return PairOutcome.REMOTE_STATE_UNCERTAIN}
        catch(_:LinkageError){return PairOutcome.REMOTE_STATE_UNCERTAIN}
        finally{
            // A remotely accepted RemoveFabric cannot be undone. Never allow more interactions
            // after an uncertain submission; the encrypted tombstone survives process recreation.
            if(submitted&&!confirmed)initializationFailed=true
        }
    }

    /** The first answer wins. Own types, because a boxed number or boolean has no identity to compare. */
    private class CommissionEnd(val errorCode:Long)
    private enum class RemovalAnswer{ACCEPTED,REFUSED}

    private const val LAB_VENDOR_ID = 0xFFF4
}

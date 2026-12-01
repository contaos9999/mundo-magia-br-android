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

    private const val LAB_VENDOR_ID = 0xFFF4
}

package br.com.mundomagia.app

import android.content.Context
import chip.devicecontroller.AttestationTrustStoreDelegate
import chip.devicecontroller.ChipDeviceController
import chip.devicecontroller.ControllerParams
import chip.platform.AndroidBleManager
import chip.platform.AndroidChipPlatform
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
        try {
            EmbeddedMatterSdkProbe.load()
            val storage = MatterFabricStorage(app)
            val identity = storage.fabricIdentity()
            val platform: AndroidChipPlatform
            val controller: ChipDeviceController
            try {
                if (!authorized()) return false
                platform = AndroidChipPlatform(
                    AndroidBleManager(app), null, storage, PreferencesConfigurationManager(app),
                    NsdManagerServiceResolver(app, NsdManagerServiceResolver.NsdManagerResolverAvailState()),
                    NsdManagerServiceBrowser(app), ChipMdnsCallbackImpl(), DiagnosticDataProviderImpl(app),
                )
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
            controller.setAttestationTrustStoreDelegate(AttestationTrustStoreDelegate { null })
            check(controller.fabricIndex in 1..254)
            storage.confirmFabric(controller.compressedFabricId)
            return authorized()
        } catch (_: Exception) {
            initializationFailed = true
            return false
        } catch (_: LinkageError) {
            initializationFailed = true
            return false
        }
    }

    private const val LAB_VENDOR_ID = 0xFFF4
}

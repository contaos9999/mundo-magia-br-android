package br.com.mundomagia.app

import br.com.mundomagia.domain.*

/** Versioned declared adapter capability, not a discovery result, online status,
 * credential, or authorization. Runtime state and supported TV power operation
 * must still be independently verified by the protected transport before writes.
 */
internal enum class SceneEditorDeviceKind { LIGHT, TV }
internal data class SceneEditorActionCapability(
    val resource:String,val on:Boolean,val kind:SceneEditorDeviceKind,
    val requiresLiveVerification:Boolean=true,
)
internal data class SceneEditorAdapterCapability(
    val provider:SceneProvider,val base:String,val actions:List<SceneEditorActionCapability>,
    val schemaVersion:Int=1,
)
internal object ResidentialSceneEditorPolicy {
    fun settingsCompatible(delivery:SceneEditorSettingsDelivery?)=delivery?.compatible()==true

    /** The editor consumes the actual selected adapter's declared contract.
     * Native/independent Matter retain their own existing runtime admission.
     */
    fun delivery(scene:ResidentialScene):SceneEditorAdapterCapability?=when(scene.provider){
        SceneProvider.HA,SceneProvider.MATTER_HA->HomeAssistantTransport.editorCapabilities(scene)
        SceneProvider.HUE->HueLightAdapter.editorCapabilities(scene)
        SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA->MatterRegistry.editorCapabilities(scene)
        SceneProvider.INDEPENDENT_MATTER,SceneProvider.NATIVE_MATTER->null
    }

    fun admits(scene:ResidentialScene,delivered:SceneEditorAdapterCapability?):Boolean {
        if(!scene.valid())return false
        if(scene.provider in setOf(SceneProvider.NATIVE_MATTER,SceneProvider.INDEPENDENT_MATTER))
            return delivered==null
        val expected=delivery(scene)?:return false
        return delivered!=null&&delivered.schemaVersion==1&&delivered==expected&&
            delivered.actions.isNotEmpty()&&delivered.actions.all{it.requiresLiveVerification}
    }
    fun admits(scene:ResidentialScene)=admits(scene,delivery(scene))
}

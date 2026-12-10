package br.com.mundomagia.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import br.com.mundomagia.domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class SceneEditorCapabilityTest {
    private val base="https://192.168.1.8"
    private val window=SceneWindow(0,1439,"UTC")
    private fun checkDelivery(scene:ResidentialScene,valid:SceneEditorAdapterCapability){
        assertTrue(ResidentialSceneEditorPolicy.admits(scene,valid))
        assertFalse(ResidentialSceneEditorPolicy.admits(scene,null))
        for(version in listOf(-1,0,2,99))
            assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid.copy(schemaVersion=version)))
        assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid.copy(base="https://192.168.1.9")))
        assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid.copy(provider=SceneProvider.NATIVE_MATTER)))
        assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid.copy(actions=emptyList())))
        val first=valid.actions.first()
        for(wrong in listOf(first.copy(resource="light.other"),first.copy(on=!first.on),
            first.copy(kind=if(first.kind==SceneEditorDeviceKind.TV)SceneEditorDeviceKind.LIGHT else SceneEditorDeviceKind.TV),
            first.copy(requiresLiveVerification=false)))
            assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid.copy(actions=listOf(wrong)+valid.actions.drop(1))))
        assertTrue(ResidentialSceneEditorPolicy.admits(scene,valid))
    }
    @Test fun m27ConsumesHaDeclaredCapabilityWithoutPretendingDeviceIsOnline(){
        val scene=ResidentialScene("HA",SceneProvider.HA,base,listOf(ResidentialStep("light.a",true),ResidentialStep("media_player.tv",false)),window)
        val valid=checkNotNull(HomeAssistantTransport.editorCapabilities(scene))
        assertEquals(listOf(SceneEditorDeviceKind.LIGHT,SceneEditorDeviceKind.TV),valid.actions.map{it.kind})
        assertTrue(valid.actions.all{it.requiresLiveVerification})
        checkDelivery(scene,valid)
        assertNull(HomeAssistantTransport.editorCapabilities(scene.copy(base="http://192.168.1.8")))
        assertNull(HomeAssistantTransport.editorCapabilities(scene.copy(steps=listOf(ResidentialStep("lock.front",true)))))
        assertNull(HomeAssistantTransport.editorCapabilities(scene.copy(provider=SceneProvider.HUE)))
    }
    @Test fun m27ConsumesDirectHueAndBrandRegistryCapabilitiesWithoutSubstitution(){
        val hue=ResidentialScene("Hue",SceneProvider.HUE,base,listOf(ResidentialStep(UUID.randomUUID().toString(),true)),window)
        val valid=checkNotNull(HueLightAdapter.editorCapabilities(hue))
        assertEquals(SceneEditorDeviceKind.LIGHT,valid.actions.single().kind)
        checkDelivery(hue,valid)
        assertNull(HueLightAdapter.editorCapabilities(hue.copy(steps=listOf(ResidentialStep("light.a",true)))))
        for(provider in listOf(SceneProvider.SAMSUNG_HA,SceneProvider.LG_WEBOS_HA,SceneProvider.ANDROID_TV_HA)){
            val scene=ResidentialScene("TV",provider,base,listOf(ResidentialStep("media_player.tv",false)),window)
            val brand=checkNotNull(MatterRegistry.editorCapabilities(scene))
            assertEquals(SceneEditorDeviceKind.TV,brand.actions.single().kind)
            assertTrue(brand.actions.single().requiresLiveVerification)
            checkDelivery(scene,brand)
            assertFalse(ResidentialSceneEditorPolicy.admits(scene,valid))
            assertNull(MatterRegistry.editorCapabilities(scene.copy(steps=listOf(ResidentialStep("light.a",true)))))
        }
    }
}
